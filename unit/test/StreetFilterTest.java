// OEMUnlocker — (c) ngustas
import com.realslow7.oemunlocker.cockpit.output.StreetFilter;
import com.realslow7.oemunlocker.core.Features;
import com.realslow7.oemunlocker.ds1.Ds1Cockpit;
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
        Field f = StreetFilter.class.getDeclaredField("started");
        f.setAccessible(true);
        f.setBoolean(null, false);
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
        Field read = Ds1Cockpit.class.getDeclaredField("confRead");
        read.setAccessible(true);
        read.setBoolean(null, true);
        Ds1Cockpit.enabled = false;
        m.setDSIKOMONavInfo(t.cluster);
        streets(m.getDSIKOMONavInfo());
        t.expect("gauges off", caps + streets);
        Ds1Cockpit.enabled = true;
        m.setDSIKOMONavInfo(null);
        m.setDSIKOMONavInfo(t.cluster);
        streets(m.getDSIKOMONavInfo());
        t.expect("gauges switched on later", caps + streets);

        fresh();
        m.setDSIKOMONavInfo(t.cluster);
        m.getDSIKOMONavInfo().setCapabilities(new boolean[] {true, true});
        streets(m.getDSIKOMONavInfo());
        Ds1Cockpit.enabled = false;
        m.setDSIKOMONavInfo(null);
        m.setDSIKOMONavInfo(t.cluster);
        streets(m.getDSIKOMONavInfo());
        t.expect("hidden across reconnect", "setRgSelect 3;setRgSelect 3;");
        System.out.println("StreetFilterTest PASS");
    }
}
