"""Tests of scripts/addresses, each in a small repo of its own."""

import os
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("addresses")
ANNA = "1+anna@users.noreply.github.com"
GITHUB = "noreply@github.com"
PRIVATE = "anna@example.com"

# name, author and committer of each commit after main, places that must be named
CASES = [
    ("nothing new", [], []),
    ("noreply addresses", [(ANNA, ANNA), (ANNA, GITHUB)], []),
    ("private author", [(PRIVATE, ANNA)], ["author"]),
    ("private committer", [(ANNA, PRIVATE)], ["committer"]),
    ("private below a good one", [(PRIVATE, PRIVATE), (ANNA, ANNA)], ["author", "committer"]),
    (
        "looks like noreply",
        [("a@users.noreply.github.com.example.com", "noreply@github.com.example.com")],
        ["author", "committer"],
    ),
    ("noreply of another", [("anna-noreply@github.com", ANNA)], ["author"]),
]


class AddressesTest(unittest.TestCase):
    def git(self, *words, author=ANNA, committer=ANNA):
        env = {"PATH": os.environ["PATH"], "GIT_CONFIG_GLOBAL": "/dev/null", "GIT_CONFIG_SYSTEM": "/dev/null"}
        env |= {"GIT_AUTHOR_NAME": "Anna", "GIT_COMMITTER_NAME": "Anna"}
        env |= {"GIT_AUTHOR_EMAIL": author, "GIT_COMMITTER_EMAIL": committer}
        return subprocess.run(
            ["git", *words], cwd=self.repo, env=env, check=True, capture_output=True, text=True
        ).stdout.strip()

    def commit(self, author, committer):
        self.git("commit", "--allow-empty", "-m", "a", author=author, committer=committer)
        return self.git("rev-parse", "--short", "HEAD")

    def start(self):
        """A repo whose main has a private address already."""
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.repo = folder.name
        self.git("init", "-b", "main")
        self.commit(PRIVATE, PRIVATE)

    def check(self, places, commits):
        env = {"PATH": os.environ["PATH"]}
        run = subprocess.run([SCRIPT], check=False, cwd=self.repo, env=env, capture_output=True, text=True)
        self.assertEqual(bool(places), run.returncode != 0, run.stderr)
        self.assertNotIn("example.com", run.stdout + run.stderr)
        named = [line for line in run.stderr.splitlines() if "private address" in line]
        self.assertEqual([place in line for place, line in zip(places, named, strict=True)], [True] * len(places))
        self.assertTrue(all(line.split(":")[0] in commits for line in named), named)

    def test_commits_after_main(self):
        for name, commits, places in CASES:
            with self.subTest(name):
                self.start()
                self.git("update-ref", "refs/remotes/origin/main", "HEAD")
                self.check(places, [self.commit(*one) for one in commits])

    def test_merge_of_github_without_origin_main(self):
        for name, author, places in [("good", ANNA, []), ("private", PRIVATE, ["author"])]:
            with self.subTest(name):
                self.start()
                self.git("switch", "-c", "topic")
                commit = self.commit(author, ANNA)
                self.git("switch", "main")
                self.git("merge", "--no-ff", "-m", "a", "topic", committer=GITHUB)
                self.check(places, [commit])

    def test_push(self):
        """Through git and the hook, from a clone whose server has a private address already."""
        for name, commits, places in CASES:
            with self.subTest(name):
                self.start()
                server = f"{self.repo}/server.git"
                self.git("init", "--bare", server)
                self.git("remote", "add", "origin", server)
                self.git("push", "origin", "main")
                scripts = Path(self.repo, "scripts")
                scripts.symlink_to(SCRIPT.parent)
                self.git("config", "core.hooksPath", "scripts/hooks")
                self.git("switch", "-c", "topic")
                for one in commits:
                    self.commit(*one)
                if not places:
                    self.git("push", "origin", "topic")
                    self.git("push", "origin", "--delete", "topic")
                    continue
                with self.assertRaises(subprocess.CalledProcessError) as refused:
                    self.git("push", "origin", "topic")
                self.assertEqual(refused.exception.stderr.count("private address"), len(places))
                self.assertNotIn("example.com", refused.exception.stderr)
                self.assertEqual(self.git("ls-remote", "origin", "topic"), "")

    def test_first_commit_of_all(self):
        self.start()
        self.check([], [])


if __name__ == "__main__":
    unittest.main()
