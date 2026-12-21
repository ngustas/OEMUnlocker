/* OEMUnlocker — (c) Realslow.7 — 7.wolslaeR */
package com.realslow7.oemunlocker.cockpit.output;

import org.dsi.ifc.displaymanagement.DSIDisplayManagement;
import org.dsi.ifc.displaymanagement.DSIDisplayManagementListener;
import org.dsi.ifc.displaymanagement.DisplayContext;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.util.tracker.ServiceTracker;
import org.osgi.util.tracker.ServiceTrackerCustomizer;

/**
 * Cockpit output on the cluster (FINDINGS 11, 12; proven on a car 2026-12-20): our native helper oemu-cluster
 * (cockpit/native) opens an OpenKODE client window captioned with our displayable id, the size of the cluster's map
 * window. We put that displayable alone in our own context and switch display 4 (the cluster's H.264-over-MOST display)
 * to it; the display manager encodes what the helper draws. The navigation's map context (73) is switched back on stop.
 *
 * Sequence: tracker finds DSIDisplayManagement -> first frame: start the helper (picture size = frame size), wait for its
 *   "ready" line -> declareContexts([ctx = {did}]) -> switchContext(ctx, 4, session) -> setUpdateRate -> showing.
 * Each new frame, at most maxFps per second: rows cropY.. of the picture as RGB565 to the helper's stdin, shown 1:1.
 * While we show, the cluster's road-name box gets street(text), else Config.street, through StreetFilter (FINDINGS 13).
 * If the navigation switches display 4 to its own context while we show, policy "hold" (the default) switches back
 * at most once every 2 s until ours shows again; "yield" pauses (no more frames). Stop: context, rate and street back, the helper's stdin closed.
 */
public final class DisplayableOutput implements CockpitOutput, ServiceTrackerCustomizer, DSIDisplayManagementListener, Runnable {
    public static final int DISPLAY_CLUSTER = 4;          // GfxStreamController: DisplaySwitchContextCommand(ctx, 4, 9876)
    public static final int CONTEXT_NAV_MAP = 73;         // DisplayManagerMIBHigh.defineContexts: 73 = [33]
    public static final String HELPER = "/mnt/app/eso/oemunlocker/oemu-cluster";   // the plan puts it there (planner.py)
    static final String DSI_NAME = "org.dsi.ifc.displaymanagement.DSIDisplayManagement";
    static final String LISTENER_NAME = "org.dsi.ifc.displaymanagement.DSIDisplayManagementListener";
    static final long STREET_MS = 2000;                   // StreetFilter re-checked (the navigation may get a new interface)
    static final long HOLD_RETRY_MS = 2000, READY_TIMEOUT_MS = 5000, HELPER_END_MS = 2000;

    /** Settings; the unit runtime fills them from its config file (unit/CONFIG_FORMATS.md). */
    public static final class Config {
        public int displayableId = 99;        // not used by the stock context table (ids 0, 16..59 are)
        public int context = 70;              // not declared by the stock HMI (table has 0..69, 71..76)
        public int display = DISPLAY_CLUSTER;
        public int session = 7071;
        public int restoreContext = CONTEXT_NAV_MAP;   // used when no other context was seen on display 4
        public int maxFps = 5;
        public int width = 800, height = 298; // the window: the cluster's map window (800x480 only gives the grid)
        public int cropY = 97;                // the picture row at the window's top: rows cropY.. shown 1:1 (the art is fitted
                                              // to that, FINDINGS 12); -1 = the whole picture scaled into the window
        public String helper = HELPER;
        public boolean hold = true;           // true = take the window back from the navigation (at most every 2 s, while
                                              // it is not ours); false = yield: pause until stopped
        public boolean dmdtContexts = false;  // true = declare/switch with the stock dmdt instead of DSI
        public int updateRate = 5;            // cluster encoder fps set after our switch (stock nav sets 10/1/0); 0 = leave it
        public String street = " ";           // the road-name box's text while we show (" " = a blank box, the
                                              // least there is: FINDINGS 13); null = the navigation's street
    }

    private final BundleContext bc;
    private final Config cfg;
    private final Log log;
    private final Object lock = new Object();

    private ServiceTracker tracker;
    private ServiceRegistration listenerReg;
    private DSIDisplayManagement dm;
    private Thread worker;

