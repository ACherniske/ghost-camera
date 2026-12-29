"""Opens an issue for each release of Minecraft newer than those in versions/, and comments when Fabric API is there.

Run it with --dry-run to only see what it would do.
"""
import json
import os
import re
import subprocess
import sys
import urllib.request

MINECRAFT = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
FABRIC_API = "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml"


def read(url):
    with urllib.request.urlopen(url, timeout=30) as answer:
        return answer.read().decode()


def newer(releases, have):
    """The releases after the newest one the mod has, oldest first. Each is (name, time)."""
    times = dict(releases)
    known = [times[v] for v in have if v in times]
    if not known:
        sys.exit("none of the versions of the mod is a release of Minecraft: " + ", ".join(have))
    return sorted(((v, t) for v, t in releases if t > max(known)), key=lambda r: r[1])


def fabric_api(metadata, version):
    """The newest Fabric API for a version of Minecraft, or None."""
    found = re.findall(r"<version>([^<]*\+" + re.escape(version) + ")</version>", metadata)
    return found[-1] if found else None


def plan(version, released, api, issue):
    """What to do about one version: ("create", text), ("comment", text) or None."""
    ready = f"Fabric API {api} is out for it, so the mod can be updated." if api else None
    if issue is None:
        return "create", "\n".join([
            f"Minecraft {version} came out on {released[:10]}.",
            "",
            ready or "There is no Fabric API for it yet. A comment will tell when there is.",
            "",
            "To add it, see [Versions of Minecraft](../blob/dev/docs/dev-setup.md#versions-of-minecraft).",
        ])
    told = issue["body"] + "".join(c["body"] for c in issue["comments"])
    if ready and issue["state"] == "OPEN" and "Fabric API " not in told.replace("no Fabric API", ""):
        return "comment", ready
    return None


def gh(*args):
    return subprocess.run(["gh", *args], check=True, capture_output=True, text=True).stdout


def main():
    dry = "--dry-run" in sys.argv
    releases = [(v["id"], v["releaseTime"]) for v in json.loads(read(MINECRAFT))["versions"] if v["type"] == "release"]
    new = newer(releases, [v for v in os.listdir("versions") if v != os.environ.get("LEAVE_OUT")])
    print("new:", ", ".join(v for v, _ in new) or "nothing")
    if not new:
        return
    metadata = read(FABRIC_API)
    issues = [] if dry else json.loads(gh("issue", "list", "--state", "all", "--limit", "500", "--json", "number,title,body,state,comments"))
    for version, released in new:
        title = f"Minecraft {version} is out"
        issue = next((i for i in issues if i["title"] == title), None)
        todo = plan(version, released, fabric_api(metadata, version), issue)
        if todo is None:
            continue
        what, text = todo
        print(f"{what}: {title}\n{text}\n")
        if dry:
            continue
        if what == "create":
            gh("issue", "create", "--title", title, "--body", text, "--assignee", os.environ["GITHUB_REPOSITORY_OWNER"])
        else:
            gh("issue", "comment", str(issue["number"]), "--body", text)


if __name__ == "__main__":
    main()
