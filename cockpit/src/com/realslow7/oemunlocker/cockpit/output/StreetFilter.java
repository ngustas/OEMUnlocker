/* OEMUnlocker — (c) Realslow.7 — 7.wolslaeR */
package com.realslow7.oemunlocker.cockpit.output;

import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.komonavinfo.DSIKOMONavInfo;

/**
 * The cluster's road-name box (FINDINGS 13), always in front of the navigation's street interface (DSIKOMOManager).
 * hidden: the gauges were on when the MMI started. The cluster is then never told that streets are supported and never
 * gets a street, turn street or city, and draws no box (car test 2026-12-26). Both have to be held back from the start:
 * any text draws the box, so this holds until the next MMI start, also when the gauges go off.
 * Not hidden: every call goes through, except that while a text is set the cluster gets it instead of the
 * navigation's street (blank characters a blank box, "" the cluster's "Offroad").
 */
public final class StreetFilter implements DSIKOMONavInfo {
    private static StreetFilter now;
    private static String text, navStreet = "";
    private static boolean started, hidden;
    private final DSIKOMONavInfo in;

    private StreetFilter(DSIKOMONavInfo in) { this.in = in; }

    /** the navigation got its interface; hide counts at the first call only (the MMI start) */
    public static synchronized DSIKOMONavInfo connect(DSIKOMONavInfo in, boolean hide) {
        if (!started) { started = true; hidden = hide; }
        now = new StreetFilter(in);
        if (!hidden) {
            in.setCapabilities(new boolean[] { true, true });      // as the stock class does
            if (text != null) in.setCurrentStreet(text);
        }
        return now;
    }

    public static synchronized boolean hidden() { return hidden; }

    /** the box's text; null = the navigation's street */
    public static synchronized void text(String s) {
        if (s == null ? text == null : s.equals(text)) return;
        text = s;
        if (now != null && !hidden) now.in.setCurrentStreet(s != null ? s : navStreet);
    }

    private static synchronized void street(StreetFilter f, String street) {
        navStreet = street == null ? "" : street;
        if (!hidden) f.in.setCurrentStreet(text != null ? text : navStreet);
    }

    public void setCurrentStreet(String street) { street(this, street); }
    public void setTurnToStreet(String street, String signpost) { if (!hidden()) in.setTurnToStreet(street, signpost); }
    public void setCityName(String city) { if (!hidden()) in.setCityName(city); }
    public void setCapabilities(boolean[] caps) { if (!hidden()) in.setCapabilities(caps); }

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
