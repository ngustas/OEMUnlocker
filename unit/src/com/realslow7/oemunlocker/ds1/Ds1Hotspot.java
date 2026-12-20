// OEMUnlocker — (c) Realslow.7 — 7.wolslaeR
package com.realslow7.oemunlocker.ds1;

/** 2026-12-20 hotspot mode (ds1.conf WIFI_MODE=hotspot): the DS1 joins the MMI's own hotspot, so its address comes from
 *  the hotspot's DHCP leases (dnsmasq format: "expiry mac ip hostname clientid", one lease per line).
 *  Pick order: the lease whose MAC is DS1_MAC; else a lease with an Espressif MAC prefix (the DS1 is an ESP32), the
 *  newest one (largest expiry) if there are several. Seen on DS1 dongles: 34:94:54 (audi-mib2-ds1-gauge) and 24:6f:28
 *  (an older S6 dongle, 2026-12-20). The file is read at most every READ_MS; the found address is kept until forget().
 *  Java 1.2 class library only (no split, no generics, no StringBuilder). */
public final class Ds1Hotspot {
    private Ds1Hotspot() {}

    /** where the MMI's hotspot keeps its leases (first that exists wins); not final: the offline test points elsewhere */
    public static String[] LEASES = { "/ramdisk/dnsmasq.leases", "/var/lib/misc/dnsmasq.leases", "/tmp/dnsmasq.leases" };
    /** Espressif OUIs (lower case, "xx:xx:xx") */
    public static final String[] ESPRESSIF = {
        "34:94:54", "24:6f:28", "24:0a:c4", "30:ae:a4", "3c:71:bf", "7c:9e:bd", "84:0d:8e", "8c:aa:b5", "a4:cf:12",
        "ac:67:b2", "b4:e6:2d", "bc:dd:c2", "c4:4f:33", "c8:2b:96", "cc:50:e3", "d8:a0:1d", "e8:68:e7", "ec:94:cb",
        "f0:08:d1", "fc:f5:c4", "08:3a:f2", "0c:b8:15", "10:52:1c", "40:22:d8", "44:17:93", "48:3f:da", "58:bf:25",
        "78:21:84", "94:b9:7e", "98:f4:ab", "a8:03:2a", "b0:a7:32", "c0:49:ef", "e0:5a:1b", "e8:db:84", "ec:62:60",
        "f4:12:fa", "fc:b4:67", "60:01:94", "5c:cf:7f", "18:fe:34", "2c:3a:e8", "68:c6:3a", "84:f3:eb", "dc:4f:22" };
    public static final long READ_MS = 5000;

    private static volatile String found;
    private static volatile String foundMac;
    private static long readAt;
    private static String lastLogged = "";

    /** the address found last (null: none) */
    public static String found() { return found; }
    public static String foundMac() { return foundMac; }

    /** drop the found address (the DS1 did not answer there): the next find() reads the leases again */
    public static synchronized void forget() { found = null; readAt = 0; }

    /** the DS1's address on the car's hotspot, or null when no lease matches (yet) */
    public static synchronized String find() {
        if (found != null) return found;
        long now = System.currentTimeMillis();
        if (readAt > 0 && now - readAt < READ_MS) return null;
        readAt = now;
        String want = Ds1.instance == null ? "" : Ds1.instance.ds1Mac;
        String text = null, file = null;
        for (int i = 0; i < LEASES.length && text == null; i++) { text = read(LEASES[i]); file = LEASES[i]; }
        String[] r = text == null ? null : pick(text, want);
        String msg = text == null ? "hotspot: no DHCP lease file (" + LEASES[0] + ")"
                : r == null ? "hotspot: no DS1 in " + file + (want.length() > 0 ? " (DS1_MAC " + want + ")" : " (no Espressif MAC)")
                : "hotspot: DS1 " + r[1] + " at " + r[0] + " (" + file + ")";
        if (!msg.equals(lastLogged)) { lastLogged = msg; Ds1.log(msg); }
        if (r == null) return null;
        foundMac = r[1];
        found = r[0];
        return found;
    }

    /** {ip, mac} of the DS1 lease in a dnsmasq lease file's text, or null (also the offline test's entry) */
    public static String[] pick(String text, String want) {
        want = norm(want);
        String bestIp = null, bestMac = null;
        long bestExp = Long.MIN_VALUE;
        java.util.StringTokenizer lines = new java.util.StringTokenizer(text, "\r\n");
        while (lines.hasMoreTokens()) {
            java.util.StringTokenizer f = new java.util.StringTokenizer(lines.nextToken(), " \t");
            if (f.countTokens() < 3) continue;
            String exp = f.nextToken(), mac = norm(f.nextToken()), ip = f.nextToken();
            if (ip.indexOf('.') < 0) continue;                              // IPv4 leases only
            if (want.length() > 0) {
                if (mac.equals(want)) return new String[] { ip, mac };
                continue;
            }
            if (!espressif(mac)) continue;
            long e;
            try { e = Long.parseLong(exp); } catch (Throwable t) { e = 0; }
            if (bestIp == null || e > bestExp) { bestIp = ip; bestMac = mac; bestExp = e; }
        }
        return bestIp == null ? null : new String[] { bestIp, bestMac };
    }

    public static boolean espressif(String mac) {
        mac = norm(mac);
        if (mac.length() < 8) return false;
        String p = mac.substring(0, 8);
        for (int i = 0; i < ESPRESSIF.length; i++) if (ESPRESSIF[i].equals(p)) return true;
        return false;
    }

    /** lower case, '-' as ':' */
    static String norm(String mac) {                                    // (no String.replace: the build refuses it)
        if (mac == null) return "";
        char[] c = mac.trim().toLowerCase().toCharArray();
        for (int i = 0; i < c.length; i++) if (c[i] == '-') c[i] = ':';
        return new String(c);
    }

    private static String read(String path) {
        java.io.FileInputStream in = null;
        try {
            java.io.File fl = new java.io.File(path);
            if (!fl.isFile()) return null;
            in = new java.io.FileInputStream(fl);
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[2048];
            int n;
            while ((n = in.read(b)) > 0 && o.size() < 65536) o.write(b, 0, n);
            return new String(o.toByteArray(), "ISO-8859-1");
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Throwable t) { }
        }
    }
}
