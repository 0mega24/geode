"""Tests of scripts/game that need no Minecraft: a `sleep` stands for the game."""

import json
import os
import signal
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from importlib.machinery import SourceFileLoader
from pathlib import Path
from unittest import mock

game = SourceFileLoader("game", str(Path(__file__).with_name("game"))).load_module()


class GameTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        home = Path(folder.name)
        for patch in (
            mock.patch.multiple(game, GAMES=home, QUIET=home / "quiet"),
            mock.patch.object(game, "plays", lambda _: self.plays),
            mock.patch.dict(os.environ, GEODE_AGENT="anna"),
        ):
            patch.start()
            self.addCleanup(patch.stop)
        self.plays = False
        self.child = subprocess.Popen(["sleep", "60"], start_new_session=True)
        self.addCleanup(self.child.wait)
        self.addCleanup(self.child.kill)
        self.one = game.Game("g1")
        self.one.folder.mkdir()
        began = next(start for pid, _, start, _ in game.processes() if pid == self.child.pid)
        state = {"pid": self.child.pid, "start": began, "owner": "anna", "label": "anna", "used": time.time()}
        (self.one.folder / "state.json").write_text(json.dumps(state))

    def after(self, seconds):
        self.one.set(used=time.time() - seconds)

    def test_a_game_is_frozen_when_nobody_needs_it(self):
        rows = [
            ("just used", 0, False, "", "awake"),
            ("a minute without work", 61, False, "", "frozen"),
            ("the person plays", 0, True, "", "frozen"),
            ("a speed test of another game", 0, False, f"{os.getpid()} g2", "frozen"),
            ("its own speed test", 0, False, f"{os.getpid()} g1", "awake"),
            ("a speed test that ended", 0, False, "999999999 g2", "awake"),
        ]
        for name, seconds, plays, quiet, state in rows:
            with self.subTest(name):
                self.one.signal(signal.SIGCONT)
                self.after(seconds)
                self.plays = plays
                game.QUIET.write_text(quiet)
                game.look_after(self.one)
                time.sleep(0.05)
                self.assertEqual(state, self.one.how())

    def test_a_command_keeps_its_game_awake_but_not_while_the_person_plays(self):
        for name, plays, state in [("works", False, "awake"), ("the person plays", True, "frozen")]:
            with self.subTest(name), self.one.lock():
                self.after(100)
                self.plays = plays
                game.look_after(self.one)
                time.sleep(0.05)
                self.assertEqual(state, self.one.how())

    def test_only_who_has_the_game_may_use_it(self):
        rows = [("own", "anna", 0, None), ("of another", "ben", 0, 1), ("lost after 10 minutes", "anna", 601, 1)]
        for name, owner, seconds, code in rows:
            with self.subTest(name):
                self.one.set(owner=owner)
                self.after(seconds)
                if code is None:
                    self.assertEqual("g1", game.mine("g1").name)
                else:
                    with self.assertRaises(SystemExit) as ended, mock.patch("sys.stderr"):
                        game.mine("g1")
                    self.assertEqual(code, ended.exception.code)

    def test_a_game_that_is_open_and_nobody_elses_can_be_taken(self):
        rows = [
            ("free", None, 0, True),
            ("mine already", "anna", 0, True),
            ("of another", "ben", 0, False),
            ("lost by another", "ben", 601, True),
        ]
        for name, owner, seconds, is_taken in rows:
            with self.subTest(name):
                self.one.set(owner=owner)
                self.after(seconds)
                self.assertEqual(is_taken, game.next_free() is not None)

    def test_nobody_works_while_the_person_plays(self):
        self.plays = True
        with self.assertRaises(SystemExit) as ended, mock.patch("sys.stderr"):
            game.mine("g1")
        self.assertEqual(game.PLAYS, ended.exception.code)

    def test_a_number_that_another_program_got_later_is_left_alone(self):
        self.one.set(start="1")
        self.one.signal(signal.SIGKILL)
        time.sleep(0.05)
        self.assertIsNone(self.child.poll())

    def test_a_game_is_ended_only_when_its_last_process_is_gone(self):
        slow = "trap '' TERM; sleep 60 & echo; wait; wait"
        first = subprocess.Popen(["bash", "-c", f'bash -c "{slow}" & exec sleep 60'], start_new_session=True)
        began = next(start for pid, _, start, _ in game.processes() if pid == first.pid)
        self.one.set(pid=first.pid, start=began)
        time.sleep(0.3)
        members = self.one.members()
        first.kill()
        first.wait()
        self.assertEqual(set(members) - {first.pid}, set(self.one.members()))
        game.end(self.one)
        self.assertEqual([], [pid for pid, *_ in game.processes() if pid in members])

    def begin_daemon(self, mark, name):
        """One process with the name of its main class among its words, as Java has it."""
        call = [sys.executable, "-c", "import time; time.sleep(60)", name.decode()]
        child = subprocess.Popen(call, env={**os.environ, game.MARK: mark}, start_new_session=True)
        self.addCleanup(child.wait)
        self.addCleanup(child.kill)
        return child

    def test_the_daemons_that_all_builds_share_live_on(self):
        mark = game.new_mark(self.one.folder)
        daemons = [self.begin_daemon(mark, it) for it in sorted(game.SHARED)]
        first = self.begin(mark, "exec sleep 60")
        self.one.set(pid=first.pid, start=next(it[2] for it in game.processes() if it[0] == first.pid), mark=mark)
        self.assertEqual([first.pid], self.one.members())
        threading.Thread(target=first.wait).start()
        game.end(self.one)
        lost = self.begin(game.new_mark(game.GAMES / "g2"), "exec sleep 60")
        self.one.set(mark="another")
        with mock.patch("sys.stderr"):
            game.end_replaced()
        self.assertEqual(-signal.SIGKILL, lost.wait(5))
        self.assertEqual([None] * 3, [it.poll() for it in daemons])

    def begin(self, mark, script):
        """Bash with the mark of a game in its environment."""
        env = {**os.environ, game.MARK: mark}
        child = subprocess.Popen(["bash", "-c", script], env=env, start_new_session=True)
        self.addCleanup(child.wait)
        self.addCleanup(child.kill)
        time.sleep(0.3)
        return child

    def test_what_has_a_session_of_its_own_ends_too(self):
        mark = game.new_mark(self.one.folder)
        first = self.begin(mark, "setsid sleep 60 & exec sleep 60")
        self.one.set(pid=first.pid, start=next(it[2] for it in game.processes() if it[0] == first.pid), mark=mark)
        self.assertEqual(2, len(self.one.members()))
        threading.Thread(target=first.wait).start()
        game.end(self.one)
        self.assertEqual([], [pid for pid, its in game.marked() if its == mark])

    def test_a_game_whose_folder_has_another_one_is_ended(self):
        marks = [game.new_mark(game.GAMES / name) for name in ("g1", "g1", "g2")] + ["/somewhere/else/g1 1"]
        children = [self.begin(it, "exec sleep 60") for it in marks]
        self.one.set(mark=marks[1])
        with mock.patch("sys.stderr"):
            game.end_replaced()
        time.sleep(0.1)
        self.assertEqual([False, True, False, True], [it.poll() is None for it in children])

    def test_the_hidden_display_ends_all_of_its_game(self):
        tools = game.GAMES / "tools"
        tools.mkdir()
        for name, does in (("gamescope", "setsid sleep 60 & sleep 60"), ("ps", ":"), ("nvidia-smi", "exit 1")):
            (tools / name).write_text(f"#!/usr/bin/env bash\n{does}\n")
            (tools / name).chmod(0o755)
        env = {**os.environ, "PATH": f"{tools}:{os.environ['PATH']}", "GEODE_HERE": "1"}
        env.pop(game.MARK, None)
        call = [Path(__file__).with_name("headless"), "60", "true"]
        first = subprocess.Popen(call, env=env, start_new_session=True)
        self.addCleanup(first.kill)
        time.sleep(1)
        mine = {pid: mark for pid, mark in game.marked() if mark.startswith(f"headless-{first.pid} ")}
        self.assertGreater(len(mine), 2)
        daemons = [self.begin_daemon(next(iter(mine.values())), it) for it in sorted(game.SHARED)]
        first.terminate()
        self.assertEqual(143, first.wait(15))
        self.assertEqual([], [pid for pid, *_ in game.processes() if pid in mine])
        self.assertEqual([None] * 3, [it.poll() for it in daemons])

    def test_down_leaves_the_games_of_others_open(self):
        rows = [
            ("free", None, 0, None, False),
            ("its own", "anna", 0, None, False),
            ("of another agent", "ben", 0, None, True),
            ("of an agent that is gone", "ben", 601, None, False),
            ("of another agent, all", "ben", 0, "all", False),
        ]
        for name, owner, seconds, which, stays in rows:
            with self.subTest(name), mock.patch.object(game, "end") as end:
                for folder in ("g1", "g2/run/saves", "bases"):
                    (game.GAMES / folder).mkdir(parents=True, exist_ok=True)
                (game.GAMES / "bases/lock").touch()
                state = {"pid": 0, "start": "", "owner": owner, "label": owner}
                (self.one.folder / "state.json").write_text(json.dumps({**state, "used": time.time() - seconds}))
                game.down(which)
                left = sorted(it.name for it in game.GAMES.iterdir() if it.is_dir())
                self.assertEqual(["bases", "g1"] if stays else [], left)
                self.assertEqual(not stays, end.called)

    def test_a_config_file_keeps_its_place_in_the_pack(self):
        rows = [
            ("in the pack", "/s/pack/config/sodium/a.json", "sodium/a.json"),
            ("a folder of that name inside", "/s/pack/config/x/config/a.json", "x/config/a.json"),
            ("from anywhere", "/tmp/a.json", "a.json"),
        ]
        for name, file, place in rows:
            with self.subTest(name):
                self.assertEqual(place, game.place_of(file))


class PlaysTest(unittest.TestCase):
    def test_only_a_game_of_the_launcher_counts(self):
        rows = [
            ("its game", "java -cp x org.prismlauncher.EntryPoint", True),
            ("a shell that only names it", "bash -c grep org.prismlauncher", False),
            ("the launcher alone", "/nix/store/x/bin/prismlauncher", False),
            ("a test game", "java net.fabricmc.loader.impl.launch.knot.KnotClient", False),
        ]
        for name, words, expected in rows:
            with self.subTest(name):
                self.assertEqual(expected, game.plays([(1, 1, "1", words)]))


if __name__ == "__main__":
    unittest.main()
