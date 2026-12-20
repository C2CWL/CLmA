//! Stateless batch scorer. Only matching terms need storage. JVM owns document lifetime,
//! query order, chunking, and selection. No JNI handles survive the call.
use jni::{
    objects::{JClass, JObjectArray, JString},
    sys::jdoubleArray,
    JNIEnv,
};
use std::{
    collections::HashMap,
    panic::{catch_unwind, AssertUnwindSafe},
    ptr,
};

fn han(c: char) -> bool {
    matches!(c, '\u{3400}'..='\u{4dbf}' | '\u{4e00}'..='\u{9fff}')
}

fn cjk(c: char) -> bool {
    han(c)
        || matches!(c, '\u{3040}'..='\u{30ff}' | '\u{f900}'..='\u{faff}' |
        '\u{ff66}'..='\u{ff9d}' | '\u{ac00}'..='\u{d7af}')
}

// TOMC stop words are supplied by Kotlin. Defer non-ASCII alphabetic words to the
// JVM: Unicode classification and case folding differ across Android versions.
fn scan(text: &str, tomc: bool, mut emit: impl FnMut(&str)) -> Option<()> {
    let mut word = None;
    let mut previous = None;
    for (i, c) in text.char_indices().chain([(text.len(), '\0')]) {
        if c.is_ascii_alphanumeric() || (!tomc && c == '_') {
            word.get_or_insert(i);
            previous = None;
            continue;
        }
        if let Some(begin) = word.take() {
            if !tomc || (2..=24).contains(&(i - begin)) {
                emit(&text[begin..i]);
            }
        }
        if han(c) || (!tomc && cjk(c)) {
            let end = i + c.len_utf8();
            emit(&text[i..end]);
            if let Some(begin) = previous {
                emit(&text[begin..end]);
            }
            previous = Some(i);
        } else {
            if tomc && !c.is_ascii() && c.is_alphanumeric() && (c as u32) <= 0xffff {
                return None;
            }
            previous = None;
        }
    }
    Some(())
}

fn score(rows: &[(String, String)], terms: &[String], stop: &[String]) -> Option<Vec<f64>> {
    let tomc = !stop.is_empty();
    let stop: std::collections::HashSet<_> = stop.iter().map(String::as_str).collect();
    let ids: HashMap<_, _> = terms
        .iter()
        .enumerate()
        .map(|(i, s)| (s.as_str(), i))
        .collect();
    let mut postings = vec![Vec::new(); terms.len()];
    let mut counts = vec![0u32; terms.len()];
    let mut touched = Vec::new();
    let mut lengths = Vec::with_capacity(rows.len());
    for (doc, (body, name)) in rows.iter().enumerate() {
        let mut length = 0usize;
        let mut count = |token: &str, weight: u32| {
            if let Some(&id) = ids.get(token) {
                if counts[id] == 0 {
                    touched.push(id);
                }
                counts[id] += weight;
            }
        };
        scan(body, tomc, |token| {
            if !tomc || !stop.contains(token) {
                length += 1;
                count(token, 1);
            }
        })?;
        if !tomc {
            scan(name, false, |token| count(token, 2))?;
            length = length.max(1);
        }
        lengths.push(length);
        for id in touched.drain(..) {
            postings[id].push((doc, std::mem::take(&mut counts[id])));
        }
    }
    let n = rows.len() as f64;
    let avg = lengths.iter().sum::<usize>() as f64 / n;
    let mut scores = vec![0.0; rows.len()];
    // Accumulate in query order, preserving both Kotlin floating point contracts.
    for hits in postings {
        let df = hits.len() as f64;
        if hits.is_empty() || (tomc && df == n) {
            continue;
        }
        let idf = (1.0 + (n - df + 0.5) / (df + 0.5)).ln();
        for (doc, count) in hits {
            let len = lengths[doc] as f64;
            if tomc {
                let tf = count as f64;
                let norm = 1.2 * (0.25 + 0.75 * len / avg);
                scores[doc] += idf * tf * 2.2 / (tf + norm);
            } else {
                let tf = count as f32;
                let norm = 1.2f32 * (0.25 + 0.75 * (len / avg) as f32);
                scores[doc] = (scores[doc] as f32 + idf as f32 * (tf * 2.2) / (tf + norm)) as f64;
            }
        }
    }
    Some(scores)
}

fn strings(env: &mut JNIEnv, array: &JObjectArray) -> Option<Vec<String>> {
    (0..env.get_array_length(array).ok()?)
        .map(|i| {
            let s = JString::from(env.get_object_array_element(array, i).ok()?);
            let s = env.auto_local(s);
            let value: String = env.get_string(&s).ok()?.into();
            Some(value)
        })
        .collect()
}

#[no_mangle]
pub extern "system" fn Java_com_clma_app_data_retrieval_Retrieval_nativeScores(
    mut env: JNIEnv,
    _class: JClass,
    bodies: JObjectArray,
    names: JObjectArray,
    query: JObjectArray,
    stopwords: JObjectArray,
) -> jdoubleArray {
    catch_unwind(AssertUnwindSafe(|| {
        let mut bodies = strings(&mut env, &bodies)?;
        let mut names = strings(&mut env, &names)?;
        let query = strings(&mut env, &query)?;
        let stop = strings(&mut env, &stopwords)?;
        if !stop.is_empty() {
            for body in &mut bodies {
                body.make_ascii_lowercase();
            }
            names.resize_with(bodies.len(), String::new);
        }
        if bodies.len() != names.len() {
            return None;
        }
        let rows: Vec<_> = bodies.into_iter().zip(names).collect();
        let values = score(&rows, &query, &stop)?;
        let out = env.new_double_array(values.len() as i32).ok()?;
        env.set_double_array_region(&out, 0, &values).ok()?;
        Some(out.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(ptr::null_mut())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn filename_and_cjk() {
        let rows = [("中文".into(), "".into()), ("かな".into(), "中文".into())];
        let result = score(&rows, &["中文".into()], &[]).unwrap();
        assert!(result[1] > result[0] && result[0] > 0.0);
    }

    #[test]
    fn tomc_drops_ubiquitous_and_preserves_pairs() {
        let rows = [
            ("是的 hello".into(), "".into()),
            ("hello".into(), "".into()),
        ];
        let result = score(
            &rows,
            &["hello".into(), "是的".into()],
            &["是".into(), "的".into()],
        )
        .unwrap();
        assert!(result[0] > 0.0);
        assert_eq!(result[1], 0.0);
        assert!(scan("café", true, |_| {}).is_none());
    }
}
