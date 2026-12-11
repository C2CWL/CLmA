#!/usr/bin/env python3
"""Recognize metadata-only bumps without executing Gradle or PR source code."""
import argparse
import json
import os
import re
import subprocess

PROFILES = {
    # repository, default branch, version format, optional release notes
    'clma': ('C2CWL/CLmA', 'main', 'gradle', 'clma'),
    'chenime': ('C2CWL/ChenIME', 'develop', 'chen', 'chen'),
    'cdy': ('C2CWL/CDyDownloader', 'main', 'gradle', None),
    'bymusic': ('C2CWL/ByMusic', 'main', 'gradle', None),
    'camera': ('C2CWL/Camera', 'main', 'code', None),
    'mycnotes': ('C1yLco/MycNotes', 'main', 'properties', None),
    'cmygallery': ('C2CWL/CMyGallery', 'main', 'gradle', None),
}


def git(*args):
    return subprocess.check_output(['git', *args])


def normalize(text, pattern):
    matches = list(re.finditer(pattern, text, re.M))
    if len(matches) != 1:
        raise ValueError('Expected exactly one literal version field')
    start, end = matches[0].span(1)
    return text[start:end], text[:start] + '@RELEASE_VALUE@' + text[end:]


def version(text, style):
    if style == 'properties':
        code, text = normalize(text, r'^app\.versionCode=([1-9][0-9]*)[ \t]*\r?$')
        name, text = normalize(text, r'^app\.versionName=([0-9]+\.[0-9]+)[ \t]*\r?$')
    else:
        code, text = normalize(text, r'^[ \t]*versionCode[ \t]*=[ \t]*([1-9][0-9]*)[ \t]*\r?$')
        if style == 'code':
            if len(re.findall(r'^[ \t]*versionName[ \t]*=[ \t]*versionCode\.toString\(\)[ \t]*\r?$', text, re.M)) != 1:
                raise ValueError('Expected derived Camera versionName')
            name = code
        else:
            names = r'[0-9]+\.[0-9]+-chen' if style == 'chen' else r'[0-9]+\.[0-9]+'
            name, text = normalize(text, rf'^[ \t]*versionName[ \t]*=[ \t]*"({names})"[ \t]*\r?$')
    return int(code), name, text


def release_only(project, before, after, head_ref=None):
    _, _, style, notes = PROFILES[project]
    path = 'gradle.properties' if style == 'properties' else 'app/build.gradle.kts'
    rows = git('diff', '--raw', '--no-renames', '--no-abbrev', '-z', before, after).split(b'\0')[:-1]
    if len(rows) != (4 if notes else 2):
        return False
    changes = dict(zip(rows[1::2], rows[::2]))
    mode = changes.get(path.encode(), b'').split()
    if len(mode) != 5 or mode[:2] != [b':100644', b'100644'] or mode[4] != b'M':
        return False
    old_code, old_name, old_template = version(git('show', f'{before}:{path}').decode(), style)
    code, name, template = version(git('show', f'{after}:{path}').decode(), style)
    if old_template != template or code != old_code + 1 or not 0 < code <= 2_100_000_000:
        return False
    if project == 'cmygallery' and code * 10 + 4 > 2_100_000_000:
        return False
    if style != 'code' and tuple(map(int, name.split('-')[0].split('.'))) <= tuple(map(int, old_name.split('-')[0].split('.'))):
        return False
    tag = name if style == 'code' else 'v' + name
    if head_ref is not None and head_ref != f'chore/release-{tag}':
        return False
    if not notes:
        return True
    note_path = f'app/src/main/assets/changelog/{name}.txt' if notes == 'clma' else f'.github/release-notes/{tag}.md'
    mode = changes.get(note_path.encode(), b'').split()
    if len(mode) != 5 or mode[:2] != [b':000000', b'100644'] or mode[4] != b'A':
        return False
    body = git('show', f'{after}:{note_path}').decode()
    if len(body) > 20_000 or re.search(r'\bTODO\b', body, re.I):
        return False
    if notes == 'chen':
        return body.startswith('## 更新内容\n') and bool(re.search(r'^- \S', body, re.M))
    zh, sep, en = body.partition('\n## Changes\n')
    zh_bullets, en_bullets = (re.findall(r'^- (\S[^\n]*)', section, re.M) for section in (zh, en))
    return (body.startswith(f'## CLmA {name}\n') and bool(sep) and bool(zh_bullets)
            and len(zh_bullets) == len(en_bullets) and all(len(b) <= 90 for b in en_bullets))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('project', choices=PROFILES)
    parser.add_argument('--allow-default-push', action='store_true')
    args = parser.parse_args()
    repo, branch, _, _ = PROFILES[args.project]
    env = os.environ
    result = False
    try:
        if env.get('GITHUB_EVENT_NAME') == 'pull_request':
            with open(env['GITHUB_EVENT_PATH'], encoding='utf-8') as stream:
                pr = json.load(stream)['pull_request']
            parents = git('rev-list', '--parents', '-n', '1', 'HEAD').decode().split()
            if (len(parents) == 3 and pr['base']['repo']['full_name'] == repo
                    and pr['base']['ref'] == branch and pr['head']['repo']['full_name'] == repo
                    and parents[2] == pr['head']['sha'] and pr['head']['ref'].startswith('chore/release-')):
                result = release_only(args.project, parents[1], parents[0], pr['head']['ref'])
        elif env.get('GITHUB_EVENT_NAME') == 'push' and env.get('GITHUB_REPOSITORY') == repo:
            ref = env.get('GITHUB_REF', '')
            with open(env['GITHUB_EVENT_PATH'], encoding='utf-8') as stream:
                push = json.load(stream)
            head, parent = git('rev-list', '--parents', '-n', '1', 'HEAD').decode().split()
            if head == push['after'] and ref == f'refs/heads/{branch}' and args.allow_default_push:
                if parent == push['before']:
                    result = release_only(args.project, parent, head)
            elif head == push['after'] and ref.startswith('refs/heads/chore/release-'):
                # A release-branch push may precede its PR. Compare the sole bump
                # commit with the current default tip, not with an untested branch.
                default_tip = git('ls-remote', '--exit-code', 'origin', f'refs/heads/{branch}').decode().split()[0]
                if parent == default_tip:
                    result = release_only(args.project, parent, head, ref.removeprefix('refs/heads/'))
    except (KeyError, TypeError, ValueError, OSError, subprocess.CalledProcessError) as error:
        print(f'Cannot confirm metadata-only release; using normal CI: {error}')
    print(f'release-only={str(result).lower()}')
    with open(env['GITHUB_OUTPUT'], 'a', encoding='utf-8') as stream:
        stream.write(f'release-only={str(result).lower()}\n')


if __name__ == '__main__':
    main()
