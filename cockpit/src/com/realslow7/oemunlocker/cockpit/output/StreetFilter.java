/* OEMUnlocker — (c) Realslow.7 — 7.wolslaeR */
package com.realslow7.oemunlocker.cockpit.output;

import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.komonavinfo.DSIKOMONavInfo;

/**
 * The cluster's road-name box (FINDINGS 13). The navigation sends the street to the cluster through
 * Navigation.getInstance().getDSIKOMOManager().getDSIKOMONavInfo().setCurrentStreet, again on every position update,
 * and the cluster draws "Offroad" for an empty one. We put this filter in front of that interface: every call goes
 * through, except that while a text is set the cluster gets it instead of the navigation's street. text(null) gives
 * the cluster the navigation's last street back. The box itself cannot be hidden: any text draws it (blank characters
 * a blank box, "" the cluster's "Offroad"); neither setCapabilities nor setRgSelect drops it (car tests 2026-12-21).
 */
public final class StreetFilter implements DSIKOMONavInfo {
    static final String NAVIGATION = "de.audi.tghu.navi.app.Navigation";
    private final DSIKOMONavInfo in;
    private String text, navStreet = "";

    private StreetFilter(DSIKOMONavInfo in) { this.in = in; }

    /** puts the filter in place (again, if the navigation got a new interface) and sets its text; "" = the error */
    public static synchronized String text(String s) {
        try {
            StreetFilter f = filter(s != null);
            if (f != null) f.set(s);
            return f != null || s == null ? "" : "no DSIKOMONavInfo yet";
        } catch (Throwable t) { return t.toString(); }
    }

    /** the filter in front of the navigation's interface; null if there is none and make is false (or none yet) */
    private static StreetFilter filter(boolean make) throws Exception {
        Object nav = Class.forName(NAVIGATION).getMethod("getInstance", new Class[0]).invoke(null, new Object[0]);
        Object mgr = nav.getClass().getMethod("getDSIKOMOManager", new Class[0]).invoke(nav, new Object[0]);
        Object cur = mgr.getClass().getMethod("getDSIKOMONavInfo", new Class[0]).invoke(mgr, new Object[0]);
        if (cur == null || cur instanceof StreetFilter) return (StreetFilter) cur;
        if (!make) return null;                       // nothing to undo
        StreetFilter f = new StreetFilter((DSIKOMONavInfo) cur);
        mgr.getClass().getMethod("setDSIKOMONavInfo", new Class[] { Class.forName("org.dsi.ifc.komonavinfo.DSIKOMONavInfo") })
           .invoke(mgr, new Object[] { f });
        return f;
    }

    private synchronized void set(String s) {
        if (s == null ? text == null : s.equals(text)) return;
        text = s;
        in.setCurrentStreet(s != null ? s : navStreet);
    }

    public synchronized void setCurrentStreet(String street) {
        navStreet = street == null ? "" : street;
        in.setCurrentStreet(text != null ? text : navStreet);
    }

    // ---------------------------------------------------------------- everything else goes straight through
    public void setDistanceToNextManeuver(long d, int unit, boolean valid) { in.setDistanceToNextManeuver(d, unit, valid); }
    public void setETA(int a, short b, short c, short d, boolean e, boolean f) { in.setETA(a, b, c, d, e, f); }
    public void setTurnToStreet(String street, String signpost) { in.setTurnToStreet(street, signpost); }
    public void setCityName(String city) { in.setCityName(city); }
    public void setDistanceToDestination(long d, int unit, boolean valid) { in.setDistanceToDestination(d, unit, valid); }
    public void setSemiDynRoute(boolean on) { in.setSemiDynRoute(on); }
    public void setTrafficOffset(int a, short b, short c, short d, boolean e) { in.setTrafficOffset(a, b, c, d, e); }
    public void setRTT(short a, short b, boolean c) { in.setRTT(a, b, c); }
    public void setRgSelect(int sel) { in.setRgSelect(sel); }
    public void setCapabilities(boolean[] caps) { in.setCapabilities(caps); }
    public void setMapScale(int a, int b, boolean[] c, int d, int e, int f) { in.setMapScale(a, b, c, d, e, f); }
    public void setMapScaleResult(int a, int b, boolean[] c, int d, int e, boolean[] f, boolean g) { in.setMapScaleResult(a, b, c, d, e, f, g); }
    public void setNotification(int[] a, DSIListener l) { in.setNotification(a, l); }
    public void setNotification(int a, DSIListener l) { in.setNotification(a, l); }
    public void setNotification(DSIListener l) { in.setNotification(l); }
    public void clearNotification(int[] a, DSIListener l) { in.clearNotification(a, l); }
    public void clearNotification(int a, DSIListener l) { in.clearNotification(a, l); }
    public void clearNotification(DSIListener l) { in.clearNotification(l); }
}
