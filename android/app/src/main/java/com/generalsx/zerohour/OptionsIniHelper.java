package com.generalsx.zerohour;

import android.os.Environment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads/writes Options.ini before launching the game (VPN IP, SendDelay, graphics, audio)
 * and discovers live Tailscale/ZeroTier/Wi-Fi IPv4 addresses.
 */
final class OptionsIniHelper {
    static final class NetIp {
        final String ip;
        final String label;
        NetIp(String ip, String label) { this.ip = ip; this.label = label; }
    }

    private OptionsIniHelper() {}

    static File optionsFile(boolean zeroHour) {
        File ext = Environment.getExternalStorageDirectory();
        if (ext == null) return null;
        String[] candidates = zeroHour ? new String[] {
            "Generals/Data/ZeroHour_Data/Options.ini",
            "Generals/Command and Conquer Generals Zero Hour Data/Options.ini",
            "Command and Conquer Generals Zero Hour Data/Options.ini"
        } : new String[] {
            "Generals/Data/Generals_Data/Options.ini",
            "Generals/Command and Conquer Generals Data/Options.ini",
            "Command and Conquer Generals Data/Options.ini"
        };
        for (String rel : candidates) {
            File f = new File(ext, rel);
            if (f.isFile()) return f;
        }
        File fallback = new File(ext, candidates[1]);
        File parent = fallback.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        return fallback;
    }

    static Map<String, String> read(boolean zeroHour) {
        Map<String, String> map = new LinkedHashMap<>();
        File f = optionsFile(zeroHour);
        if (f == null || !f.isFile()) return map;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq > 0) {
                    String k = line.substring(0, eq).trim();
                    String v = line.substring(eq + 1).trim();
                    map.put(k, v);
                }
            }
        } catch (Exception ignored) {}
        return map;
    }

    static boolean write(boolean zeroHour, Map<String, String> updates) {
        File f = optionsFile(zeroHour);
        if (f == null) return false;
        Map<String, String> data = read(zeroHour);
        for (Map.Entry<String, String> e : updates.entrySet()) {
            data.put(e.getKey(), e.getValue());
        }
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileWriter fw = new FileWriter(f, false)) {
            for (Map.Entry<String, String> e : data.entrySet()) {
                fw.write(e.getKey() + " = " + e.getValue() + "\n");
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static List<NetIp> listLocalIps() {
        List<NetIp> result = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics != null && nics.hasMoreElements()) {
                NetworkInterface nic = nics.nextElement();
                if (!nic.isUp() || nic.isLoopback()) continue;
                String name = nic.getName() == null ? "" : nic.getName().toLowerCase();
                Enumeration<InetAddress> addrs = nic.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (!(addr instanceof Inet4Address)) continue;
                    String ip = addr.getHostAddress();
                    if (ip == null || ip.startsWith("127.")) continue;
                    String label = "TARMOQ";
                    if (ip.startsWith("100.") || name.contains("tailscale") || name.contains("tun")) {
                        label = "TAILSCALE";
                    } else if (ip.startsWith("10.147.") || name.contains("zt")) {
                        label = "ZEROTIER";
                    } else if (name.contains("wlan") || name.contains("ap")) {
                        label = "WI-FI";
                    }
                    result.add(new NetIp(ip, label));
                }
            }
        } catch (Exception ignored) {}
        return result;
    }

    static String preferredVpnIp() {
        List<NetIp> ips = listLocalIps();
        for (NetIp n : ips) {
            if ("TAILSCALE".equals(n.label)) return n.ip;
        }
        for (NetIp n : ips) {
            if ("ZEROTIER".equals(n.label)) return n.ip;
        }
        return ips.isEmpty() ? "" : ips.get(0).ip;
    }
}
