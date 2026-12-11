# CLmA PR merge gate

`CLmA PR gate` is the stable, PR-only check for `main`. Source and mixed changes must
pass the same APK build and unit tests used by `build.yml`. Documentation-only changes
still report the gate result without building the APK. A failed or skipped source build
is not a passing gate. Path-filtered jobs such as Android 14 privacy regressions are not
global required checks. Existing push and release artifact behavior stays in `build.yml`.

## Enable in this order

1. Merge the workflow change after its PR runs pass. The new required check must be
   available before making it mandatory. Existing PRs need a fresh run with the new
   workflow before attempting to merge them under the rule.
2. Apply `scripts/release/korea/release-pr-gate.patch` to the live Korea release script
   after comparing versions and checking that no CLmA release is active. This keeps
   auto-release working: the bump PR waits for `pr-build.yml`, squash merges only the
   checked head, then uses the same `build.yml` push artifact from the merged SHA.
3. Target `refs/heads/main` with an active ruleset requiring the `CLmA PR gate` check
   from GitHub Actions. Do not add unconditional bypasses. Leave up-to-date-branch
   enforcement off in this pilot, so independent PRs don't require repeated rebuilds.
   Allow auto-merge in repository settings; opting in remains a per-PR decision.

Confirm a docs-only PR skips the APK build but passes the gate. Confirm a normal PR
waits for the real build, and a failed gate blocks merging. Release dry-run is safe;
exercise the full release path only on an authorized release. To roll back enforcement,
disable the ruleset (and disable repository auto-merge if wanted).
