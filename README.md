# Stash Radar for Minecraft Bedrock
The Bedrock add-on version of Stash Radar. This branch is separate from the Java mod on `main`.

- `bp`, `rp`: behavior and resource pack. `python3 tools/build.py` makes `dist/*.mcaddon`.
- `tools/bds_test.py <server zip>`: runs `test/selftest.js` on a real Bedrock server.
- `.github/publish-mode.txt`: `check` or `upload`, read by the publish workflow on each push that changes it.
