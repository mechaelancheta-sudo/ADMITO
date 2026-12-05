package admito;

import java.net.*;
import java.util.*;

/** Works out which of this computer's addresses other devices on the same network should use. */
final class LanAddress {
    private LanAddress() {}

    record Candidate(String ip, String adapter, boolean privateRange) {}

    /** Set from the window ("Use this address") or the ADMITO_HOST environment variable. Comma-separated IPs allowed. */
    static volatile String manual = "";

    /** Adapters made by VPNs and virtual machines: phones usually cannot reach these, so they are listed LAST (never hidden). */
    private static final List<String> DEMOTED = List.of(
            "virtualbox", "vmware", "vmnet", "hyper-v", "vethernet", "wsl", "docker", "vpn", "tap-", "tap adapter", "wintun",
            "wireguard", "tailscale", "zerotier", "hamachi", "radmin", "bluetooth", "npcap", "br-", "veth", "virbr", "utun", "tun0");

    private static final Map<String, String> ADAPTERS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Best address first. Looked up on every call, because the address changes when the network does. */
    static List<String> find() {
        List<String> out = new ArrayList<>();
        String m = manual != null && !manual.isBlank() ? manual : System.getenv("ADMITO_HOST");
        if (m != null) for (String p : m.split("[,; ]+")) if (!p.isBlank()) out.add(p.trim());   // your choice always wins
        for (String ip : rank(scan(), routeAddress())) if (!out.contains(ip)) out.add(ip);
        return out;
    }

    /** Every usable IPv4 address on every adapter that is up. */
    private static List<Candidate> scan() {
        List<Candidate> found = new ArrayList<>();
        try {
            for (var ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String adapter = ni.getDisplayName() == null ? ni.getName() : ni.getDisplayName();
                for (var a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress()) {
                        found.add(new Candidate(a.getHostAddress(), adapter, a.isSiteLocalAddress()));
                        ADAPTERS.put(a.getHostAddress(), adapter);
                    }
            }
        } catch (Exception e) {
            System.err.println("Could not read the network adapters: " + e.getMessage());
        }
        return found;
    }

    /** The adapter name behind an address, shown in the window so you can tell Wi-Fi from a VPN. */
    static String adapterOf(String ip) { return ADAPTERS.getOrDefault(ip, "set by you"); }

    static boolean looksVirtual(String ip) {
        String a = adapterOf(ip).toLowerCase(Locale.ROOT);
        return DEMOTED.stream().anyMatch(a::contains) || ip.startsWith("192.168.56.");
    }

    static List<String> rank(List<Candidate> found, String routeIp) {
        return found.stream()
                .sorted(Comparator.comparingInt((Candidate c) -> score(c, routeIp)).reversed())
                .map(Candidate::ip).distinct().toList();
    }

    private static int score(Candidate c, String routeIp) {
        String adapter = c.adapter().toLowerCase(Locale.ROOT);
        int score = 0;
        if (DEMOTED.stream().anyMatch(adapter::contains) || c.ip().startsWith("192.168.56.")) score -= 20;
        if (c.privateRange()) score += 8;
        if (c.ip().equals(routeIp)) score += 4;          // the adapter the computer uses for outside traffic
        if (adapter.contains("wi-fi") || adapter.contains("wifi") || adapter.contains("wireless") || adapter.contains("wlan")
                || adapter.contains("ethernet")) score += 3;
        return score;
    }

    /** The local address used for outside traffic, or "" when offline. Connecting a UDP socket sends no data. */
    private static String routeAddress() {
        try (var socket = new DatagramSocket()) {
            socket.connect(InetAddress.getByName("8.8.8.8"), 53);
            return socket.getLocalAddress().getHostAddress();
        } catch (Exception e) {
            return "";
        }
    }

    static String url(String ip, int port) {
        return "http://" + ip + ":" + port + "/ui/";
    }

    /** Opens the Windows Firewall for the port (asks for administrator permission). Returns false if it could not start. */
    static boolean openFirewall(int port) {
        try {
            if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) return false;
            String args = "advfirewall firewall add rule name=\"Admito " + port + "\" dir=in action=allow protocol=TCP localport=" + port + " profile=any";
            new ProcessBuilder("powershell", "-NoProfile", "-Command",
                    "Start-Process netsh -Verb RunAs -WindowStyle Hidden -ArgumentList '" + args.replace("'", "''") + "'").start();
            return true;
        } catch (Exception e) {
            System.err.println("Could not open the firewall: " + e.getMessage());
            return false;
        }
    }

    /** Printed in the terminal and the Console tab each time the server starts. */
    static void announce(int port) {
        List<String> ips = find();
        System.out.println();
        System.out.println("============================================================");
        System.out.println(" ADMITO IS RUNNING");
        System.out.println(" This computer:   " + url("localhost", port));
        if (ips.isEmpty()) {
            System.out.println(" Other devices:   no network address found.");
            System.out.println("                  Connect to Wi-Fi or Ethernet, then restart the server.");
        } else {
            System.out.println(" Other devices (try the first; the rest are alternatives):");
            for (String ip : ips)
                System.out.println("   " + url(ip, port) + "   [" + adapterOf(ip) + (looksVirtual(ip) ? " - probably virtual/VPN" : "") + "]");
            System.out.println(" Phone must be on the SAME Wi-Fi. If it times out, click 'Allow through firewall' in the window.");
        }
        System.out.println("============================================================");
        System.out.println();
    }
}
