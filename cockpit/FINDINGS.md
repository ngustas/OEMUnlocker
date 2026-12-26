# Cockpit: how the stock unit gets pictures onto the cluster's NAV window

OEMUnlocker — (c) Realslow.7 — 7.wolslaeR

Every fact below comes from STOCK firmware unless it is marked *assumed* or *upstream doc*. None of it was tried on a car.

**Sources**
- Base firmware: K3341 (MHI2_US_AU57x_K3341_MU1426).
  - `work/firmware_extract`: app70 = /mnt/app, mifs2_70 = the ifs root.
  - The raw `MMX2/efs-sys/70/default/efs-system.img`.
  - The J9 ROM (`ifs/rom.classes`), read with `sandbox/tools/j9rom.py`.
- Cross-check: K3324 and K3663, extracted to scratch `cockpit\fw\` with a copy of `firmware/tools/fwimg.py`.
  - Re-extracting K3341 the same way gives byte-identical results.

## 1. The stream-player is NOT stock
- `stream-player` is in none of the stock file lists of K3341, K3324 or K3663. No firmware has any H.264 player program.
- `/mnt/app/navigation/stream-player` is mib-cluster-map's `player/opengl_gpu.cc`. Their `docs/Development.md` says: "stream-player: decodes, draws into displayable 3".
- `work/own_player` is the same upstream source, rebuilt without changes.
- So the v42–v101 cockpit fed an upstream program, and contract 0.3 rules it out.
- Our Java H.264 encoder only existed to feed that player.

## 2. The stock chain from a picture to the cluster
```
client draws a displayable (NV client stream, or an image file)    e.g. navigation map = displayable 33
  -> displaymanager (ifs root /eso/bin/apps/displaymanager) composes the displayables of the context active on a display
  -> display 4 = DISPLAYTYPE_H264_MOST -> NvVideoStreamEncoder (hardware H.264) -> libnvtsmux (MPEG-TS) -> /dev/mlb/isoTX2 (MOST)
  -> the cluster shows it in its map ("NAV") window
```

**Evidence: displaymanager strings (K3341 offsets)**
- `0x4e18 NvVideoStreamEncoderEncodeFrame`, `0x4e74 NvVideoStreamEncoderOpen`.
- Imports `libnvvsenc.so` and `libnvtsmux.so`.
- `0x7a2d4 evtSetDisplayType: DISPLAYTYPE_H264_MOST`
- `0x79fc8 switchContext() MOST Video Encoder display:%d`
- `0x7d360 CMOSTEncoderInterface::reconfigureEncoder ... width:%d height:%d`
- `0x29b8 kdAcceptClientStreamNV`: this is how other processes hand it displayables.

**Evidence: stock `/etc/displaymanager.json`** (inside efs-system.img; byte-identical on all 3 trains)
- `most_encoder` = {
  - device `/dev/mlb/isoTX2`
  - queue_size 8
  - nv_frames_per_gop 5
  - nv_bytes_per_frame 20000
  - channel 12288000
  - encoder 9600000
  - maintain_mux 0 }
- `video_over_most.force_routing` = `component_control`
- `client_filtering` = `nearest`
- Display 0 is the main screen. The `2_lvds` block lists display id 4.

**Consequence: the H.264 to the cluster is made by the stock displaymanager in hardware.** We only need our pixels in a displayable, and that displayable in the context active on display 4.

## 3. Who drives display 4 today: the stock navigation (Java)
`de/audi/tghu/navi/app/cluster/GfxStreamController`:
- It builds `new DisplaySwitchContextCommand(ctx, 4, 9876)` (bytecode `iload_3; iconst_4; sipush 9876`).
- `mapDsiToDisplayContext` returns 73 or 74. `viewModeToDisplayContext` returns 73 or 75.
- `switchUpdateRate` calls `DisplaySetUpdateRateCommand(4, rate)`. *Assumed:* this lowers or stops the encoder when the map is not shown.
- `DisplaySwitchContextCommand.execute` calls `DSIDisplayManagement.switchContext(contextID, displayID, sessionID)`.

The stock context table, from `de/audi/tghu/fwhmi/DisplayManagerMIBHigh.defineContexts`:
- 0..69, then 71 = [27], 72 = [], 73 = [33], 74 = [58], 75 = [20], 76 = [16, 59].
- **Context 70 is not declared on any of the 3 trains.**
- Meaning of the ids: 16 = HMI, 33 = the cluster map. 58 is probably the Google Earth cluster view (*assumed*). 20 = the route map (KDK).
- The table and GfxStreamController are the same on K3341, K3324 and K3663.
- *Upstream doc:* on the A7 C7.5, window 33 is 800x298. `dmdt gd` on a car gives the real size.

## 4. The stock way to show an IMAGE FILE as a displayable (the key find)
**displaymanager strings (identical on K3324; about +0x100 on K3663)**
- `0x7a844 createImageDisplayable(displayable_ID:%d, Resource:%s)`
- `0x7a72c requestUpdateImageDisplayable(...)`
- `0x7b02c Bitmap with the same did exists already!`
- `0x7af6c error by reading the file: <%s>!`
- `0x7ad5c did is not from DT_BACKGROUND type!`
- `0x7a8f0 URL is invalid!`

**Image loading**
- Uses libimg `img_load_file` (called at va 0x140cc8).
- Its codec table at `0x824b0` lists png, bmp, gif, jpg and tga.

**The resource is a plain absolute path.**
- There is no `file://` and no `://` string anywhere in the binary.
- The "invalid" check only tests for a non-empty string.
- The debug handler builds `/fs/sda0/audi.png` (also `/fs/sda0/audi_black.png`) and posts the same event as `createImageDisplayable`.

