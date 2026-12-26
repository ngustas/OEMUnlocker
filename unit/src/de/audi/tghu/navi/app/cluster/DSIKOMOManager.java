// OEMUnlocker — (c) Realslow.7 — 7.wolslaeR
package de.audi.tghu.navi.app.cluster;

import com.realslow7.oemunlocker.cockpit.output.StreetFilter;
import com.realslow7.oemunlocker.core.Features;
import com.realslow7.oemunlocker.ds1.Ds1Cockpit;
import de.audi.atip.log.LogChannel;
import de.audi.tghu.command.CommandListManager;
import org.dsi.ifc.displaymanagement.DSIDisplayManagement;
import org.dsi.ifc.komogfxstreamsink.DSIKOMOGfxStreamSink;
import org.dsi.ifc.komonavinfo.DSIKOMONavInfo;
import org.dsi.ifc.komoview.DSIKOMOView;

/** The navigation's stock cluster manager (K3341 rom.classes, re-implemented exactly), except that with the cockpit
 *  gauges in the package StreetFilter goes in front of the street interface before the cluster hears anything
 *  (cockpit/FINDINGS.md 13). Loaded instead of the stock class because our jar is first on the boot class path. */
public class DSIKOMOManager {
    private static final int[] GFX_STREAM_SINK_ATTRIBUTES = { 1, 2, 3 };
    private static final int LEVEL = 1000000;
    private final LogChannel logChannel;
    private final DSIKOMODispatcher dispatcher;
    private DSIKOMONavInfo dsiKOMONavInfo;
    private DSIKOMOGfxStreamSink dsiKOMOGfxStreamSink;
    private DSIKOMOView dsiKOMOView;
    private DSIDisplayManagement dsiDisplayManagement;

    public DSIKOMOManager(CommandListManager lists, LogChannel log) {
        logChannel = log;
        dispatcher = new DSIKOMODispatcher(lists, new DSIKOMOHandler(log), log);
    }

    public final DSIKOMODispatcher getDispatcher() { return dispatcher; }
    public IDSIKOMOHandler getDSIDefaultHandler() { return (IDSIKOMOHandler) dispatcher.getDSIDefaultHandler(); }

    public void setDSIKOMONavInfo(DSIKOMONavInfo info) {
        logChannel.log(LEVEL, 1396, info);
        dsiKOMONavInfo = info;
        if (info == null) return;
        logChannel.log(LEVEL, 1397);
        try {
            if (Features.ds1Cockpit()) { dsiKOMONavInfo = StreetFilter.connect(info, Ds1Cockpit.startsOn()); return; }
        } catch (Throwable t) { }
        info.setCapabilities(new boolean[] { true, true });
    }
    public final DSIKOMONavInfo getDSIKOMONavInfo() { return dsiKOMONavInfo; }

    public void setDSIKOMOGfxStreamSink(DSIKOMOGfxStreamSink sink) {
        logChannel.log(LEVEL, 1398, sink);
        dsiKOMOGfxStreamSink = sink;
        if (sink != null) sink.setNotification(GFX_STREAM_SINK_ATTRIBUTES, getDispatcher());
    }
    public final DSIKOMOGfxStreamSink getDSIKOMOGfxStreamSink() { return dsiKOMOGfxStreamSink; }

    public void setDSIKOMOView(DSIKOMOView view) {
        logChannel.log(LEVEL, 1399, view);
        dsiKOMOView = view;
        if (view != null) {
            view.setKomoViewStyle(1);
            view.enableKomoView(true);
        }
    }
    public final DSIKOMOView getDSIKOMOView() { return dsiKOMOView; }

    public void setDSIDisplayManagement(DSIDisplayManagement displays) {
        logChannel.log(LEVEL, 1400, displays);
        dsiDisplayManagement = displays;
        if (displays != null) displays.setDisplayType(4, 2);
    }
    public final DSIDisplayManagement getDSIDisplayManagement() { return dsiDisplayManagement; }
}
