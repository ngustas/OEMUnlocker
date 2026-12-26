# Cockpit: our own path to the cluster's map window

OEMUnlocker — (c) Realslow.7 — 7.wolslaeR

## 1. Options, ranked

| # | Path | Runs where | Result | Verdict |
|---|---|---|---|---|
| A | DSI image displayable: our BMP → `createImageDisplayable` → context 70 → `switchContext(70, 4, session)` | Java only | Car 2026-12-20: empty grid. The encoder needs client buffers, which an image displayable lacks (FINDINGS 10) | Dropped |
| B | A, with the context steps through stock `dmdt` | Java + stock binary | Same as A | Kept only as the context-switch fallback (`Config.dmdtContexts`) |
| C | Our native helper `oemu-cluster` (`cockpit/native`): an OpenKODE client window captioned with our displayable id, drawn with GLES2 (FINDINGS 11) | Native QNX 6.5 armv7 + Java | Car 2026-12-20: live picture on the cluster at 800x298 (FINDINGS 12) | **Chosen** |
| D | Our native player on the stock `libnvss_video.so` decoder, fed by our H.264 (`H264Writer`) | Native | — | Not planned; H264Writer is kept for PC checks |

What option C needs from the car:
- the cluster map must already be coded (C7/C7.5 cluster with the map);
- the cluster must show the NAV/map tab.

## 2. What runs where
- **Renderer** (`com.realslow7.oemunlocker.cockpit`): CockpitArt, CockpitFont, PlainFont, CockpitData, MapData. Pure Java, drawn to 800x480 0xRRGGBB.
- **Output** (`com.realslow7.oemunlocker.cockpit.output`): `CockpitOutput` (interface), `DisplayableOutput` (option C), `Dmdt` (stock tool, fallback switch).
- **Native helper** (`cockpit/native`): `oemu-cluster.c`, built by `build.sh` in the `qnx65-armv7-toolchain:15` Docker image to `out/oemu-cluster`. It links against `stubs/` (the unit libraries' export names, made by `make_stubs.py` from the unit's IFS copies), so the car loads its own libKD/libEGL/libGLESv2.
- Java compiles to Java 1.2 class files: javac `--release 8` → `tools/sb_patch.py` (StringBuilder → StringBuffer) → `downgrade_class.py`. Compile-only stubs are in `cockpit/stubs`.

## 3. Interface for the unit runtime team
```java
CockpitArt art = CockpitArt.load(layoutText, "/mnt/app/eso/oemunlocker/cockpit_font.bin"); // file missing -> PlainFont
DisplayableOutput.Config c = new DisplayableOutput.Config();   // did 99, context 70, display 4, session 7071, maxFps 5,
                                                               // window 800x298, cropY 97, restoreContext 73, hold true, updateRate 5, street " "
CockpitOutput out = new DisplayableOutput(bundleContext, c, log);   // log = CockpitOutput.Log (unit decides if it writes)
out.start();                       // non-blocking; tracks DSIDisplayManagement; takes the window at the first frame
out.frame(rgb, 800, 480);          // any rate; keeps only the newest, paces itself (maxFps)
out.state();                       // idle | waiting | showing | paused | failed: <why> | stopped
out.stop();                        // display 4 back (last nav context seen, else 73), stock rate back, helper ended
```

