# Cockpit team status

OEMUnlocker — (c) Realslow.7 — 7.wolslaeR

**Car-tested 2026-12-20 (S6, K3341), by hand over SSH:** our native helper's window shows live on the cluster (FINDINGS 12). The full gauges path (card install, Java output driving the helper) is not car-tested yet.

## Done
- **FINDINGS:**
  - The stream-player is upstream, not stock (proven: absent from all 3 trains' file lists).
  - The stock chain is displaymanager → display 4 → hardware H.264 → MOST (proven from strings and json).
  - The image-displayable DSI API exists in native code and Java on K3341, K3324 and K3663 (proven).
  - The resource is a plain path (proven).
  - Contexts 73/74/75 on display 4, session 9876; context 70 is free (proven).
- **Renderer ported** to `com.realslow7.oemunlocker.cockpit`. Pixels identical to the old Ds1CockpitArt on 320 pictures. H.264 bytes identical apart from the added SEI (it carries MARK).
- **Font:** `cockpit_font.bin` removed from the source tree. `tools/mkfont.py` builds it from the car's own firmware fonts (output byte-identical to the old file on K3341). The built-in `PlainFont` is the fallback.
- **Output code:** `CockpitOutput`, `DisplayableOutput` (option C: drives the native helper), `Dmdt` (fallback switch). All Java 1.2 class files.
- **Cluster fit (car 2026-12-21):** the picture is cropped 1:1 to the window, the arcs are concentric with the physical rings, an even 6 px in (fitted on photos of a black-on-white picture, FINDINGS 12), the G meter and the two lines under it (oil / coolant temperature; session peak g / boost, or a DS1 alert in red) clear each other. With the gauges on at the MMI start the cluster draws no road-name box (`StreetFilter`, FINDINGS 13; seen with the stock map and with the gauges, parked, 2026-12-26) and the drive mode is drawn between the G meter and those lines; switched on later, the box shows the drive mode.
- **Native helper:** `native/oemu-cluster` (QNX 6.5 armv7, 13.6 KB), built in Docker against stubs of the unit's own libraries; installed by the plan as `/mnt/app/eso/oemunlocker/oemu-cluster` (755).
- **PC tools:** `build.sh` (FONT_DIR / none), `Preview`, `check_stream.py`, `sb_patch.py`, `mkfont.py`. Decode check 11/11 PASS with each font, worst PSNR at least 38.7 dB, exact YUV parser 0 bytes different.

## Assumed (needs a car)
- ~~A DT_BACKGROUND image displayable is drawn when it is in a display-4 context.~~ **Disproved** (car 2026-12-20 + decompile, FINDINGS section 10): the cluster encoder reads client buffers, and an image displayable has none.
- `activeContext` arguments are (context, display, session).
- The fps reachable through the helper (target 5; the helper alone took 1 picture/s in the test).
- The navigation's update rate stays above 0 while the NAV tab shows.
- `declareContexts` with one context adds or replaces only that context, not the whole table. If not, set `dmdtContexts = true`.
- Displayable id 99 is accepted (98 was, by hand).
- ~~The window size~~ **Proven:** 800x298 works, 800x480 gives the grid. The output sends rows 97..394 of the 800x480 picture 1:1 (the band the art is fitted to); the visible shape and the physical rings were measured with a ruler picture (FINDINGS 12).

- **In the export (2026-12-06):** the app offers "Cockpit gauges" (with the DS1 app) as `BUILT_UNTESTED`
  (`mod.cockpit_own_path`); no READY file gate any more. A card with it carries `oemu_runtime.jar` (Ds1Cockpit +
  this package), `conf/features.conf` `DS1_COCKPIT=1`, `conf/cockpit.conf` (`COCKPIT_GAUGES=1`, `FPS=5`) and
  `cockpit_font.bin` made from the car's own firmware fonts (installer `font` kind). Checked: K3341 export, check_card OK,
  virtual install + uninstall back to stock; an export without it has none of these files.
- Old-system cards (third-party player, not ours): cockpit gauges work on the RS7, S6 and S7 (user 2026-12-06).

## In progress / next
- A car test of the card with the helper (section 7 of DESIGN).
- Later (user 2026-12-22): our own text in the cluster's navigation tab instead of the compass, e.g. the DS1 map ("MAP 1"). The call is known and works parked (FINDINGS 13); still needed: keep the MMI from writing the compass back while the gauges are on, and give it back when they go off.

## Contract questions
- **Resolved:** no frame files any more; the pictures go through the helper's stdin.
- **Resolved:** `cockpit_font.bin` is never shipped; it is built per car.