**Java side (stock lsd, identical on all 3 trains)**
- `org/dsi/ifc/displaymanagement/DSIDisplayManagement`:
  - `createImageDisplayable(ResourceLocator, I)`
  - `requestUpdateImageDisplayable(ResourceLocator, I)`
  - `destroyImageDisplayable(I)`
  - `declareContexts(DisplayContext[])`
  - `switchContext(III)`
  - `getDisplayableInfo(II)`
  - `takeScreenshot(I, String)`
  - `setUpdateRate(II)`
- `DSIDisplayManagementListener`:
  - `createImageDisplayableResponse(II)`
  - `requestUpdateImageDisplayableResponse(II)`
  - `destroyImageDisplayableResponse(II)`
  - `activeContext(III)`
- `DisplayContext(int, int[])`
- `ResourceLocator`:
  - constructors `()`, `(int)`, `(String)` (stores the url, id = -1; a null string throws), `(int, String)`

**No stock screen calls `createImageDisplayable`.** It appears only in the wrappers (NullDSIDisplayManagement, the LoggingDecorator, the Proxy and the Provider) and in DSITracer.jar.

**How stock Java reaches the service** (`fwhmi/DisplayManager.start`):
- `ServiceTracker(bc, "org.dsi.ifc.displaymanagement.DSIDisplayManagement", this)`.
- Its listener is registered as the OSGi service `org.dsi.ifc.base.DSIListener` with:
  - DEVICE_NAME = `org.dsi.ifc.displaymanagement.DSIDisplayManagementListener`
  - DEVICE_INSTANCE = 0

## 5. Stock dmdt
- Files: `/eso/bin/apps/dmdt` (11,880 B) and `/eso/lib/libdmdt_core.so`. Identical on K3324; K3663 differs only in build strings.
- Commands: `gd`, `gc`, `gs`, `dc cid did…`, `sc display cid`, `sb display`, `dm display on|off`, `ts display path`.
- Stock scripts run it with `LD_LIBRARY_PATH=/eso/lib IPL_CONFIG_DIR=/etc/eso/production` (see `enableDisplayMgrDebugMode.sh`).
- *Upstream doc:* the cluster's display id is 4, and dmdt silently ignores wrong ids.
- `ts 4 /fs/sda0/x.png` saves a stock screenshot of exactly what goes to the cluster.

