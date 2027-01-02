"""Tests of scripts/game-tests that need no Minecraft: a shell script stands for the game."""

import contextlib
import io
import os
import subprocess
import tempfile
import unittest
from importlib.machinery import SourceFileLoader
from pathlib import Path
from unittest import mock

tests = SourceFileLoader("game_tests", str(Path(__file__).with_name("game-tests"))).load_module()

# Says each test that it is asked for. Some names stand for what can go wrong; a child stays behind each time.
GAME = """#!/usr/bin/env bash
sleep 60 &
for word in "$@"; do case $word in -Dgeode.only=*) names=${word#*=} ;; esac; done
for name in ${names//,/ }; do
  case $name in
  DeadTest) exit 1 ;;
  UnseenTest) exit 0 ;;
  esac
  echo "[Test thread/INFO]: game test: $name"
  case $name in
  RedTest) echo "gametests failed with an exception"; echo "the reason"; echo "	at a.line"; exit 1 ;;
  StuckTest) sleep 60 ;;
  esac
done
"""
# Stands for the one of Java; the number tells whose threads it was asked for.
JSTACK = """#!/usr/bin/env bash
printf '"Render thread" #1\\n   State: WAITING\\n\\tat java.lang.Thread.sleep\\n\\tat a.Lock.take\\n\\n"Other" #2\\n\\tat b.Other\\n\\nasked %s\\n' "$1"
tr '\\0' ' ' <"/proc/$1/cmdline"
"""
# name, tests, the red ones, how many games it took
CASES = [
    ("all green", ["ATest", "BTest"], [], 1),
    ("those behind a fault run too", ["ATest", "RedTest", "BTest"], ["RedTest"], 2),
    ("a game that ends before its first test", ["DeadTest", "BTest"], ["DeadTest"], 2),
    ("one that never ran is not green", ["ATest", "UnseenTest"], ["UnseenTest"], 1),
    ("one that stands still", ["StuckTest", "BTest"], ["StuckTest"], 2),
]

# the file, the variables, what is asked for, where they run
WHERE = [
    (None, {}, [], "here"),
    (None, {}, ["--here"], "here"),
    (None, {}, ["--there"], 75),
    ("other", {}, [], "there"),
    ("other", {}, ["--there"], "there"),
    ("other", {}, ["--here"], 75),
    ("", {}, [], 75),
    ("other", {"GEODE_HERE": "1"}, ["--here"], "here"),
    ("other", {"GEODE_HERE": "1"}, [], "here"),
    ("other", {"GEODE_HERE": "0"}, ["--here"], 75),
    (None, {"GEODE_TESTS_HOST": "other"}, [], "there"),
    (None, {"GEODE_TESTS_HOST": "other"}, ["--here"], 75),
]


class GameTestsTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.run_folder = Path(folder.name)
        self.base = self.run_folder / "base"
        for kind in ("code", "modules"):
            (self.base / "build" / kind).mkdir(parents=True)
        java = self.run_folder / "java"
        java.write_text(GAME)
        java.with_name("jstack").write_text(JSTACK)
        for file in (java, java.with_name("jstack")):
            file.chmod(0o755)
        (self.base / "game-command").write_text(f"{java}\n-Dgeode.modules=there\n-cp\nclasses\nMain")
        (self.base / "game-libs").write_text("")
        for patch in (
            mock.patch.object(tests.shared, "GAMES", self.run_folder),
            mock.patch.object(tests.shared, "plays", lambda _: self.plays),
            mock.patch.multiple(tests, LIMIT_S=2, SHARED_GAMES=1, room=lambda _: 2, cards=lambda *_: {"a:b": 9000}),
            mock.patch.object(tests, "display", lambda *_: ([], [], {})),
            mock.patch.object(tests.signal, "signal"),
        ):
            patch.start()
            self.addCleanup(patch.stop)
        self.plays = False

    def play(self, names):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = tests.play(names, self.run_folder, self.base)
        for game in self.run_folder.glob("g*/state.json"):
            self.assertEqual([], tests.shared.Game(game.parent.name).members())
        return code, out.getvalue()

    def test_every_test_is_known_and_no_game_is_left(self):
        for name, names, red, games in CASES:
            with self.subTest(name):
                for old in self.run_folder.glob("g*[0-9]"):
                    tests.shutil.rmtree(old)
                code, said = self.play(names)
                results = {it.split()[-1]: it.split()[0] for it in said.splitlines() if it[:6] in ("passed", "FAILED")}
                self.assertEqual({it: "FAILED" if it in red else "passed" for it in names}, results)
                self.assertEqual(int(bool(red)), code)
                self.assertEqual(games, len(list(self.run_folder.glob("g*[0-9]"))))

    def test_only_what_is_left_of_a_run_that_is_over_is_lost(self):
        rows = [
            ("its command runs", tests.RUNS / f"20260101-000000-{os.getpid()}" / "g1", False),
            ("its command is gone", tests.RUNS / "20260101-000000-999999999" / "g1", True),
            ("a shared game", tests.RUNS.parent / "games" / "g1", False),
        ]
        for name, folder, is_lost in rows:
            with self.subTest(name):
                self.assertEqual(is_lost, tests.is_lost(tests.shared.new_mark(folder)))

    def test_the_reason_of_a_fault_is_said(self):
        self.assertIn("    the reason\n    the game ended with 1", self.play(["RedTest"])[1])

    def test_a_game_that_stands_still_says_where(self):
        said = self.play(["StuckTest"])[1]
        self.assertRegex(said, r'"Render thread" #1\n.*WAITING\n.*at a.Lock.take\n    all threads: .*\n    nothing new for 2 s')
        self.assertNotIn("b.Other", said)
        self.assertRegex((self.run_folder / "g1/threads").read_text(), r"asked \d+\n\S*bash \S*/java .*-Dgeode.only=StuckTest")

    def test_the_games_end_when_a_person_begins_to_play(self):
        self.plays = True
        self.assertEqual(tests.PLAYS, self.play(["StuckTest"])[0])

    def test_all_names_are_tests(self):
        known = set(tests.all_tests())
        self.assertEqual(set(), {*tests.OTHERS, *tests.RED, *tests.ALONE, *tests.LONG} - known)