    private int[] pending; private int pw, ph;      // newest frame not yet sent
    private String state = "idle";
    private boolean running, showing, paused, ready;
    private int foreignContext = -1;                // last non-ours context seen on our display
    private long lastHold; private volatile boolean lost;   // hold: the navigation has the window
    private volatile int stockRate = -1;            // display's encoder rate before our switch (getUpdateRate), -1 = unknown
    private boolean rateSet;
    private Process helper;
    private java.io.OutputStream toHelper;
    private int hw, hh;                             // picture size the helper was started with
    private byte[] buf;
    private long lastStreet; private String sentStreet;   // the road-name text we last sent
    private volatile String boxText;                     // street(text); null = Config.street

    public DisplayableOutput(BundleContext bc, Config cfg, Log log) {
        this.bc = bc; this.cfg = cfg == null ? new Config() : cfg; this.log = log;
    }

    // ---------------------------------------------------------------- CockpitOutput
    public void start() {
        synchronized (lock) {
            if (running) return;
            running = true; state = "waiting";
        }
        try {
            java.util.Hashtable p = new java.util.Hashtable();
            p.put("DEVICE_NAME", LISTENER_NAME);
            p.put("DEVICE_INSTANCE", new Integer(0));
            listenerReg = bc.registerService("org.dsi.ifc.base.DSIListener", this, p);
        } catch (Throwable t) { log("listener not registered: " + t); }
        try { tracker = new ServiceTracker(bc, DSI_NAME, this); tracker.open(); }
        catch (Throwable t) { fail("no service tracker: " + t); return; }
        worker = new Thread(this, "oemu-cockpit-out");
        worker.setDaemon(true);
        worker.start();
    }

    public void frame(int[] rgb, int width, int height) {
        if (rgb == null || width <= 0 || height <= 0 || rgb.length < width * height) return;
        synchronized (lock) {
            if (!running) return;
            pending = rgb; pw = width; ph = height;
            lock.notifyAll();
        }
    }

    public String state() { synchronized (lock) { return state; } }

    public void stop() {
        Thread w;
        synchronized (lock) {
            if (!running && helper == null) return;
            running = false; w = worker; lock.notifyAll();
        }
        try { if (w != null) w.join(3000); } catch (InterruptedException e) {}
        DSIDisplayManagement d = dm;
        try {
            if (showing) {
                int back = foreignContext >= 0 ? foreignContext : cfg.restoreContext;
                if (cfg.dmdtContexts || d == null) log("dmdt sc: " + Dmdt.switchTo(cfg.display, back).trim());
                else d.switchContext(back, cfg.display, cfg.session);
                log("gave display " + cfg.display + " back to context " + back);
            }
            if (rateSet && !paused && d != null) {            // paused: the navigation took display back with its own rate
                int r = stockRate >= 0 ? stockRate : 10;  // unknown: stock CombiMapController's full rate
                d.setUpdateRate(cfg.display, r);
                log("update rate on display " + cfg.display + " back to " + r);
            }
        } catch (Throwable t) { log("stop: " + t); }
        if (sentStreet != null) log("street back to the navigation's " + StreetFilter.text(null));
        rateSet = false; showing = false; sentStreet = null; lastStreet = 0;
        endHelper();
        try { if (tracker != null) tracker.close(); } catch (Throwable t) {}
        try { if (listenerReg != null) listenerReg.unregister(); } catch (Throwable t) {}
        synchronized (lock) { if (!state.startsWith("failed")) state = "stopped"; }
    }

    // ---------------------------------------------------------------- worker
    public void run() {
        long last = 0;
        while (true) {
            int[] f; int w, h;
            synchronized (lock) {
                while (running && (pending == null || dm == null || paused)) waitLock(500);
                if (!running) return;
                long gap = 1000L / Math.max(1, cfg.maxFps) - (System.currentTimeMillis() - last);
                if (gap > 0) { waitLock(gap); continue; }
                f = pending; w = pw; h = ph; pending = null;
            }
            last = System.currentTimeMillis();
            try {
                int y0 = 0;
                if (cfg.cropY >= 0 && w == cfg.width && h > cfg.height) { y0 = Math.min(cfg.cropY, h - cfg.height); h = cfg.height; }
                if (helper == null) {
                    if (!startHelper(w, h)) return;
                    show();
                }
                if (w != hw || h != hh) continue;          // the helper's texture has the first frame's size
                send(f, y0 * w, w * h);
                if (showing) street();
                if (lost) retake();
            } catch (Throwable t) { fail("frame: " + t); return; }
        }
    }