## 6. Other stock video facilities (none is the best fit)

| Facility | What it is | Usable for us? |
|---|---|---|
| `libnvss_video.so`, `libnvsc_video.so` | NVIDIA H.264 decoder, as used by gal | Native code only |
| `/eso/bin/apps/videoovermost` (+ .sh) and the `asimmx{videoovermost,videoencoding,videomanagement}` proxies | MOST video routing for SDIS/rear seats | No |
| `libdsikomogfxstreamsinkproxy` | Stream control | No pixel input |
| `enableKombiMapMOST.sh`, `SCALE/clustermap_activate.sh` | Coding for "map in cluster" | A prerequisite the car must already have |
| `/mnt/app/navigation/KombiDEBUGMostInMainMap` | Shows the cluster stream on the main screen | Bench tests only |

## 7. Answer
Yes. Our Java in the HMI can do it with stock facilities only:
1. Create an image displayable from a BMP our renderer writes.
2. Declare context 70 = {it}.
3. Switch display 4 to it.
4. Refresh it with `requestUpdateImageDisplayable`.
5. Switch back to the navigation context when done.

The stock displaymanager does the encoding and the MOST transport.

**Unproven (car only):**
- whether a DT_BACKGROUND displayable is drawn inside a display-4 context;
- the refresh rate it reaches;
- the order of the response arguments.

## 8. Upstream package: read only
Read: `docs/Development.md`, `config/gal_dualscreen.conf`, `config/profiles.conf`.

What it told us about stock:
- display 4 is the cluster;
- window 33 is the stock map, and its size differs per car;
- stock contexts are 72 to 75;
- the unit's GLES2 has no online shader compiler.

Nothing was copied.

## 9. Font source (for the renderer)
- `/mnt/app/eso/hmi/fonts/AudiTypeSemiExt_93_100_v22_high_2.ttf` (277,700 B)
- `/mnt/app/eso/hmi/fonts/AudiTypeSemiExtBold_93_100_v11_high_3.ttf` (206,020 B)
- Same names and sizes on K3341, K3324 and K3663.

## 10. Why the image displayable never reaches the cluster (car test + decompile, 2026-12-20)
Car (S6, K3341): `createImageDisplayable` answers 0 and display 4 switches to context 70, but the cluster shows only its empty grid.

K3341 `displaymanager` (from mifs-stage2), decompiled with Ghidra 12.1.3:
- `switchContext` hands the cluster encoder (`CMOSTEncoderInterface`) one content displayable. `reconfigureEncoder` (0x129d38) takes its width and height from it.
- The encoder only runs while the update rate is above 0 and the MOST connection is up (`process`, 0x12a480). At rate 0 it waits and drops the connection.
- Each frame, `process` calls 0x10a43c on the displayable. It reads a buffer count (+0x10), the current buffer (+0x14) and a buffer table (+0x24, 0x14 bytes per entry). The result goes straight to `NvVideoStreamEncoderEncodeFrame` (0x143bb0) as the surface. That layout belongs to client stream/window displayables.
- `createImageDisplayable` (0x119b14) makes a 0x18-byte bitmap object (vtable, type 5, did, GL texture, width, height) and adds it to the same displayable list (0x10b66c). The picture exists only as a GL texture for the display manager's own compositor.
- So with an image displayable as the content, 0x10a43c reads width and height as the buffer fields and returns a word from past the end of the object. The encoder never gets our pixels, and gets a bogus surface while the rate is above 0.

**Conclusion:** option A (and B) cannot feed the cluster. The cluster needs a displayable with client buffers, made by a native program (option C).