**Sequence**
1. The tracker finds the service.
2. First frame: `getUpdateRate(4)`, then start `/mnt/app/eso/oemunlocker/oemu-cluster 99 800 298 <frame w> <frame h>` and wait for its `ready` line (5 s).
3. `declareContexts([70 = {99}])`, `switchContext(70, 4, 7071)`, `setUpdateRate(4, updateRate)`.
4. Each new frame: rows `cropY` (97) to 394 of the 800x480 picture, as RGB565, to the helper's stdin; shown 1:1. The art's arcs are fitted to that band, so they sit just inside the physical rings (FINDINGS 12). `cropY = -1` sends the whole picture, which the helper scales into the window keeping the proportions.
5. The road-name box: with the gauges on at the MMI start the cluster has none (`StreetFilter`, in front of the navigation's `DSIKOMONavInfo` from the start, sends nothing about streets; FINDINGS 13), until the next start. The picture shows the drive mode under the centre gauge. Switched on later, the box is there and gets the text `street(text)` gives (the DS1 cockpit: the drive mode), else `Config.street` (" ", a blank box).
6. `stop()`: context, rate and the navigation's street back, the helper's stdin closed (it ends; killed after 2 s).

**`activeContext(ctx, 4, session)`** with a context that is not ours:
- recorded for the restore;
- with `hold = true` (default): switch back at most every 2 s (the worker retries with each frame) until ours shows again. The navigation takes the window back when its cluster map re-activates, e.g. when the cluster comes back to its navigation page, so the gauges return within about 2 s; the cluster map shows again only when the cockpit is stopped;
- with `hold = false`: pause (no more frames; the helper keeps the last one) until stopped.

## 4. Files and processes on the unit
- No frame files: the pictures go through the helper's stdin pipe (about 0.77 MB per 800x480 frame).
- One helper process while the gauges show; none while they are off.
- Nothing is logged unless the unit runtime's Log writes it (contract 0.5). The helper's own lines go to that log.

## 5. Font: never shipped
- `cockpit_font.bin` (Audi Type glyph bitmaps) is NOT in the jar, the repo release or any public package.
- **Source on the unit** (same on K3341, K3324, K3663):
  - `/mnt/app/eso/hmi/fonts/AudiTypeSemiExt_93_100_v22_high_2.ttf` (277,700 B)
  - `/mnt/app/eso/hmi/fonts/AudiTypeSemiExtBold_93_100_v11_high_3.ttf` (206,020 B)
- **PC builder:**
  - Command: `python -I cockpit/tools/mkfont.py oemunlocker/firmware/<TRAIN>/unit/mnt/app/eso/hmi/fonts <out>/cockpit_font.bin`
  - Sizes 46 (bold, digits), then 34, 23, 16 and 14. Needs Pillow.
  - Exits 2 if the fonts are missing.
- **Per-car package:** the plan `PUT`s it to `/mnt/app/eso/oemunlocker/cockpit_font.bin`. It is made only from that car's own firmware profile.
- **Renderer lookup:** the given file, then a resource, then the built-in **PlainFont** (our own 5x7 dot font, scaled with box-filtered edges; lower case drawn as capitals). `CockpitArt.plainFont` tells which one was used.
- Both ways pass the PC decode check.

## 6. Install and revert (plan ops, contract section 4)
**Install**
- `LSDJAR <unit path of our jar>`: the cockpit classes ride in the unit runtime jar.
- `PUT oemunlocker/cockpit.conf <unit path>`: the Config values. The format is defined in `unit/CONFIG_FORMATS.md`, with the magic first line `7.wolslaeR`.
- `PUT cockpit_font.bin <unit path>`: optional, made per car.
- `PUT oemu-cluster /mnt/app/eso/oemunlocker/oemu-cluster 755`: the native helper (`app/lib/planner.py`, with the cockpit). Left out, with the reason, when `cockpit/native/out/oemu-cluster` is not built.

**Nothing stock is replaced or patched.**
- No stock file changes.
- No `displaymanager.json` edit.
- No coding change.

**Revert**
- The uninstall removes those files, and LSDJAR is undone. At run time, `stop()` restores display 4.
- If the HMI dies while ours is shown: displaymanager state is not persisted, so a restart restores the stock contexts. *Assumed;* the navigation also re-switches 73/74/75 on its next view change.

## 7. Car results and next test
- 2026-12-20 (S6, K3341), by hand over SSH: the image displayable (A) and the stock 800x480 client window both give the cluster's empty grid; our 800x298 client window shows live; `oemu-cluster` with an 800x480 test picture shows the whole picture on the cluster (FINDINGS 12).
- Next, the card with the helper: gauges on with the cluster on the NAV tab. The cockpit log should show `oemu-cluster: ready 800x298`, `context 70 = {99} on display 4` and `display 4 shows our context`; gauges off: `gave display 4 back`, `oemu-cluster: end, <n> pictures`, `ended 0`.
- Still to measure: the fps reached, and whether the navigation's own switches (73/74/75) pause us as expected.

## 8. Toolchain
- Option C is built with luka-dev/qnx65-armv7-toolchain (third-party, not mib-cluster-map), image `qnx65-armv7-toolchain:15` built in WSL Docker at the user's request (2026-12-20). Only its compiler, headers and libc are used; the KD/EGL/GLES libraries come from the unit (via `stubs/`).
