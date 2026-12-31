"""The two files that make a folder a Prism instance, for scripts/instance and release.py.

usage: prism.py parts PACK_TOML | prism.py settings PRE_LAUNCH_COMMAND
"""

import json
import sys
import tomllib
from pathlib import Path

# Prism finds it by the name behind iconKey: beside instance.cfg in a zip, or in its own folder of icons.
ICON = Path(__file__).resolve().parent.parent / "branding/logo/icon-512.png"


def parts(pack):
    """mmc-pack.json: Minecraft and Fabric in the versions of the text of pack.toml."""
    versions = tomllib.loads(pack)["versions"]
    minecraft = versions["minecraft"]
    components = [
        {"uid": "net.minecraft", "version": minecraft, "important": True},
        {"uid": "net.fabricmc.intermediary", "version": minecraft, "dependencyOnly": True},
        {"uid": "net.fabricmc.fabric-loader", "version": versions["fabric"]},
    ]
    return json.dumps({"formatVersion": 1, "components": components}, indent=2) + "\n"


def settings(command):
    """instance.cfg: what runs before each start, memory and Java options."""
    command = command.replace('"', '\\"')
    return f"""[General]
ConfigVersion=1.3
InstanceType=OneSix
name=Geode
iconKey=geode
OverrideCommands=true
PreLaunchCommand="{command}"
OverrideMemory=true
MinMemAlloc=512
MaxMemAlloc=4096
OverrideJavaArgs=true
JvmArgs=-XX:+UseZGC
"""


if __name__ == "__main__":
    match sys.argv[1:]:
        case ["parts", path]:
            with open(path) as file:
                print(parts(file.read()), end="")
        case ["settings", command]:
            print(settings(command), end="")
        case _:
            sys.exit(__doc__)