## 11. How a native client window becomes a displayable (decompile, 2026-12-20)
K3341 `displaymanager`, Ghidra 12.1.3. KD property ids from the QNX 6.5 SDP `KD/kd.h`.
- The display manager is the NV window and stream manager (`kdManageWindowsNV` / `kdManageStreamsNV`, 0x15e90c). It accepts every client window (`kdAcceptClientWindowNV`, 0x15ee64). There is no list of allowed clients. Each window gets a 0x180-byte displayable object (0x10b4fc): id at +8 (starts at -1), buffer count +0x10, current buffer +0x14, buffer table +0x18 (0x14 bytes per entry; up to 16). The cluster encoder reads exactly this layout (FINDINGS section 10).
- Window property events (0x15e588):
  - `KD_WINDOWPROPERTY_CAPTION` (69): the caption is read as text (at most 64 bytes) and `atoi` gives the displayable id. 0 is logged as a warning, -1 is ignored. Then the displays that use that id are refreshed (0x109f5c).
  - `KD_WINDOWPROPERTY_SIZE` (66): the buffers are released and the new size is stored (0x10a8b8).
- So a native program on the MMX needs:
  1. `kdCreateWindow` + `eglCreateWindowSurface`.
  2. The caption set to the displayable id in decimal, for example "99", after `kdRealizeWindow` so the property-change event fires.
  3. The cluster window's size (`dmdt gd` shows the stock 33).
  4. Frames drawn with GLES2 and `eglSwapBuffers`.

  The Java side then does what `DisplayableOutput` already does: `declareContexts` {id}, `switchContext(ctx, 4, session)`, `setUpdateRate(4, fps)`.
- This is the MHI2 (Tegra, OpenKODE) counterpart of MHI2Q's QNX Screen `ID_STRING` (kamgurgul/mib2q-carplay, docs/re/firmware/display-manager.md).
- Build: a QNX 6.5 armle-v7 cross toolchain with EGL/GLES2/KD headers (for example luka-dev/qnx65-armv7-toolchain). Link against the unit's own libKD/libEGL/libGLESv2.

