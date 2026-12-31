"""Builds the add-on: python3 tools/build.py  ->  dist/stashradar-bedrock-<version>.mcaddon"""
import json, os, shutil, sys, zipfile
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
VERSION = [1, 0, 0]
ENGINE = [1, 26, 30]
SERVER, UI = "2.8.0", "2.0.0"
BP, RP = "c3b0f0a4-6b0e-4a57-9d53-2f6c1c5f7a01", "c3b0f0a4-6b0e-4a57-9d53-2f6c1c5f7a02"
MODS = {k: f"c3b0f0a4-6b0e-4a57-9d53-2f6c1c5f7a0{n}" for k, n in (("data", 3), ("script", 4), ("res", 5))}
META = {"authors": ["CosmicLogic"], "license": "All Rights Reserved", "url": "https://www.curseforge.com/minecraft/mc-mods/stash-radar"}

def header(uuid):
    return {"name": "pack.name", "description": "pack.description", "uuid": uuid, "version": VERSION, "min_engine_version": ENGINE}

def manifests():
    bp = {"format_version": 2, "header": header(BP), "modules": [
            {"type": "data", "uuid": MODS["data"], "version": VERSION},
            {"type": "script", "language": "javascript", "uuid": MODS["script"], "version": VERSION, "entry": "scripts/main.js"}],
          "dependencies": [{"module_name": "@minecraft/server", "version": SERVER},
                           {"module_name": "@minecraft/server-ui", "version": UI},
                           {"uuid": RP, "version": VERSION}], "metadata": META}
    rp = {"format_version": 2, "header": header(RP), "modules": [{"type": "resources", "uuid": MODS["res"], "version": VERSION}],
          "dependencies": [{"uuid": BP, "version": VERSION}], "metadata": META}
    return bp, rp

def stage(out):
    shutil.rmtree(out, ignore_errors=True)
    bp, rp = manifests()
    for name, m in (("bp", bp), ("rp", rp)):
        dst = os.path.join(out, "StashRadar_" + name.upper())
        shutil.copytree(os.path.join(ROOT, name), dst)
        with open(os.path.join(dst, "manifest.json"), "w") as f:
            json.dump(m, f, indent=2)
        shutil.copy(os.path.join(ROOT, "art/pack_icon.png"), dst)
    return out

if __name__ == "__main__":
    out = stage(os.path.join(ROOT, "dist/stage"))
    target = os.path.join(ROOT, f"dist/stashradar-bedrock-{'.'.join(map(str, VERSION))}.mcaddon")
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as z:
        for d, _, files in os.walk(out):
            for f in sorted(files):
                p = os.path.join(d, f)
                z.write(p, os.path.relpath(p, out))
    print(target, os.path.getsize(target))
