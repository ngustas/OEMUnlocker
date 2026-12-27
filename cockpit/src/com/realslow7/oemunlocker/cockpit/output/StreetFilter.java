/* OEMUnlocker — (c) ngustas */
package com.realslow7.oemunlocker.cockpit.output;

import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.komonavinfo.DSIKOMONavInfo;

/** The cluster keeps the box once it hears about streets (cockpit/FINDINGS.md 10).
 * Latch the choice on first bind so a service reconnect cannot undo it. */
public final class StreetFilter implements DSIKOMONavInfo {
    private static boolean started, hidden;
    private final DSIKOMONavInfo in;

    private StreetFilter(DSIKOMONavInfo in) { this.in = in; }

    public static synchronized DSIKOMONavInfo connect(DSIKOMONavInfo in, boolean hide) {
        if (!started) { started = true; hidden = hide; }
        return hidden ? new StreetFilter(in) : in;
    }

    public void setCurrentStreet(String street) {}
    public void setTurnToStreet(String street, String signpost) {}
    public void setCityName(String city) {}
    public void setCapabilities(boolean[] caps) {}

    // ---------------------------------------------------------------- everything else goes straight through
    public void setDistanceToNextManeuver(long d, int unit, boolean valid) { in.setDistanceToNextManeuver(d, unit, valid); }
    public void setETA(int a, short b, short c, short d, boolean e, boolean f) { in.setETA(a, b, c, d, e, f); }
    public void setDistanceToDestination(long d, int unit, boolean valid) { in.setDistanceToDestination(d, unit, valid); }
    public void setSemiDynRoute(boolean on) { in.setSemiDynRoute(on); }
    public void setTrafficOffset(int a, short b, short c, short d, boolean e) { in.setTrafficOffset(a, b, c, d, e); }
    public void setRTT(short a, short b, boolean c) { in.setRTT(a, b, c); }
    public void setRgSelect(int sel) { in.setRgSelect(sel); }
    public void setMapScale(int a, int b, boolean[] c, int d, int e, int f) { in.setMapScale(a, b, c, d, e, f); }
    public void setMapScaleResult(int a, int b, boolean[] c, int d, int e, boolean[] f, boolean g) { in.setMapScaleResult(a, b, c, d, e, f, g); }
    public void setNotification(int[] a, DSIListener l) { in.setNotification(a, l); }
    public void setNotification(int a, DSIListener l) { in.setNotification(a, l); }
    public void setNotification(DSIListener l) { in.setNotification(l); }
    public void clearNotification(int[] a, DSIListener l) { in.clearNotification(a, l); }
    public void clearNotification(int a, DSIListener l) { in.clearNotification(a, l); }
    public void clearNotification(DSIListener l) { in.clearNotification(l); }
}
