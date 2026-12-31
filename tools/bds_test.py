"""Runs test/selftest.js on a real Bedrock server.
python3 tools/bds_test.py <server zip> <gametest beta version, e.g. 1.0.0-beta>"""
import json, os, re, shutil, struct, subprocess, sys, time, zipfile
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build
ROOT = build.ROOT
PORT = 19300 + sum(map(ord, sys.argv[1])) % 300 * 2
SPAWN = """import * as gt from "@minecraft/server-gametest";
import { system, world, GameMode, ItemStack } from "@minecraft/server";
system.runTimeout(() => {
  try {
    const dim = world.getDimension("overworld");
    const p = gt.spawnSimulatedPlayer({ x: 0.5, y: -60, z: 0.5, dimension: dim }, "Tester", GameMode.Survival);
    console.warn("[SRTEST] player spawned " + p.name);
    system.afterEvents.scriptEventReceive.subscribe((ev) => {
      if (ev.id !== "sr:use") return;
      p.isSneaking = true;
      console.warn("[SRTEST] used radar: " + p.useItem(new ItemStack("stashradar:radar")));
    });
  } catch (e) { console.warn("[SRTEST] FAIL spawn " + e + e.stack); }
}, 60);
"""

def run(cwd, until, limit):
    p = subprocess.Popen(["./bedrock_server"], cwd=cwd, env={**os.environ, "LD_LIBRARY_PATH": ".", "LD_PRELOAD": os.environ.get("LD_SHIM", "")}, stdin=subprocess.PIPE,
                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, bufsize=1)
    os.set_blocking(p.stdout.fileno(), False)
    out, end, stopped = "", time.time() + limit, False
    while p.poll() is None:
        try:
            out += p.stdout.read() or ""
        except TypeError:
            pass
        if not stopped and (re.search(until, out) or time.time() > end):
            stopped, end = True, time.time() + 10
            p.stdin.write("stop\n"); p.stdin.flush()
        elif stopped and time.time() > end:
            p.kill()
        time.sleep(0.3)
    return out + (p.stdout.read() or "")

def main(zip_path):
    work = "/tmp/bds-" + os.path.basename(zip_path).replace(".zip", "")
    shutil.rmtree(work, ignore_errors=True)
    with zipfile.ZipFile(zip_path) as z:
        z.extractall(work)
    os.chmod(work + "/bedrock_server", 0o755)
    props = open(work + "/server.properties").read()
    for k, v in {"online-mode": "false", "allow-list": "false", "enable-lan-visibility": "false", "level-name": "t", "level-seed": "1", "allow-cheats": "true", "server-port": str(PORT),
                 "server-portv6": str(PORT + 1), "content-log-file-enabled": "true", "content-log-console-output-enabled": "true", "content-log-level": "verbose"}.items():
        props = re.sub(rf"(?m)^#?\s*{k}=.*$", "", props) + f"\n{k}={v}"
    open(work + "/server.properties", "w").write(props + "\nlevel-type=FLAT\n")
    run(work, r"Server started", 90)
    world = work + "/worlds/t"
    raw = open(world + "/level.dat", "rb").read()
    ver, body = raw[:4], raw[8:]
    kids = b"".join(b"\x01" + struct.pack("<H", len(n)) + n + b"\x01" for n in (b"gametest", b"experiments_ever_used", b"saved_with_toggled_experiments"))
    tag = b"\x0a\x0b\x00experiments"
    body = re.sub(re.escape(b"\x01" + struct.pack("<H", 8) + b"gametest") + b".", b"", body, flags=re.S)
    if tag in body:
        i = body.index(tag) + len(tag)
        body = body[:i] + b"".join([kids]) + body[body.index(b"\x00", i) if body[i] == 0 else i:]
    else:
        body = body[:3] + tag + kids + b"\x00" + body[3:]
    open(world + "/level.dat", "wb").write(ver + struct.pack("<I", len(body)) + body)
    stage = build.stage(work + "/stage")
    shutil.copy(ROOT + "/test/selftest.js", stage + "/StashRadar_BP/scripts/")
    with open(stage + "/StashRadar_BP/scripts/main.js", "a") as f:
        f.write('import "./selftest.js";\n')
    if os.environ.get("BETA"):
        # Before 26.70 only a script that uses the gametest module can see simulated players,
        # so the test build asks for it and spawns the player itself.
        m = json.load(open(stage + "/StashRadar_BP/manifest.json"))
        m["dependencies"][0]["version"] = "beta"
        m["dependencies"].append({"module_name": "@minecraft/server-gametest", "version": "beta"})
        open(stage + "/StashRadar_BP/scripts/spawn.js", "w").write(SPAWN)
        open(stage + "/StashRadar_BP/scripts/main.js", "a").write('import "./spawn.js";\n')
        json.dump(m, open(stage + "/StashRadar_BP/manifest.json", "w"))
    shutil.copytree(stage + "/StashRadar_BP", world + "/behavior_packs/sr")
    shutil.copytree(stage + "/StashRadar_RP", world + "/resource_packs/sr")
    tp = world + "/behavior_packs/spawn"
    os.makedirs(tp + "/scripts")
    ids = ["c3b0f0a4-6b0e-4a57-9d53-2f6c1c5f7af1", "c3b0f0a4-6b0e-4a57-9d53-2f6c1c5f7af2"]
    json.dump({"format_version": 2, "header": {"name": "spawn", "description": "", "uuid": ids[0], "version": [1, 0, 0], "min_engine_version": [1, 26, 0]},
               "modules": [{"type": "script", "language": "javascript", "uuid": ids[1], "version": [1, 0, 0], "entry": "scripts/main.js"}],
               "dependencies": [{"module_name": "@minecraft/server", "version": "beta"}, {"module_name": "@minecraft/server-gametest", "version": "beta"}]},
              open(tp + "/manifest.json", "w"))
    open(tp + "/scripts/main.js", "w").write(SPAWN)
    pack = lambda u: {"pack_id": u, "version": [1, 0, 0]}
    json.dump([pack(build.BP)] + ([] if os.environ.get("BETA") else [pack(ids[0])]), open(world + "/world_behavior_packs.json", "w"))
    json.dump([pack(build.RP)], open(world + "/world_resource_packs.json", "w"))
    out = run(work, r"\[SRTEST\] DONE", 240)
    open(work + "/test.log", "w").write(out)
    print("\n".join(l for l in out.splitlines() if re.search(r"SRTEST|ERROR|Scripting|WARN", l)))
    done = re.search(r"DONE good=(\d+) bad=0\b", out)
    sys.exit(0 if done else 1)

main(sys.argv[1])
