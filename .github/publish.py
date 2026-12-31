"""Uploads the tested add-on to CurseForge project 1921945 as a beta. "check" only looks, "upload" uploads."""
import json, os, subprocess, sys
PROJECT, FILE, NAME = "1921945", "dist/stashradar-bedrock-1.0.0.mcaddon", "Stash Radar 1.0.0 (Beta)"
TESTED = ["26.30", "26.40", "26.50", "26.60", "26.62", "26.63", "26.70"]
HOSTS = ["https://minecraft-bedrock.curseforge.com", "https://authors.curseforge.com"]
mode = open(".github/publish-mode.txt").read().strip()
def curl(*args):
    cfg = f'header = "X-Api-Token: {os.environ["CF"]}"\n'  # through stdin, so it never shows in a process list or log
    r = subprocess.run(["curl", "-sS", "-K", "-", "-w", "\n%{http_code}", *args], input=cfg, capture_output=True, text=True)
    body, _, code = r.stdout.rpartition("\n")
    return code, body or r.stderr
versions = host = None
for h in HOSTS:
    code, body = curl(h + "/api/game/versions")
    print(h, code, len(body))
    try:
        v = json.loads(body)
        if code == "200" and any(str(x["name"]).startswith(("26.", "1.26.")) for x in v):
            versions, host = v, h
            break
    except ValueError:
        pass
if not versions: sys.exit("no usable version list")
print([(x["name"], x["id"], x.get("gameVersionTypeID")) for x in versions if str(x["name"]).startswith(("26.", "1.26."))])
ids = [x["id"] for x in versions if x["name"] in TESTED]
print("tagging", [x["name"] for x in versions if x["name"] in TESTED])
if mode != "upload": sys.exit(0)
if not ids: sys.exit("none of the tested versions is known")
meta = {"changelog": open("CHANGELOG.md").read(), "changelogType": "markdown", "displayName": NAME, "gameVersions": ids, "releaseType": "beta"}
json.dump(meta, open("/tmp/meta.json", "w"))
code, body = curl("-F", "metadata=</tmp/meta.json", "-F", f"file=@{FILE}", f"{host}/api/projects/{PROJECT}/upload-file")
print("upload", code, body[:500])
sys.exit(0 if code == "200" else 1)
