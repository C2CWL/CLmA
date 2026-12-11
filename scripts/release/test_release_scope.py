"""Exercise the real merge-tree classifier without building or opening release PRs."""
import json
import os
from pathlib import Path
import runpy
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parents[2] / '.github/scripts/release_scope.py'
PROFILES = runpy.run_path(str(SCRIPT))['PROFILES']


class ReleaseScopeTest(unittest.TestCase):
    def new_repo(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root = Path(tmp.name)
        self.repo = root / 'checkout'
        self.repo.mkdir()
        self.event = root / 'event.json'
        self.output = root / 'output'
        self.git('init', '-q')
        self.git('config', 'user.name', 'CI Test')
        self.git('config', 'user.email', 'ci@example.invalid')

    def git(self, *args):
        return subprocess.check_output(['git', *args], cwd=self.repo, text=True).strip()

    def file(self, path, content):
        p = self.repo / path
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content, encoding='utf-8')

    def commit(self, title):
        self.git('add', '-A')
        self.git('commit', '-qm', title)
        return self.git('rev-parse', 'HEAD')

    def exercise(self, project, case='valid', event='pull_request', allow_default=False):
        self.new_repo()
        repo, base, style, notes = PROFILES[project]
        path = 'gradle.properties' if style == 'properties' else 'app/build.gradle.kts'
        if style == 'code':
            old = 'versionCode = 42\nversionName = versionCode.toString()\n'
            new, tag = old.replace('42', '43'), '43'
        else:
            tag = 'v1.4-chen' if style == 'chen' else 'v1.4'
            before = '1.3-chen' if style == 'chen' else '1.3'
            old = (f'app.versionCode=42\napp.versionName={before}\napp.lastVersionName=1.3\n'
                   if style == 'properties' else f'versionCode = 42\nversionName = "{before}"\n')
            new = old.replace('42', '43').replace(before, tag[1:], 1)
        head_ref = f'chore/release-{tag}' if case != 'wrong-branch' else 'feat/regular'
        self.file(path, old)
        self.file('source.kt', 'original\n')
        base_sha = self.commit('base')
        self.git('branch', '-M', base)
        self.git('checkout', '-qb', head_ref)
        if case == 'mixed-gradle':
            new += 'implementation("changed:dependency:1")\n'
        if case == 'bad-code':
            new = new.replace('43', '44', 1)
        if case == 'downgrade':
            new = new.replace('1.4', '1.2', 1)
        self.file(path, new)
        if case == 'changed-file-mode':
            (self.repo / path).chmod(0o755)
        if case == 'extra-file':
            self.file('source.kt', 'changed\n')
        if case == 'renamed-source':
            self.git('mv', 'source.kt', 'notes.md')
        if notes == 'clma' and case != 'missing-notes':
            self.file('app/src/main/assets/changelog/1.4.txt',
                      '## CLmA 1.4\n- 修复示例\n\n## Changes\n- Fix example\n'
                      if case != 'bad-notes' else '## CLmA 1.4\n- TODO\n')
        if notes == 'chen':
            self.file(f'.github/release-notes/{tag}.md', '## 更新内容\n- 修复示例\n')
        head = self.commit('version metadata')
        if event == 'pull_request':
            self.git('checkout', '-q', base)
            self.git('merge', '--no-ff', '--quiet', '-m', 'synthetic PR merge', head)
            payload = {'pull_request': {'base': {'ref': base, 'repo': {'full_name': repo}},
                        'head': {'ref': head_ref, 'sha': head,
                                 'repo': {'full_name': 'other/fork' if case == 'fork' else repo}}}}
            ref = 'refs/pull/1/merge'
        elif event == 'branch-push':
            self.git('remote', 'add', 'origin', str(self.repo))
            ref = f'refs/heads/{head_ref}'
            payload = {'before': '0' * 40, 'after': head}
        else:
            ref = f'refs/heads/{base}'
            payload = {'before': base_sha, 'after': head}
        self.event.write_text(json.dumps(payload), encoding='utf-8')
        self.output.write_text('', encoding='utf-8')
        env = dict(os.environ, GITHUB_EVENT_NAME='pull_request' if event == 'pull_request' else 'push',
                   GITHUB_EVENT_PATH=str(self.event), GITHUB_OUTPUT=str(self.output),
                   GITHUB_REPOSITORY=repo, GITHUB_REF=ref)
        args = ['python3', str(SCRIPT), project] + (['--allow-default-push'] if allow_default else [])
        subprocess.run(args, cwd=self.repo, env=env, check=True, capture_output=True, text=True)
        return self.output.read_text().strip() == 'release-only=true'

    def test_seven_projects_accept_only_their_exact_metadata(self):
        for project in PROFILES:
            with self.subTest(project=project):
                self.assertTrue(self.exercise(project))

    def test_mixed_changes_or_wrong_event_context_fall_back_to_build(self):
        cases = [('bymusic', c) for c in ('mixed-gradle', 'extra-file', 'renamed-source', 'bad-code', 'downgrade', 'fork', 'wrong-branch',
                                            'changed-file-mode')]
        cases.extend(('clma', c) for c in ('missing-notes', 'bad-notes'))
        for project, case in cases:
            with self.subTest(project=project, case=case):
                self.assertFalse(self.exercise(project, case))

    def test_release_branch_push_validates_against_current_default_tip(self):
        self.assertTrue(self.exercise('bymusic', event='branch-push'))

    def test_formal_build_on_default_branch_is_never_skipped(self):
        self.assertFalse(self.exercise('bymusic', event='default-push'))

    def test_opted_in_debug_workflow_skips_redundant_default_branch_build(self):
        self.assertTrue(self.exercise('mycnotes', event='default-push', allow_default=True))
