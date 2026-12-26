// OEMUnlocker — (c) Realslow.7 — 7.wolslaeR
import com.realslow7.oemunlocker.cockpit.output.StreetFilter;
import com.realslow7.oemunlocker.core.Features;
import de.audi.atip.log.LogChannel;
import de.audi.tghu.navi.app.cluster.DSIKOMOManager;
import java.lang.reflect.*;
import java.util.*;
import org.dsi.ifc.komonavinfo.DSIKOMONavInfo;

/** What the cluster hears about streets: stock, with the gauges on at the MMI start (nothing), and switched on later. */
public class StreetFilterTest implements InvocationHandler {
    private final StringBuffer heard = new StringBuffer();
    private final DSIKOMONavInfo cluster = (DSIKOMONavInfo) Proxy.newProxyInstance(DSIKOMONavInfo.class.getClassLoader(), new Class[] { DSIKOMONavInfo.class }, this);

    public Object invoke(Object p, Method m, Object[] a) {
        heard.append(m.getName());
        for (int i = 0; i < a.length; i++) heard.append(' ').append(a[i] instanceof boolean[] ? Arrays.toString((boolean[]) a[i]) : a[i]);
        heard.append(';');
        return null;
    }
    private void expect(String what, String want) {
        if (!want.equals(heard.toString())) throw new AssertionError(what + "\n want " + want + "\n got  " + heard);
        heard.setLength(0);
    }
    private static void fresh() throws Exception {              // a new MMI start
        String[] names = { "now", "text", "navStreet", "started", "hidden" };
        Object[] values = { null, null, "", Boolean.FALSE, Boolean.FALSE };
        for (int i = 0; i < names.length; i++) { Field f = StreetFilter.class.getDeclaredField(names[i]); f.setAccessible(true); f.set(null, values[i]); }
    }
    private static void streets(DSIKOMONavInfo nav) { nav.setCurrentStreet("A St"); nav.setTurnToStreet("B St", "1"); nav.setCityName("C"); nav.setRgSelect(3); }

    public static void main(String[] args) throws Exception {
        StreetFilterTest t = new StreetFilterTest();
        String caps = "setCapabilities [true, true];", streets = "setCurrentStreet A St;setTurnToStreet B St 1;setCityName C;setRgSelect 3;";

        fresh();                                                // the feature is not in the package: the stock class
        Features.set(new Hashtable());
        DSIKOMOManager m = new DSIKOMOManager(null, new LogChannel());
        m.setDSIKOMONavInfo(t.cluster);
        if (m.getDSIKOMONavInfo() != t.cluster) throw new AssertionError("a filter without the feature");
        t.expect("stock", caps);

        Hashtable f = new Hashtable();                          // the feature, gauges off (no cockpit.conf on the PC)
        f.put("DS1_APP", "1"); f.put("DS1_COCKPIT", "1");
        Features.set(f);
        m.setDSIKOMONavInfo(t.cluster);
        streets(m.getDSIKOMONavInfo());
        t.expect("gauges off", caps + streets);
        StreetFilter.text(" "); StreetFilter.text(" "); streets(m.getDSIKOMONavInfo());
        t.expect("gauges switched on later", "setCurrentStreet  ;setCurrentStreet  ;setTurnToStreet B St 1;setCityName C;setRgSelect 3;");
        m.setDSIKOMONavInfo(null); m.setDSIKOMONavInfo(t.cluster);
        t.expect("the service came back", caps + "setCurrentStreet  ;");
        StreetFilter.text(null);
        t.expect("gauges off again", "setCurrentStreet A St;");

        fresh();                                                // gauges on at the start: not a word about streets, for good
        DSIKOMONavInfo nav = StreetFilter.connect(t.cluster, true);
        if (!StreetFilter.hidden()) throw new AssertionError("not hidden");
        StreetFilter.text(" "); streets(nav); StreetFilter.text(null);
        streets(StreetFilter.connect(t.cluster, false));
        t.expect("gauges on at the start", "setRgSelect 3;setRgSelect 3;");
        System.out.println("StreetFilterTest PASS");
    }
}
