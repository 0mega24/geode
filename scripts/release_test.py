"""Tests of release.py, in a small repository with a remote on disk and a `gh` that only writes down what it is told."""

import hashlib
import json
import os
import subprocess
import tempfile
import tomllib
import unittest
import zipfile
from pathlib import Path
from unittest import mock

import release

HERE = Path(__file__).resolve().parent.parent
INDEX = """hash-format = "sha256"

[[files]]
file = "config/geode/settings.json"
hash = "00"
preserve = true

[[files]]
file = "config/other.json"
hash = "00"
"""
# Keeps its releases in a file and says what the branch of the players was at each call.
GH = """#!/usr/bin/env python3
import hashlib, json, os, pathlib, subprocess, sys
state = pathlib.Path(os.environ["GH_STATE"])
now = json.loads(state.read_text()) if state.exists() else {"calls": [], "assets": None}
command, files = sys.argv[2], [a for a in sys.argv[4:] if a.endswith((".jar", ".zip"))]
branch = subprocess.run(["git", "ls-remote", "origin", "refs/heads/release"], capture_output=True, text=True).stdout
now["calls"].append([command, bool(branch)])
state.write_text(json.dumps(now))
if command == "view" and now["assets"] is None:
    sys.exit("release not found")
if command == "view":
    print(json.dumps({"assets": [{"name": n, "digest": d} for n, d in now["assets"].items()]}))
if command in ("create", "upload"):
    now["assets"] = now["assets"] or {}
    for f in map(pathlib.Path, files):
        now["assets"][f.name] = "sha256:" + hashlib.sha256(f.read_bytes()).hexdigest()
state.write_text(json.dumps(now))
"""
JAR = "geode-26.3-0.2.0.jar"


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.top = Path(folder.name)
        self.root = self.top / "repo"
        tools = self.top / "tools"
        tools.mkdir()
        self.tool(tools / "gh", GH)
        self.packwiz = tools / "packwiz"
        self.tool(self.packwiz, "#!/bin/sh\n")
        env = {
            "PATH": f"{tools}:{os.environ['PATH']}",
            "GH_STATE": str(self.top / "gh.json"),
            "GIT_CONFIG_GLOBAL": str(self.top / "gitconfig"),
            "GIT_CONFIG_SYSTEM": "/dev/null",
            "TAG": "",
        }
        for patch in (
            mock.patch.dict(os.environ, env),
            mock.patch.object(release, "ROOT", self.root),
            mock.patch.object(release, "OUT", self.root / "build/release"),
            mock.patch.object(release, "BOOT_SHA256", hashlib.sha256(b"boot").hexdigest()),
            mock.patch.object(release, "download", self.download),
            mock.patch("time.sleep"),
        ):
            patch.start()
            self.addCleanup(patch.stop)
        self.jar_is_online = True
        self.git("init", "-q", "--bare", "-b", "main", self.top / "origin", at=self.top)
        self.git("init", "-q", "-b", "main", self.root, at=self.top)
        self.git("remote", "add", "origin", self.top / "origin")
        self.write("pack/index.toml", INDEX)
        self.write("pack/config/other.json", "from git")
        self.write("pack/sync.py", "")
        self.version("0.1.0")
        self.commit("feat: first")

    def tool(self, path, text):
        path.write_text(text)
        path.chmod(0o755)

    def download(self, url):
        if url == release.BOOT:
            return b"boot"
        if not self.jar_is_online:
            raise OSError("404")
        return (self.root / "build/release" / url.rsplit("/", 1)[1]).read_bytes()

    def git(self, *args, at=None):
        who = ("-c", "user.name=t", "-c", "user.email=t@localhost")
        command = ["git", *who, *map(str, args)]
        return subprocess.run(command, cwd=at or self.root, check=True, capture_output=True, text=True).stdout.strip()

    def write(self, name, text):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)

    def version(self, mod, pack=None):
        self.write("mod/gradle.properties", f"version={mod}\nminecraft_version=26.3\n")
        self.write(
            "pack/pack.toml",
            f'name = "Geode"\nversion = "{pack or mod}"\n[versions]\nfabric = "0.20.1"\nminecraft = "26.3"\n',
        )

    def commit(self, title):
        self.git("add", "mod", "pack")
        self.git("commit", "-qm", title)
        self.git("push", "-q", "origin", "HEAD")

    def merge(self, branch, *message):
        self.git("switch", "-qc", branch)
        self.git("commit", "-q", "--allow-empty", "-m", f"wip {branch}")
        self.git("switch", "-q", "main")
        self.git("merge", "-q", "--no-ff", branch, *(part for text in message for part in ("-m", text)))

    def tag(self, name):
        self.git("tag", "-m", name, name)
        os.environ["TAG"] = name

    def made(self):
        """A tag 0.2.0 on main with its files."""
        self.version("0.2.0")
        self.commit("feat: second")
        self.tag("v0.2.0")
        self.write(f"mod/build/libs/{JAR}", "the jar")
        release.files()

    def gh(self):
        return json.loads((self.top / "gh.json").read_text())

    def online_branch(self):
        self.git("fetch", "-q", "origin")
        return self.git("for-each-ref", "refs/remotes/origin/release", "--format=%(objectname)")

    # Is this commit the version?

    def test_a_tag_of_the_version_on_main_is_good(self):
        self.tag("v0.1.0")
        self.assertEqual("0.1.0", release.check())

    def test_mod_and_pack_have_one_version(self):
        self.version("0.2.0", "0.1.0")
        self.commit("feat: half")
        with self.assertRaisesRegex(SystemExit, "0.2.0.*0.1.0"):
            release.check()

    def test_the_tag_is_the_version(self):
        for name in ("v0.1.1", "0.1.0", "v0.1.0-$(id)"):
            self.tag(name)
            with self.assertRaisesRegex(SystemExit, "not v0.1.0"):
                release.check()

    def test_the_tag_is_on_main(self):
        self.git("switch", "-qc", "side")
        self.commit_empty()
        self.tag("v0.1.0")
        with self.assertRaisesRegex(SystemExit, "not on main"):
            release.check()

    def test_the_tag_is_the_commit_at_hand(self):
        self.tag("v0.1.0")
        self.commit_empty()
        self.git("push", "-q", "origin", "main")
        with self.assertRaisesRegex(SystemExit, "another commit"):
            release.check()

    def commit_empty(self):
        self.git("commit", "-q", "--allow-empty", "-m", "more")

    def test_an_old_tag_does_not_take_players_back(self):
        self.made()
        release.publish()
        self.git("fetch", "-q", "origin")
        self.git("checkout", "-q", "main~1")
        self.tag("v0.1.0")
        with self.assertRaisesRegex(SystemExit, "newer"):
            release.check()

    # Does the number say what changed?

    def raised(self, version, title="chore: raise the version"):
        """The commit at hand is this version, with its tag, and pushed."""
        self.version(version)
        self.commit(title)
        self.tag(f"v{version}")
        self.git("fetch", "-q", "origin")

    def test_a_version_is_one_step_after_the_last(self):
        self.raised("0.1.9")
        for good in ("0.1.10", "0.2.0", "1.0.0"):
            with self.subTest(good):
                self.raised(good)
                self.assertEqual(good, release.check())
                self.git("tag", "-d", f"v{good}")
        for bad in ("0.1.8", "0.1.11", "0.2.1", "0.3.0", "1.1.0", "2.0.0"):
            with self.subTest(bad):
                self.raised(bad)
                with self.assertRaisesRegex(SystemExit, "one step after v0.1.9"):
                    release.check()
                self.git("tag", "-d", f"v{bad}")

    def test_a_patch_has_only_repairs(self):
        self.tag("v0.1.0")
        self.merge("one", "fix(hud): one")
        self.merge("two", "Merge pull request #2 from somebody/two", "perf: two, a feat!")
        self.raised("0.1.1")
        self.assertEqual("0.1.1", release.check())

    def test_a_patch_with_something_new_stops_and_names_it(self):
        for title in ("feat: new", "feat(hud): new", "fix!: new", "refactor(core)!: new"):
            with self.subTest(title):
                self.git("tag", "-f", "v0.1.0")
                self.merge("new", "Merge pull request #2 from somebody/new", title)
                self.git("branch", "-D", "new")
                self.merge("old", "fix: old")
                self.git("branch", "-D", "old")
                self.raised("0.1.1")
                with self.assertRaises(SystemExit) as stop:
                    release.check()
                self.assertIn(title, str(stop.exception))
                self.assertNotIn("fix: old", str(stop.exception))
                self.git("tag", "-d", "v0.1.1")
                self.raised("0.2.0")
                self.assertEqual("0.2.0", release.check())
                self.git("tag", "-d", "v0.2.0")
                self.version("0.1.0")
                self.commit("chore: back")

    def test_from_1_0_on_a_break_is_a_major(self):
        self.raised("1.0.0")
        self.merge("new", "feat: new")
        self.raised("1.1.0")
        self.assertEqual("1.1.0", release.check())
        self.merge("break", "feat(core)!: other settings")
        self.raised("1.2.0")
        with self.assertRaises(SystemExit) as stop:
            release.check()
        self.assertIn("feat(core)!: other settings", str(stop.exception))
        self.git("tag", "-d", "v1.2.0")
        self.raised("2.0.0")
        self.assertEqual("2.0.0", release.check())

    def test_the_number_is_checked_before_there_is_a_tag(self):
        self.git("tag", "v0.1.0")
        self.merge("one", "feat: one")
        self.assertEqual("0.1.0", release.check())
        self.version("0.1.1")
        self.commit("chore: raise the version")
        with self.assertRaisesRegex(SystemExit, "feat: one"):
            release.check()

    # A repair while main has new things

    def hotfix(self, version="0.1.1", title="fix: repair"):
        """v0.1.0, then something new on main, then this version on the branch hotfix."""
        self.git("tag", "v0.1.0")
        self.merge("new", "feat: new")
        self.git("push", "-q", "origin", "main")
        self.git("switch", "-qc", "hotfix", "v0.1.0")
        self.raised(version, title)

    def test_a_patch_may_come_from_hotfix(self):
        self.hotfix()
        self.assertEqual("0.1.1", release.check())
        self.assertEqual("- fix: repair\n", release.notes())

    def test_only_a_patch_comes_from_hotfix(self):
        self.hotfix("0.2.0")
        with self.assertRaisesRegex(SystemExit, "not on main"):
            release.check()

    def test_a_patch_from_another_branch_stops(self):
        self.hotfix()
        self.git("push", "-q", "origin", "hotfix:other", ":hotfix")
        self.git("fetch", "-q", "--prune", "origin")
        with self.assertRaisesRegex(SystemExit, "not on main"):
            release.check()

    def test_hotfix_has_only_repairs(self):
        self.hotfix(title="feat: more")
        with self.assertRaisesRegex(SystemExit, "feat: more"):
            release.check()

    def test_hotfix_does_not_bring_main_along(self):
        self.hotfix()
        self.git("tag", "-d", "v0.1.1")
        self.git("merge", "-q", "--no-edit", "main")
        self.git("push", "-q", "origin", "hotfix")
        self.tag("v0.1.1")
        with self.assertRaisesRegex(SystemExit, "feat: new"):
            release.check()

    def test_hotfix_starts_at_the_last_tag(self):
        self.git("tag", "v0.1.0")
        self.raised("0.2.0")
        self.git("switch", "-qc", "hotfix", "v0.1.0")
        self.raised("0.1.1", "fix: repair")
        with self.assertRaisesRegex(SystemExit, "newer.*last tag"):
            release.check()

    def test_the_next_version_has_the_hotfix_in_it(self):
        self.hotfix()
        self.write(f"mod/build/libs/{JAR.replace('0.2.0', '0.1.1')}", "the jar")
        release.files()
        release.publish()
        self.git("switch", "-q", "main")
        self.raised("0.2.0")
        with self.assertRaisesRegex(SystemExit, "newer.*merge the branch hotfix into main"):
            release.check()
        self.git("tag", "-d", "v0.2.0")
        self.git("reset", "-q", "--hard", "HEAD~1")
        self.git("merge", "-q", "--no-ff", "--no-edit", "hotfix")
        self.git("push", "-qf", "origin", "main")
        self.raised("0.2.0")
        self.assertEqual("0.2.0", release.check())

    # The files

    def test_the_pack_has_the_jar_and_comes_from_git(self):
        self.write("pack/config/other.json", "from the owner's game")
        self.git("update-index", "--assume-unchanged", "pack/config/other.json")
        self.made()
        out = self.root / "build/release"
        mod = tomllib.loads((out / "pack/mods/geode.pw.toml").read_text())
        self.assertEqual(JAR, mod["filename"])
        self.assertEqual(f"https://github.com/0mega24/geode/releases/download/v0.2.0/{JAR}", mod["download"]["url"])
        self.assertEqual(hashlib.sha256(b"the jar").hexdigest(), mod["download"]["hash"])
        self.assertEqual("from git", (out / "pack/config/other.json").read_text())
        self.assertFalse((self.root / "pack/mods/geode.pw.toml").exists())

    def test_the_instance_follows_the_branch_of_the_players(self):
        self.made()
        with zipfile.ZipFile(self.root / "build/release/Geode.zip") as z:
            names = {"instance.cfg", "geode.png", "mmc-pack.json", "minecraft/packwiz-installer-bootstrap.jar"}
            self.assertEqual(names, set(z.namelist()))
            settings, parts = z.read("instance.cfg").decode(), json.loads(z.read("mmc-pack.json"))
        self.assertIn(r'PreLaunchCommand="\"$INST_JAVA\" -jar packwiz-installer-bootstrap.jar https://', settings)
        self.assertIn('/0mega24/geode/release/pack/pack.toml"\n', settings)
        self.assertNotIn("/home/", settings)
        self.assertIn("\niconKey=geode\n", settings)
        self.assertEqual(
            {"net.minecraft": "26.3", "net.fabricmc.intermediary": "26.3", "net.fabricmc.fabric-loader": "0.20.1"},
            {part["uid"]: part["version"] for part in parts["components"]},
        )

    def test_a_lost_mark_stops_the_release(self):
        self.tool(self.packwiz, "#!/bin/sh\nsed -i /preserve/d index.toml\n")
        with self.assertRaisesRegex(SystemExit, "config/geode/settings.json"):
            self.made()

    def test_the_notes_are_the_merges_since_the_last_tag(self):
        self.merge("old", "feat: old")
        self.git("tag", "v0.1.0")
        self.merge("one", "feat(hud): one", "Words of the body.")
        self.merge("two", "Merge pull request #2 from somebody/two", "fix: two")
        self.assertEqual("- fix: two\n- feat(hud): one\n", release.notes())
        self.git("tag", "v0.2.0")
        self.assertEqual("- fix: two\n- feat(hud): one\n", release.notes())

    # Putting it online

    def test_the_branch_moves_after_the_release(self):
        self.made()
        release.publish()
        self.assertEqual([["view", False], ["create", False]], self.gh()["calls"])
        self.assertEqual({JAR, "Geode.zip"}, set(self.gh()["assets"]))
        new = self.online_branch()
        self.assertEqual(self.git("rev-parse", "v0.2.0^{commit}"), self.git("rev-parse", f"{new}^"))
        changed = self.git("diff", "--name-only", "v0.2.0", new).split()
        self.assertEqual(["pack/mods/geode.pw.toml"], changed)
        self.assertIn(JAR, self.git("show", f"{new}:pack/mods/geode.pw.toml"))
        self.assertEqual("", self.git("status", "--porcelain", "-uno"))

    def test_no_jar_online_no_pack(self):
        self.made()
        self.jar_is_online = False
        with self.assertRaisesRegex(SystemExit, "not online"):
            release.publish()
        self.assertEqual("", self.online_branch())
        self.jar_is_online = True
        release.publish()
        self.assertNotEqual("", self.online_branch())
        self.assertEqual(["view", "create", "view", "edit"], [name for name, _ in self.gh()["calls"]])

    def test_a_second_run_sends_only_what_is_missing(self):
        self.made()
        release.publish()
        state = self.gh()
        del state["assets"]["Geode.zip"]
        (self.top / "gh.json").write_text(json.dumps({**state, "calls": []}))
        self.git("fetch", "-q", "origin")
        release.publish()
        self.assertEqual(["view", "upload", "edit"], [name for name, _ in self.gh()["calls"]])
        self.assertEqual({JAR, "Geode.zip"}, set(self.gh()["assets"]))

    def test_publishing_needs_a_tag(self):
        with self.assertRaisesRegex(SystemExit, "TAG"):
            release.publish()

    # The pack of this repository

    def test_an_update_keeps_what_players_set_in_geode(self):
        listed = tomllib.loads((HERE / "pack/index.toml").read_text())["files"]
        kept = {entry["file"] for entry in listed if entry.get("preserve")}
        ours = subprocess.check_output(["git", "ls-files", "config/geode"], cwd=HERE / "pack", text=True)
        self.assertEqual(set(), set(ours.split()) - kept)


if __name__ == "__main__":
    unittest.main()