class CardsTest(unittest.TestCase):
    """Two cards with 9.6 and 5.6 GB free: the games share them, and 2 GB stay free on each."""

    def setUp(self):
        said = mock.Mock(stdout="0x278210DE, 9600\n0x2D0510DE, 5600\n")
        for patch in (
            mock.patch.object(tests.shutil, "which", lambda _: "there"),
            mock.patch.object(tests.subprocess, "run", lambda *_, **__: said),
            mock.patch.object(tests.shared, "free_mb", lambda: 100_000),
            mock.patch.object(tests, "idle_s", mock.Mock(side_effect=[0, 100])),
            mock.patch.object(tests.time, "sleep"),
        ):
            patch.start()
            self.addCleanup(patch.stop)

    def test_games_that_begin_at_once_share_the_cards(self):
        games = []
        for _ in range(tests.MOST_GAMES):
            free = tests.cards(games)
            games.append(mock.Mock(card=max(free, key=free.get), started=tests.time.monotonic()))
        self.assertGreater(min(tests.cards(games).values()), tests.CARD_FREE_MB)
        self.assertEqual({"10de:2782", "10de:2d05"}, {it.card for it in games})
        for game in games:
            game.started -= tests.FILLS_S
        self.assertEqual({"10de:2782": 9600, "10de:2d05": 5600}, tests.cards(games))

    def test_a_full_card_takes_no_game(self):
        self.assertEqual(2, tests.room({"a": tests.CARD_FREE_MB + 2 * tests.CARD_NEEDS_MB, "b": 1000}))
        tests.idle_s.side_effect = [0, 100]
        self.assertEqual(tests.MOST_GAMES, tests.room({}))


class WhereTest(unittest.TestCase):
    """Where the tests run: here, on the other machine, or not at all (75)."""

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.home = Path(folder.name)
        self.file = self.home / ".config/geode/tests-host"
        self.file.parent.mkdir(parents=True)

    def env(self, name, more):
        self.file.unlink(missing_ok=True)
        if name is not None:
            self.file.write_text(f"{name}\n")
        kept = {key: it for key, it in os.environ.items() if key not in ("GEODE_TESTS_HOST", "GEODE_HERE")}
        return {**kept, "HOME": str(self.home), **more}

    def where(self, words):
        ran = []

        def ssh(call, **_):
            self.assertEqual(["ssh", "-tt", "other"], call[:3])
            ran.append("there")
            return mock.Mock(returncode=0)

        with (
            mock.patch.object(tests.shared, "HOST_FILE", self.file),
            mock.patch.object(tests.shared, "plays", lambda _: False),
            mock.patch.object(tests, "here", lambda _: ran.append("here") or 0),
            mock.patch.object(tests, "git", lambda *words: "" if words[0] == "status" else "a"),
            mock.patch.object(tests.subprocess, "run", ssh),
            mock.patch.object(tests.signal, "signal"),
            contextlib.redirect_stderr(io.StringIO()),
            self.assertRaises(SystemExit) as end,
        ):
            tests.main([*words, "HudTest"])
        return ran[0] if ran else end.exception.code

    def test_no_test_game_starts_where_another_machine_has_them(self):
        for name, more, words, expected in WHERE:
            env = self.env(name, more)
            with self.subTest(name=name, more=more, words=words), mock.patch.dict(os.environ, env, clear=True):
                self.assertEqual(expected, self.where(words))

    def test_the_hidden_display_starts_nothing_there(self):
        headless = Path(tests.__file__).with_name("headless")
        for more in ({}, {"GEODE_TESTS_HOST": "other"}):
            env = self.env(None if more else "other", more)
            done = subprocess.run([headless, "5", "false"], check=False, env=env, capture_output=True, text=True)
            self.assertEqual((75, 1), (done.returncode, done.stdout.count("\n")), done.stdout)
            self.assertIn("No test game starts on this PC", done.stdout)


if __name__ == "__main__":
    unittest.main()
