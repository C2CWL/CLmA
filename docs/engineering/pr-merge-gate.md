# PR merge and release gates

Enable **Auto-merge** in an individual PR after reviewing it. The repository switch
alone does not enqueue existing or future PRs. GitHub waits for the required check
on the target default branch. The rule requires a PR without unconditional bypasses.
Up-to-date-branch enforcement is off to avoid rebuilding unrelated PRs on every merge.

| Project | Branch | Required GitHub Actions check | Release bump PR workflow |
| --- | --- | --- | --- |
| CLmA | `main` | `CLmA PR gate` | `pr-build.yml` |
| ByMusic | `main` | `build` | `ci.yml` |
| Camera | `main` | `build` | `build.yml` |
| CMyGallery | `main` | `apk` | `release-build.yml` |
| ChenIME | `develop` | `pr-check / lint-and-test` | `pull-request-ci.yml` |
| CDyDownloader | `main` | `apk` | `apk.yml` |
| MycNotes | `main` | `debug` | `android-ci.yml` |

CLmA's PR-only gate requires a successful APK build and unit tests for code and
mixed changes. Pure documentation changes still report the gate without building
an APK. Path-filtered checks such as Android 14 regressions are not global required
checks. ChenIME's PR-specific job name keeps it distinct from its push workflow.

## Metadata-only release PRs

Each required check treats a same-repository `chore/release-*` PR as lightweight
only after validating its merge tree against the base. The version code must
increase by one; only the literal version fields and, for CLmA/ChenIME, the new
notes file for that exact version may differ. The required job still runs and
reports a result; only its full Gradle work is skipped. Any extra source, build
configuration or related file changes keep the original full CI. The branch
name alone never qualifies a PR. The validator runs from the base tree; if it
is unavailable (e.g. the rollout PR itself), CI takes the normal path.

Matching release-branch pushes do not repeat the full build. Separate debug or
check-only workflows may also skip an already merged one-commit metadata bump;
the formal APK workflow and artifact on the default branch still run normally.
The Korea script continues to wait for the same workflow names and required
checks, and to fetch the unsigned artifact for the actual merged SHA.

## Korea release script

[release-pr-gates.patch](../../scripts/release/korea/release-pr-gates.patch) is the shared migration for the
seven projects. Apply it to the original `release.py` in the Korea release script
directory, not on top of the superseded CLmA-only patch. Compare script versions and
ensure no release has a project lock before deployment. Existing automations that
write a default branch must move to PRs before turning on its ruleset.

For a version bump the script waits for the project's PR workflow on the same
repository/head SHA, then requests GitHub Auto-merge with that head pinned. An
already-green PR can merge immediately; otherwise GitHub waits for the applicable
branch checks. The script confirms the PR actually merged and reads back the merge
SHA. It stops on a changed head, closure, or a one-hour wait timeout, without
signing or publishing. After a timeout, check the same PR before resuming; the
GitHub request may still be queued. Immediate merges still request bump-branch
cleanup; a queued auto-merge does not delete the branch ahead of the merge.

The script then builds or downloads the existing push artifact for the **actual
merged SHA**, and signs and publishes it as before. No manual merge, early
publication, or substitution of a PR artifact. The gate and the release build are
separate; this migration does not switch any project to a lighter test suite.

When GitHub asks to approve workflows on a bot-created PR, review its generated
content and click **Approve workflows to run**. The maintenance jobs do not bypass
rules or carry a personal token. A release dry-run does not create or merge a PR.
To roll back enforcement, disable the branch ruleset and optionally Auto-merge;
restore the matching script backup only after checking that no release holds its lock.