    private boolean startHelper(int w, int h) throws java.io.IOException {
        dm.getUpdateRate(cfg.display);                    // answered in getUpdateRateResult while the helper starts
        String[] cmd = { cfg.helper, String.valueOf(cfg.displayableId), String.valueOf(cfg.width), String.valueOf(cfg.height),
                         String.valueOf(w), String.valueOf(h) };
        log(cfg.helper + " " + cmd[1] + " " + cmd[2] + " " + cmd[3] + " " + cmd[4] + " " + cmd[5]);
        final Process p = helper = Runtime.getRuntime().exec(cmd);
        toHelper = new java.io.BufferedOutputStream(p.getOutputStream(), 65536);
        hw = w; hh = h;
        buf = new byte[w * h * 2];
        Thread r = new Thread(new Runnable() { public void run() { readHelper(p); } }, "oemu-cockpit-helper");
        r.setDaemon(true);
        r.start();
        long end = System.currentTimeMillis() + READY_TIMEOUT_MS;
        synchronized (lock) {
            while (running && !ready && helper == p) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                waitLock(left);
            }
            if (ready) return true;
        }
        if (running) fail(cfg.helper + " not ready in " + READY_TIMEOUT_MS + " ms");
        return false;
    }

    /** the helper's output to our log; its "ready" line lets the switch go ahead */
    private void readHelper(Process p) {
        try {
            java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), "ISO-8859-1"));
            for (String s; (s = in.readLine()) != null; ) {
                log(s);
                if (s.startsWith("oemu-cluster: ready")) synchronized (lock) { ready = true; lock.notifyAll(); }
            }
        } catch (Throwable t) {}
        synchronized (lock) {
            if (helper == p && running) { state = "failed: " + cfg.helper + " ended"; running = false; }
            lock.notifyAll();
        }
    }

    /** n pixels from f[off], 0xRRGGBB -> RGB565, little-endian */
    private void send(int[] f, int off, int n) throws java.io.IOException {
        byte[] b = buf;
        for (int i = off, j = 0, e = off + n; i < e; i++) {
            int p = f[i];
            int v = (p >> 8) & 0xf800 | (p >> 5) & 0x07e0 | (p >> 3) & 0x001f;
            b[j++] = (byte) v;
            b[j++] = (byte) (v >> 8);
        }
        toHelper.write(b, 0, n * 2);
        toHelper.flush();
    }

    /** stdin closed: the helper ends by itself; killed if it has not after HELPER_END_MS */
    private void endHelper() {
        Process p = helper;
        helper = null;
        if (p == null) return;
        try { toHelper.close(); } catch (Throwable t) {}
        for (long end = System.currentTimeMillis() + HELPER_END_MS; System.currentTimeMillis() < end; ) {
            try { log(cfg.helper + " ended " + p.exitValue()); return; }
            catch (IllegalThreadStateException e) { try { Thread.sleep(100); } catch (InterruptedException x) {} }
        }
        p.destroy();
        log(cfg.helper + " killed");
    }

    private void show() {
        int[] dids = { cfg.displayableId };
        if (cfg.dmdtContexts) {
            log("dmdt dc: " + Dmdt.declare(cfg.context, dids).trim());
            log("dmdt sc: " + Dmdt.switchTo(cfg.display, cfg.context).trim());
        } else {
            dm.declareContexts(new DisplayContext[] { new DisplayContext(cfg.context, dids) });
            dm.switchContext(cfg.context, cfg.display, cfg.session);
        }
        if (cfg.updateRate > 0) {
            dm.setUpdateRate(cfg.display, cfg.updateRate);
            rateSet = true;
            log("update rate on display " + cfg.display + " set to " + cfg.updateRate);
        }
        showing = true;
        synchronized (lock) { state = "showing"; }
        log("context " + cfg.context + " = {" + cfg.displayableId + "} on display " + cfg.display);
    }

    public void street(String text) { boxText = text == null || text.length() == 0 ? null : text; if (showing) street(); }   // "" = "Offroad"

    /** the road-name text (street(text), else Config.street): at once when it changes, else re-sent every STREET_MS in
     *  case the navigation got a new interface */
    private synchronized void street() {
        String s = boxText != null ? boxText : cfg.street;
        long now = System.currentTimeMillis();
        if (s == null || s.equals(sentStreet) && now - lastStreet < STREET_MS) return;
        lastStreet = now;
        String err = StreetFilter.text(s);
        if (!s.equals(sentStreet)) log("street \"" + s + "\" " + err);
        sentStreet = s;
    }

    private void waitLock(long ms) { try { lock.wait(ms); } catch (InterruptedException e) {} }
    private void log(String s) { if (log != null) try { log.log("cockpit: " + s); } catch (Throwable t) {} }
    private void fail(String why) { log(why); synchronized (lock) { state = "failed: " + why; running = false; lock.notifyAll(); } }

    // ---------------------------------------------------------------- ServiceTrackerCustomizer
    public Object addingService(ServiceReference r) {
        Object s = null;
        try {
            s = bc.getService(r);
            if (s instanceof DSIDisplayManagement) {
                synchronized (lock) { dm = (DSIDisplayManagement) s; lock.notifyAll(); }
                log("DSIDisplayManagement found");
            }
        } catch (Throwable t) { log("addingService: " + t); }
        return s;
    }
    public void modifiedService(ServiceReference r, Object s) {}
    public void removedService(ServiceReference r, Object s) {
        synchronized (lock) { if (s == dm) { dm = null; showing = false; state = "waiting"; } }
    }

    // ---------------------------------------------------------------- DSIDisplayManagementListener (used parts)
    public void activeContext(int context, int display, int session) {
        if (display != cfg.display) return;
        if (context == cfg.context) { lost = false; log("display " + display + " shows our context"); return; }
        foreignContext = context;
        if (!showing) return;
        log("display " + display + " switched to context " + context + " (session " + session + ")");
        if (cfg.hold) { lost = true; retake(); }
        else {
            synchronized (lock) { paused = true; state = "paused"; }
        }
    }
    /** hold: switch the window back to ours, at most every HOLD_RETRY_MS (the worker retries with each frame) */
    private void retake() {
        long now = System.currentTimeMillis();
        DSIDisplayManagement d = dm;
        if (now - lastHold > HOLD_RETRY_MS && d != null) { lastHold = now; log("taking display " + cfg.display + " back"); d.switchContext(cfg.context, cfg.display, cfg.session); }
    }
    public void asyncException(int a, String b, int c) { log("asyncException " + a + " " + b + " " + c); }
    public void setUpdateRateResult(int a, int b) { log("setUpdateRate result " + a + "," + b); }
    public void getUpdateRateResult(int a, int b) {           // (display, rate) assumed; either order accepted
        log("update rate " + a + "," + b);
        if (!rateSet) stockRate = a == cfg.display ? b : a;
    }

    // ---------------------------------------------------------------- DSIDisplayManagementListener (unused)
    public void createImageDisplayableResponse(int a, int b) {}
    public void requestUpdateImageDisplayableResponse(int a, int b) {}
    public void destroyImageDisplayableResponse(int a, int b) {}
    public void getExtents(int a, int b, int c) {}
    public void fadeStarted(int a, int b) {}
    public void fadeComplete(int a, int b) {}
    public void getDisplayPower(int a, int b) {}
    public void getDisplayBrightness(int a, int b) {}
    public void getBrightness(int a, int b) {}
    public void getContrast(int a, int b) {}
    public void getColor(int a, int b) {}
    public void getTint(int a, int b) {}
    public void lockDisplayResult(int a) {}
    public void unlockDisplayResult(int a) {}
    public void setCroppingResult(int a, int b, int c, int d, int e, int f, int g, int h, int i, int j, int k) {}
    public void getDisplayableInfo(int a, int b, int c) {}
    public void takeScreenshotOnExternalStorageResult(int a, int b, String c) {}
    public void setDisplayTypeResult(int a, int b) {}
    public void getDisplayTypeResult(int a, int b) {}
    public void startComponentResult(int a, int b, int c, int d) {}
    public void stopComponentResult(int a, int b, int c, int d) {}
    public void setAnnotationDataResponse(int a, int b) {}
    public void initAnnotationsResponse(int a, int b) {}
}
