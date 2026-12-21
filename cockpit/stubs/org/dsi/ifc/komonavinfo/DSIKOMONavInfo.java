/* OEMUnlocker — (c) Realslow.7 — 7.wolslaeR. Compile-only signature stub of a STOCK unit class (K3341 lsd J9 ROM); never shipped. */
package org.dsi.ifc.komonavinfo;
public interface DSIKOMONavInfo extends org.dsi.ifc.base.DSIBase {
    void setDistanceToNextManeuver(long d, int unit, boolean valid);
    void setETA(int a, short b, short c, short d, boolean e, boolean f);
    void setCurrentStreet(String street);
    void setTurnToStreet(String street, String signpost);
    void setCityName(String city);
    void setDistanceToDestination(long d, int unit, boolean valid);
    void setSemiDynRoute(boolean on);
    void setTrafficOffset(int a, short b, short c, short d, boolean e);
    void setRTT(short a, short b, boolean c);
    void setRgSelect(int sel);
    void setCapabilities(boolean[] caps);
    void setMapScale(int a, int b, boolean[] c, int d, int e, int f);
    void setMapScaleResult(int a, int b, boolean[] c, int d, int e, boolean[] f, boolean g);
}