## 12. Car proof: a native client window reaches the cluster (S6, K3341, 2026-12-20)
- **Proven:** a test client built with the toolchain (an 800x298 KD window, caption "98", GLES2 colour bars and a moving square at 10 fps) shows live on the cluster's map area after `dmdt dc 70 98` and `dmdt sc 4 70`. `dmdt sc 4 73` gives the map back.
- **Size matters:** the stock `loadandshowimage` window (800x480, displayable -2) shows on the main screen through stock context -9 = {-2}, but on the cluster only gives the grid with "Offroad". The grid is drawn by the cluster when no usable video arrives, not a frozen frame. 800x298 works. (Later: 400x240 shows too, unscaled at the bottom left; section 13.)
- **Stream ID:** with `nv_video_pid` unset in `displaymanager.json`, the encoder uses the fixed PID 0x11 for every displayable (config parser 0x13c964, default 0), so the displayable id does not matter to the cluster.
- **Linking:** the unit's libKD/libEGL/libGLESv2 have no section headers (taken from the IFS), so GNU ld cannot use them. Link against stub libraries with the same SONAMEs and exports; on the car the real libraries load. The SDK's own libKD is the generic QNX one (needs libiow, SONAME libKD.so.1) and must not be used.
- **dmdt on the car:** `gc`, `dc`, `sc`, `sb` work from a shell (`LD_LIBRARY_PATH=/eso/lib:/armle/lib:/root/lib-target IPL_CONFIG_DIR=/etc/eso/production`). `gs`, `gd` and `ts` print nothing and write no file. `sb 0` did not return the main screen to the HMI; after our client exited, the main screen stayed blank until the MENU key made the HMI switch again. Context 0 = {16} alone did not bring it back either.
- **Helper:** `oemu-cluster` (cockpit/native) fed 800x480 RGB565 pictures on stdin, scaled into its 800x298 window keeping the proportions: the cluster shows the whole picture, all four edges visible (the cluster's own labels such as "Offroad" are drawn on top). That scaled picture is small (about 500x298).
- **Visible shape** (ruler picture, 800x298 window, lines every 50 px): the whole window is drawn, but the physical tachometer and speedometer rings in front of the screen cover its sides, more towards the bottom. Visible x range: about 20..780 at y 0, 70..730 at y 50, 114..690 at y 100, 143..652 at y 150, 158..640 at y 200, 170..630 at y 250. The cluster's own separator line and trip panel start at about y 290; its road-name box ("Offroad") covers about x 300..460, y 245..298.
- That matches the renderer's RS7 fit (`CockpitArt.TACH`, `SPEEDO`: rows 97..384 of the 800x480 picture): the tachometer circle, moved up 97 rows, crosses x 103 at y 50, 144 at y 150 and 165 at y 250. So the output sends rows 97..394 1:1 (`Config.cropY`).
- **Arc fit:** a joint circle fit to the ruler edges (one radius, both sides) puts the rings' visible edges at centres x -136 and 936, row 375 of the 800x480 picture, radius 307 (rms 2 px); the window is centred between them. The right arc follows the speedometer at 10 px out (car-confirmed). On the left, candidate arcs judged by eye were inconclusive (the rings sit in front of the screen, so their edge depends on the viewpoint). Final fit: the cockpit drawn black on white, photographed from the driver's side. Per photo row the white gap between the screen edge and the arc was measured and divided by the arc's own photo width (10 screen px), giving the gap in screen px; raw photo px mislead, as the scale changes along the arc. Right: 5.7 px, even. A left arc at centre x -128, radius 312 (fitted in photo px) gave 5 px at the top and 9 px at the bottom. The left ring edge fitted in screen px is centre x -136.5, row 375, radius 307 (rms 0.5 px): the mirror of the right one. A left arc as that mirror (centre x -136, radius 318) matched the right within 1 px, but on a centred photo both gaps still widened from 6 px mid-way to 8-9 px at the ends: the rings curve more than circles about row 375. Fitted freely (centre and radius, rms 0.6 px), the visible edges are: tachometer centre (-128, 369) r 297, speedometer (915, 365) r 288 (picture px; seen from the driver's seat, so parallax is included). The arcs are concentric with them, 6 px in: (-128, 369) r 308 and (915, 365) r 299, width 10, ends at rows 112 and 376.

## 13. The road-name box ("Offroad") on the cluster (firmware + car, 2026-12-21)

### Solved: no box (car, 2026-12-26 | K3341, S6)

- **The cluster draws no box, and no strip, when it hears nothing about streets from the MMI start on:** neither `setCapabilities` nor any `setCurrentStreet`, `setTurnToStreet` or `setCityName`. Seen parked, without a route, on the stock map, after a power-knob restart (photo + log).
- Each alone is not enough. Capabilities held back, street sent: "Offroad", also after 3 hours locked. Street held back, capabilities sent (the 2026-12-21 startup test below): "---".
- That is why the earlier tests failed: `DSIKOMOManager.setDSIKOMONavInfo` sends `setCapabilities({true, true})` itself when the service binds, 36 to 47 s after the MMI start, before any of our code ran. On the RCC both stay in the error state ("not available") only until the first call.
- How: our own `de.audi.tghu.navi.app.cluster.DSIKOMOManager` replaces the stock class (our jar is first on the boot class path, as for the activators) and puts `StreetFilter` in front at once. It hides the box when the gauges are on at the MMI start, and holds until the next one. The drive mode is drawn in the picture instead, right under the G meter, with the two status lines below it.
- The gauges in it (car, 2026-12-26, photo): the whole picture shows, no box, the drive mode under the G meter, parked and without a route.
- Not checked yet: driving, a route, a start after a long sleep, which of the three texts matter, and the class on other trains than K3341 (their lsd.jxe was not compared).

### Update from the S6, 2026-12-23 | K3341, cluster 0106

