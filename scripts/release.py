#!/usr/bin/env python3
"""One version of Geode: its jar, the pack that installs it, and the instance that players import.

usage: release.py check     the version is one step after the last tag, and says what changed; with TAG set: it is this
                            version, on main or a patch on hotfix
       release.py files     put all of it in build/release, from the last commit and the built jar
       release.py publish   put build/release online: the GitHub release first, then the branch that players read
"""

import hashlib
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tarfile
import time
import tomllib
import urllib.request
import zipfile
from pathlib import Path

import prism

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "build/release"
REPO = "0mega24/geode"
PLAYERS = "release"  # the branch that the launchers read
HOTFIX = "hotfix"  # the branch of a repair that does not wait for main
MADE = ("pack/mods/geode.pw.toml", "pack/index.toml", "pack/pack.toml")
BOOT = "https://github.com/packwiz/packwiz-installer-bootstrap/releases/download/v0.0.3/packwiz-installer-bootstrap.jar"
BOOT_SHA256 = "a8fbb24dc604278e97f4688e82d3d91a318b98efc08d5dbfcbcbcab6443d116c"
BOT = ("-c", "user.name=github-actions[bot]", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com")


def git(*args, **more):
    done = subprocess.run(["git", *args], cwd=ROOT, check=True, stdout=subprocess.PIPE, text=True, **more)
    return done.stdout.strip()


def commit(name):
    """The hash of a commit, or nothing when there is no such name."""
    find = ["git", "rev-parse", "-q", "--verify", f"{name}^{{commit}}"]
    return subprocess.run(find, check=False, cwd=ROOT, capture_output=True, text=True).stdout.strip()


def is_in(old, new):
    return subprocess.run(["git", "merge-base", "--is-ancestor", old, new], cwd=ROOT, check=False).returncode == 0


def download(url):
    with urllib.request.urlopen(url, timeout=60) as answer:
        return answer.read()


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def gradle(name):
    return re.search(rf"^{name}=(.+)$", git("show", "HEAD:mod/gradle.properties"), re.M)[1]


def jar_name(version):
    return f"geode-{gradle('minecraft_version')}-{version}.jar"


def address(version):
    return f"https://github.com/{REPO}/releases/download/v{version}/{jar_name(version)}"


def last_tag():
    """The newest version without the commit at hand in it, or nothing."""
    names = git("tag", "--no-contains", "HEAD", "--sort=-version:refname").split()
    return next((name for name in names if re.fullmatch(r"v\d+\.\d+\.\d+", name)), "")


def titles(before, which):
    """What was done since a tag. GitHub's own title of a merge names an account, so there the body counts."""
    log = git("log", which, "--format=%s%n%b%x00", f"{before}..HEAD" if before else "HEAD")
    texts = [[line for line in text.splitlines() if line.strip()] for text in log.split("\0") if text.strip()]
    found = [next((line for line in lines if not line.startswith("Merge ")), None) for lines in texts]
    return [title for title in found if title]


def check_step(version, last):
    """Stops when the number does not say what changed since the last tag. True for a patch."""
    major, minor, patch = map(int, last[1:].split("."))
    steps = [f"{major}.{minor}.{patch + 1}", f"{major}.{minor + 1}.0", f"{major + 1}.0.0"]
    if version not in steps:
        sys.exit(f"{version} is not one step after {last}; that is {', '.join(steps)}")
    is_patch = version == steps[0]
    if version == steps[2] or (major == 0 and not is_patch):
        return False
    broken = r"\w+(\(.*?\))?!:"
    kind, stops = (
        ("patch, which has only repairs", rf"feat\b|{broken}") if is_patch else ("minor, which breaks nothing", broken)
    )
    # The branch itself, and what a merge of main would bring into hotfix.
    done = dict.fromkeys(titles(last, "--first-parent") + titles(last, "--merges"))
    if new := [title for title in done if re.match(stops, title)]:
        sys.exit(f"{version} is a {kind}, but since {last} there is:\n" + "\n".join(new))
    return is_patch


def check():
    version = gradle("version")
    pack = tomllib.loads(git("show", "HEAD:pack/pack.toml"))["version"]
    if version != pack:
        sys.exit(f"mod/gradle.properties says {version}, pack/pack.toml says {pack}")
    if tag := os.environ.get("TAG"):
        if tag != f"v{version}":
            sys.exit(f"the tag is {tag}, not v{version} as in the files")
        if commit(f"refs/tags/{tag}") != commit("HEAD"):
            sys.exit(f"{tag} is another commit than the one here")
    elif commit(f"refs/tags/v{version}"):
        return version  # Between two versions the files still have the last one.
    last = last_tag()
    # The branch is the commit of a tag and one more.
    for name in (last, f"origin/{PLAYERS}^"):
        if name and commit(name) and not is_in(name, "HEAD"):
            sys.exit(
                f"players have a newer version already, and v{version} is without it: "
                f"merge the branch {HOTFIX} into main first (a {HOTFIX} itself starts at the last tag)"
            )
    patch = bool(last) and check_step(version, last)
    if (
        tag
        and not is_in("HEAD", "origin/main")
        and not (patch and commit(f"origin/{HOTFIX}") and is_in("HEAD", f"origin/{HOTFIX}"))
    ):
        sys.exit(f"{tag} is not on main, and not a patch on the branch {HOTFIX}")
    return version


def kept(index):
    """The files that an update leaves alone once a player has them."""
    return {entry["file"] for entry in tomllib.loads(index.read_text())["files"] if entry.get("preserve")}


def notes():
    return "".join(f"- {title}\n" for title in titles(last_tag(), "--first-parent"))


def files():
    version = check()
    jar = ROOT / "mod/build/libs" / jar_name(version)
    if not jar.is_file():
        sys.exit(f"there is no {jar}: build it first")
    shutil.rmtree(OUT, ignore_errors=True)
    OUT.mkdir(parents=True)
    shutil.copy(jar, OUT)

    # From git: in the main clone the open game writes its own settings into pack/config.
    pack = subprocess.run(["git", "archive", "HEAD", "pack"], cwd=ROOT, check=True, stdout=subprocess.PIPE).stdout
    with tarfile.open(fileobj=io.BytesIO(pack)) as tar:
        tar.extractall(OUT, filter="data")
    (OUT / "pack/mods").mkdir(exist_ok=True)
    (OUT / "pack/mods/geode.pw.toml").write_text(f'''name = "Geode"
filename = "{jar.name}"
side = "client"

[download]
url = "{address(version)}"
hash-format = "sha256"
hash = "{sha256(jar.read_bytes())}"
''')
    index = OUT / "pack/index.toml"
    before = kept(index)
    subprocess.run(["packwiz", "refresh"], cwd=OUT / "pack", check=True)
    if lost := before - kept(index):
        sys.exit(f"packwiz refresh lost the mark 'preserve' of {', '.join(sorted(lost))}")

    boot = download(BOOT)
    if sha256(boot) != BOOT_SHA256:
        sys.exit(f"{BOOT} has another hash")
    follow = f"https://raw.githubusercontent.com/{REPO}/{PLAYERS}/pack/pack.toml"
    with zipfile.ZipFile(OUT / "Geode.zip", "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("instance.cfg", prism.settings(f'"$INST_JAVA" -jar packwiz-installer-bootstrap.jar {follow}'))
        z.writestr("mmc-pack.json", prism.parts((OUT / "pack/pack.toml").read_text()))
        z.write(prism.ICON, "geode.png")
        z.writestr("minecraft/packwiz-installer-bootstrap.jar", boot)
    (OUT / "notes.md").write_text(notes())
    print(f"{version} is in {OUT}")


def gh(*args, **more):
    return subprocess.run(["gh", "release", *map(str, args)], cwd=ROOT, text=True, **more)  # noqa: PLW1510 # in `more`


def is_online(url, want):
    for wait in (0, 5, 10, 20, 40):
        time.sleep(wait)
        try:
            if sha256(download(url)) == want:
                return True
        except OSError as error:
            print(f"{url}: {error}")
    return False


def publish():
    version = check()
    tag = os.environ.get("TAG") or sys.exit("TAG is not set: only a tag is published")
    jar = OUT / jar_name(version)
    send = {path.name: path for path in (jar, OUT / "Geode.zip")}
    want = tomllib.loads((OUT / MADE[0]).read_text())["download"]["hash"]

    seen = gh("view", tag, "--json", "assets", stdout=subprocess.PIPE)
    if seen.returncode:
        words = ("--title", f"Geode {version}", "--notes-file", OUT / "notes.md")
        gh("create", tag, *send.values(), "--verify-tag", *words, check=True)
    else:
        # An earlier run stopped on its way. What is right stays, so nobody finds the jar missing for a moment.
        there = {asset["name"]: asset.get("digest") for asset in json.loads(seen.stdout)["assets"]}
        missing = [path for name, path in send.items() if there.get(name) != f"sha256:{sha256(path.read_bytes())}"]
        if missing:
            gh("upload", tag, *missing, "--clobber", check=True)
        gh("edit", tag, "--draft=false", check=True)
    if not is_online(address(version), want):
        sys.exit("the jar of this pack is not online, so players keep the version they have")

    # The commit is made beside the checkout, which stays as it is.
    env = {**os.environ, "GIT_INDEX_FILE": str(OUT / "git-index")}
    git("read-tree", "HEAD", env=env)
    for name in MADE:
        blob = git("hash-object", "-w", str(OUT / name))
        git("update-index", "--add", "--cacheinfo", f"100644,{blob},{name}", env=env)
    tree = git("write-tree", env=env)
    new = git(*BOT, "commit-tree", tree, "-p", "HEAD", "-m", f"chore(release): the pack of {version}")
    # The commit of the last version is no parent of this one, so the branch jumps; the lease holds off a second writer.
    branch = f"refs/heads/{PLAYERS}"
    git("push", "-q", f"--force-with-lease={branch}:{commit(f'origin/{PLAYERS}')}", "origin", f"{new}:{branch}")
    print(f"players get {version} at their next start")


if __name__ == "__main__":
    steps = {"check": check, "files": files, "publish": publish}
    if len(sys.argv) != 2 or sys.argv[1] not in steps:
        sys.exit(__doc__)
    steps[sys.argv[1]]()