- Runs 8 and 9 correct the earlier empty-string interpretation below. Empty MOST produced three dashes in a narrower box. Restoring navigation restored Offroad. The source of Offroad cannot be inferred from the older empty-string test alone.
- Run 9 showed a persistent minimum outline with 1, 4 and 16 word joiners. Long strings were ellipsized. LF, CRLF and Unicode line and paragraph separators produced one line. Literal `<br>` remained visible.
- Run 10 kept the map and compass requests at 6/18 and 7/1 and alternated extended guidance frame 5 between 0 and 1 twice. No visible suppression occurred across 1,440 checked frames. The display reports identify frame 6 only, so acceptance of the frame 5 change remains unconfirmed. Guidance was off.
- The captures and per-run notes are kept outside the repo (car data).

### Earlier observations, 2026-12-21 to 2026-12-22

- The navigation sends the street to the cluster in `ClusterService.setKombiStreetInformation`: `DSIKOMONavInfo.setCurrentStreet(lastCurrentStreet)`. `updateCurrentStreet` calls it on every position update, changed or not. The interface sits in `Navigation.getInstance().getDSIKOMOManager()` (`getDSIKOMONavInfo` / `setDSIKOMONavInfo`).
- "Offroad" is not in the HMI (lsd.jxe, lang_data.zip, locale.zip): the cluster draws it for an empty street.
- Sending our own text directly only works until the navigation's next update (the box cycled blank / "Offroad"). Putting a filter in front of the interface (`StreetFilter`) holds it: steady.
- Texts tried (car): " ", U+200B, U+00A0, U+FEFF, U+3000 and a tab draw a blank box; "" draws "Offroad"; NUL draws underscores. Nothing hides the box.
- `setCapabilities` (the navigation sends {true, true}): {false, true}, {true, false}, {false, false} change nothing visible.
- `setRgSelect` (the navigation's `viewModeToRgMode`: RGI 0, KDK 1, COMPASS 2, MAP 3): 0 and 4 keep the box, 1 blanks the whole cluster window, 2 flickers once and keeps the box.
- mib-cluster-map (GPL-3.0, read for the idea only) lists hiding this label as "no way found so far" (their #126, #178).
- Result, for gauges switched on after the MMI start: the cockpit shows a blank box (`Config.street = " "`) and keeps its own text above it.
- Layout around it: the G meter is radius 84 at row 203 (was 88 at 204) and the line under it has its baseline at row 318, so in styles with a face and chrome rim it clears the rim by about 5 px and the status line by about 7 px (the drive mode there overlapped the rim by 3 px; car photo 2026-12-21). The drive mode moved into the road-name box; the two lines now show oil / coolant temperature and the session's peak g / boost (an alert replaces the lower one).
- Where the street goes (car + strings, 2026-12-21): the provider of `dsi.komonavinfo.DSIKOMONavInfo` is not on the MMX: only the client (`/mnt/app/eso/lib/factories/libdsikomonavinfoproxy.so`) is. It runs on the RCC (`/net/rcc/usr/apps/MIBRoot`, classes `CDSIKOMONavInfoSA`, `CKomonavinfoPresCtrl`), which sends to the cluster over MOST, FBlock 0xCD. Each setter is sent only when its value changes ("parameter is not changed"), which explains why only changes reach the cluster although the navigation resends every update. `setCapabilities` is turned into a bit mask (`mCapabilMask`, its size logged) before sending; we only ever sent 2-entry lists.
- Decompiled (`MIBRoot` copied off the car with `ssh mmx 'cat /net/rcc/usr/apps/MIBRoot'`; Ghidra headless with `firmware/tools/ghidra_scripts/DumpByStrings.java` and the needles `Komonav:,mCapabilMask`, 2026-12-21): the capabilities mask has 2 bits only, `c[0] | (c[1] ? 2 : 0)`; entries past the second are ignored. A null or empty list sets the mask to 0xFF and sends the cluster a MOST error (op type 0xF, code 0x20) for that function instead of a status (op type 0xC). The street is sent the same way: an error until the first `setCurrentStreet`, then a status with the text after every one, also for ""; nothing reachable from DSI turns it back into an error. Car test (2026-12-21): an empty list while the gauges show (sent twice through the filter, logged on the car; the navigation's {true, true} restored after each) changed nothing visible. That leaves nothing in `DSIKOMONavInfo` that hides the box (`DSIKOMOGfxStreamSink`: see below). The cockpit shows the drive mode in it (blank when unknown).
- The street's error state (car test, 2026-12-21): a photo of another C7 (RS7, old-system card) shows the cockpit with no road-name box at all. To check whether the RCC's error state (no street sent since power-up) hides it, a test build put the filter in front of the interface at startup (in place 21 s after the Car state machine started) and blocked every street (12 in the first 2 minutes); the MMI was restarted with the power knob, which restarts the RCC too. The cluster then drew the box with "---". So the error state shows dashes and does not hide the box either. Why the RS7 has no box is not known. No published cluster adaptation for it was found. The test was removed.
- The cluster's foreground picture does not hide it (firmware + car, 2026-12-22): `dsi.komogfxstreamsink.DSIKOMOGfxStreamSink.setFGLayer(int fGRefPic)` picks the foreground picture the cluster draws over the video: `FGREFPIC_EMPTY` 0, `FGREFPIC_KDK` 1, `FGREFPIC_EV` 2, `FGREFPIC_MAP` 3. It is reached through `DSIKOMOManager.getDSIKOMOGfxStreamSink()`. The RCC (`FUN_007e29dc`) passes the value on to the cluster over MOST and reports the cluster's answer as `setFGLayerResult`. The stock navigation has a `KOMOSetFGLayerCommand` but no caller was found in its cluster, map and command classes, so the cluster probably runs on its default. Car test (2026-12-22, a temporary build that ran commands from a file): 0, 1, 2, 3, 0 on their own, then each between `fadeOut(1)` and `fadeIn(1, 0, 0)` as the stock `switchViewMode` does, changed nothing visible and no picture faded, with the cockpit and also with the stock map showing. The box stays with 0. The cluster's answers were not logged, so whether it gets and refuses them is not known.
- Photos of other C7 cars show no box, and one (RS6) shows "MAP 1" in the tab where the compass direction usually is; its author says the box is suppressed, not how.
- Navigation state over DDP2 (car, 2026-12-22): the MMI draws parts of the cluster itself through `dsi.ddp20.DSIDDP20` (frames `FRAME_TAB` 4 and `FRAME_COMPASS` 7, `setText`). `setNaviState(navigation, route)` with 3/0, 3/4, 3/5, 3/2, 3/6, 2/1, 2/0, 0/0 and 1/1 (3/1 is normal) changed nothing visible.
- Modes with a test picture (`oemu-cluster`, filmed 2026-12-22): `setRgSelect` 0, 2 and 4 show the picture with the box on top. In 1 (junction view) the street moves out of the box into a full-width strip under a shorter video area, which stays black, then shows the grid; pictures of 800x298, 800x480 and 400x298 did not appear there (400x240 was not seen there either). After the switch back to 3 the 400x240 picture showed at once, unscaled at the bottom left, so mode 3 takes other sizes than 800x298 (against section 12). Measured on the film, the video area in 1 is about 250 rows high (298 in 3); 800x250, 800x240, 800x256 and 480x240 showed only the grid too, as did 800x250 with `fadeIn` 0, 2 and 3 and with `setNaviState(3, 6)` plus `setFGLayer(1)` (car, filmed 2026-12-22).
- `setRgSelect` 5, 6 and 7 look like 3, with the box (car, filmed 2026-12-22). Street texts of 60, 130 and 250 characters make the box as wide as it gets (about x 200..600) and end in "...".
- The box is see-through: a grey fill that dims our picture to roughly half, under a near-white 1 to 2 px outline. On our black background the outline is what shows. Drawing brighter below it can make up for the fill but not for the outline, so the picture cannot hide the box; it can only make it part of the design (its width follows the text).
- Our own text in the cluster's tabs works (car, filmed 2026-12-22): `DSIDDP20.setText(4, cell, text, x, true)` with cell 0 = media (song), 1 = phone, 2 = navigation (compass). The text replaces the icon too, and stayed for the rest of the film (about 80 s, parked). `x` 0 and 1 both draw it; the phone tab is narrow ("T1" fits, "U1" became "..."). Cells 3 to 11, and frames 1 (`FRAME_STATUSLINE`) and 7, showed nothing. Probably how other cars show "MAP 1" there. A song change put the song and its icon back in cell 0; cells 1 and 2 still had our text 15 minutes later (parked). Not known: whether the MMI writes the compass back when the heading changes. The object: `Navigation.getInstance().getClusterService()`, then the private fields `combiService`, `frameStatusHandler`, `dsiController`, then `getDSI()`; it is null for the first 20 to 30 s after an MMI start.
- Frames (car, two filmed runs with test pictures, 2026-12-22): the MMI shows and hides the cluster's frames. `CombiFrameStatusHandler` (the `frameStatusHandler` above) sends `DSIDDP20.setFrameStatus(DisplayRequest)` with frame/request pairs: 18 shows, 1 hides; the stock code also uses 0, 2 and 19. The map page is frame 6 (`FRAME_CROSSING_ZOOM`); its `requestedFrames` there read `{4=2, 5=0, 6=18, 7=1, 9=2, 11=18, 13=18}`. The cluster follows these requests, but the box belongs to frame 6:
  - 6 off (1 or 0), or 6 off and 3 on: "Please wait...", no box and no picture. Frames 1 to 9, 17 and 21 all off: "Navigation is being initialized", the page seen after an MMI start.
  - 6 on again with 2 or 19: no change. 6 on plus 3, 5, 7, 8 or 17: no change, the box stays. 6 on plus 10 (navigation menu): an empty menu, no picture.
  - 6 off and 7 on: the compass page. During the changeover, for well under a second, the whole picture shows with the street as plain text in a clear strip, without the box. `setRgSelect(3)` and `fadeIn` one and two seconds later did not hold it.

## 14. Switching the cluster to its navigation page (firmware + car, 2026-12-21): not possible

- The cockpit only shows while the cluster is on its navigation page (our window replaces the map's, context 73). On any other page (trip, media, phone) the gauges run unseen.
- The only MMI-to-cluster page request in this firmware is `dsi.kombisync.DSIKombiSync` (v1; `kombisync2` is in the image too, but the RCC serves v1): `setMMIDisplayRequest(MMIDisplayRequest(tid, focus, screenFormat, mainContext, MenuContext(left, right, partialPopup, secondStatusLine), popupContext, quitInfo))`. The cluster answers with `responseKombiDisplayRequest` / `responseKombiDisplayStatus` (same fields plus animation info), so its current page is `mainContext` there. Shapes: `firmware/tools/class_dump.py` on `lsd.jxe`.
- The stock HMI never calls it: no `de/audi` class refers to `DSIKombiSync`, only the generic DSI proxy / provider code.
- On the RCC (`MIBRoot`), `CDSIKombiSyncSA` turns the calls into CAN messages (`vehicle_canrouting_KombiSynch_SetMMIDisplayRequest`, also menu state, display status, popups). `FUN_0048f018` registers the KombiSync CAN signals only when the vehicle variant (`this+0x330`) is 2 or 6; otherwise it logs `[CANR] KombiSync, no variant yet`. Which variant this car is: not known from the firmware.
- Car test (S6, K3341): a probe (a DSIKombiSyncListener subscribed to everything, removed again after the test) found the service, which reported `updateKombiCommunicationState(false, 2)` and message states `0,2` right after startup and nothing at all while the cluster pages were switched by hand. The RCC has no KombiSync link to this cluster, so a display request would go nowhere.
- Result: the MMI cannot switch this cluster's page; RS Focus turns the cockpit on, and the driver picks the navigation page on the cluster.
