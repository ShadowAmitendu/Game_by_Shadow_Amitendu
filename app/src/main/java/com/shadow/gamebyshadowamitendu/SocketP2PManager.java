package com.shadow.gamebyshadowamitendu;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

public class SocketP2PManager {
    private static final String TAG = "SocketP2PManager";
    public static final int DEFAULT_PORT = 8888;
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int HANDSHAKE_TIMEOUT_MS = 8000;
    private static final String QR_PREFIX = "P2P|1|";
    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"
    );

    public static final class QrEndpoint {
        public final String ip;
        public final int port;
        public final String hostName;
        public final boolean isTournament;

        public QrEndpoint(String ip, int port, String hostName, boolean isTournament) {
            this.ip = ip;
            this.port = port;
            this.hostName = hostName;
            this.isTournament = isTournament;
        }
    }

    public static final class InterfaceCandidate {
        public final String interfaceName;
        public final String ipAddress;
        public final boolean isUp;
        public final boolean isLoopback;
        public final boolean isVirtual;
        public final boolean isSiteLocal;

        public InterfaceCandidate(String interfaceName, String ipAddress, boolean isUp,
                                  boolean isLoopback, boolean isVirtual, boolean isSiteLocal) {
            this.interfaceName = interfaceName;
            this.ipAddress = ipAddress;
            this.isUp = isUp;
            this.isLoopback = isLoopback;
            this.isVirtual = isVirtual;
            this.isSiteLocal = isSiteLocal;
        }
    }

    public interface SocketP2PListener {
        void onServerStarted(String qrPayload);
        void onQrUnavailable(String reason);
        void onTargetIdentified(String targetInfo, boolean isTournament);
        void onConnected(String clientId, String peerName);
        void onDisconnected(String clientId);
        void onMessageReceived(String clientId, String message);
        void onError(String error);
    }

    private static final class ClientSession {
        final String id;
        final Socket socket;
        final BufferedReader reader;
        final BufferedWriter writer;
        final ExecutorService writeExecutor;

        ClientSession(String id, Socket socket, BufferedReader reader, BufferedWriter writer) {
            this.id = id;
            this.socket = socket;
            this.reader = reader;
            this.writer = writer;
            this.writeExecutor = Executors.newSingleThreadExecutor();
        }

        void closeQuietly() {
            writeExecutor.shutdownNow();
            try { writer.close(); } catch (Exception ignored) {}
            try { reader.close(); } catch (Exception ignored) {}
            try { if (!socket.isClosed()) socket.close(); } catch (Exception ignored) {}
        }
    }

    private final ExecutorService lifecycleExecutor = Executors.newSingleThreadExecutor();
    private final AtomicInteger sessionGen = new AtomicInteger(0);
    private final AtomicInteger clientCounter = new AtomicInteger(0);
    private final Map<String, ClientSession> clients = new ConcurrentHashMap<>();

    private volatile ServerSocket serverSocket;
    private volatile Socket connectingSocket;
    private volatile boolean acceptMoreClients = true;
    private volatile String localName;
    private volatile SocketP2PListener listener;

    public SocketP2PManager(String localName, SocketP2PListener listener) {
        this.localName = sanitizeDisplayName(localName, "Player 1");
        this.listener = listener;
    }

    public void setListener(SocketP2PListener listener) {
        this.listener = listener;
    }

    public void setLocalName(String localName) {
        this.localName = sanitizeDisplayName(localName, "Player 1");
    }

    public void startHostServerAsync(Context context) {
        startHostServerAsync(context, 1, false);
    }

    public void startHostServerAsync(Context context, int maxClients, boolean isTournament) {
        final Context appContext = context.getApplicationContext();
        final int myGen = sessionGen.incrementAndGet();
        acceptMoreClients = true;

        lifecycleExecutor.execute(() -> {
            closeResourcesSync();
            if (myGen != sessionGen.get()) return;

            try {
                ServerSocket ss = createBoundServerSocket();
                serverSocket = ss;
                int port = ss.getLocalPort();
                String ipAddress = getLocalIpAddress(appContext);

                if (ipAddress == null) {
                    Log.w(TAG, "No LAN/Hotspot IPv4 address available for QR generation");
                    SocketP2PListener cb = listener;
                    if (cb != null) {
                        cb.onQrUnavailable("No Wi-Fi or Hotspot IP found; using Nearby discovery.");
                    }
                    // Keep ServerSocket closed if no reachable IP exists.
                    closeServerSocketQuietly(ss);
                    return;
                }

                String payload = encodeQrPayload(ipAddress, port, localName, isTournament);
                Log.i(TAG, "Host Server bound on " + ipAddress + ":" + port + " (maxClients=" + maxClients + ")");

                SocketP2PListener cb = listener;
                if (cb != null && myGen == sessionGen.get()) {
                    cb.onServerStarted(payload);
                }

                Thread acceptThread = new Thread(() -> runAcceptLoop(myGen, ss, maxClients), "SocketAccept-" + myGen);
                acceptThread.start();
            } catch (Exception e) {
                Log.e(TAG, "Failed to start host server", e);
                SocketP2PListener cb = listener;
                if (cb != null && myGen == sessionGen.get()) {
                    cb.onError("Failed to start host server: " + e.getMessage());
                }
            }
        });
    }

    private ServerSocket createBoundServerSocket() throws IOException {
        try {
            ServerSocket ss = new ServerSocket();
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(DEFAULT_PORT));
            return ss;
        } catch (IOException e) {
            ServerSocket fallback = new ServerSocket();
            fallback.setReuseAddress(true);
            fallback.bind(new InetSocketAddress(0));
            return fallback;
        }
    }

    private void runAcceptLoop(int myGen, ServerSocket ss, int maxClients) {
        try {
            while (myGen == sessionGen.get() && !ss.isClosed() && acceptMoreClients) {
                Socket accepted = ss.accept();
                if (myGen != sessionGen.get() || !acceptMoreClients) {
                    closeSocketQuietly(accepted);
                    break;
                }
                if (clients.size() >= maxClients) {
                    Log.w(TAG, "Rejecting extra client; room full (" + maxClients + ")");
                    closeSocketQuietly(accepted);
                    continue;
                }

                final String clientId = "sock_" + clientCounter.incrementAndGet();
                if (maxClients == 1) {
                    acceptMoreClients = false;
                    closeServerSocketQuietly(ss);
                }

                Thread clientThread = new Thread(
                        () -> performHandshakeAndListen(myGen, clientId, accepted),
                        "SocketClient-" + clientId
                );
                clientThread.start();
            }
        } catch (IOException e) {
            if (myGen == sessionGen.get() && acceptMoreClients && !ss.isClosed()) {
                Log.e(TAG, "Accept loop error", e);
                SocketP2PListener cb = listener;
                if (cb != null) {
                    cb.onError("Host server error: " + e.getMessage());
                }
            }
        }
    }

    public void connectToHost(Context context, String qrPayload) {
        QrEndpoint endpoint = parseQrPayload(qrPayload);
        if (endpoint == null) {
            SocketP2PListener cb = listener;
            if (cb != null) cb.onError("Invalid QR code. Please scan a game host QR code.");
            return;
        }

        SocketP2PListener initialCb = listener;
        if (initialCb != null) {
            initialCb.onTargetIdentified("Connecting to " + endpoint.hostName + "...", endpoint.isTournament);
        }

        final int myGen = sessionGen.incrementAndGet();
        lifecycleExecutor.execute(() -> {
            closeResourcesSync();
            if (myGen != sessionGen.get()) return;

            Thread connectThread = new Thread(() -> {
                Socket s = new Socket();
                connectingSocket = s;
                try {
                    s.connect(new InetSocketAddress(endpoint.ip, endpoint.port), CONNECT_TIMEOUT_MS);
                    if (myGen != sessionGen.get()) {
                        closeSocketQuietly(s);
                        return;
                    }
                    connectingSocket = null;
                    performHandshakeAndListen(myGen, "host", s);
                } catch (Exception e) {
                    connectingSocket = null;
                    closeSocketQuietly(s);
                    Log.e(TAG, "Client connection error to " + endpoint.ip + ":" + endpoint.port, e);
                    SocketP2PListener cb = listener;
                    if (cb != null && myGen == sessionGen.get()) {
                        cb.onError("Connection failed: " + e.getMessage());
                    }
                }
            }, "SocketConnect-" + myGen);
            connectThread.start();
        });
    }

    private void performHandshakeAndListen(int myGen, String clientId, Socket s) {
        ClientSession session = null;
        boolean connectedNotified = false;
        try {
            s.setTcpNoDelay(true);
            s.setSoTimeout(HANDSHAKE_TIMEOUT_MS);

            BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));

            writer.write("NAME:" + encodeField(localName) + "\n");
            writer.flush();

            String firstLine = reader.readLine();
            if (firstLine == null || !firstLine.startsWith("NAME:")) {
                throw new EOFException("Invalid peer handshake");
            }
            String peerName = sanitizeDisplayName(decodeField(firstLine.substring(5)), "Peer");

            s.setSoTimeout(0);
            if (myGen != sessionGen.get()) {
                closeSocketQuietly(s);
                return;
            }

            session = new ClientSession(clientId, s, reader, writer);
            clients.put(clientId, session);

            SocketP2PListener cb = listener;
            if (cb != null && myGen == sessionGen.get()) {
                connectedNotified = true;
                cb.onConnected(clientId, peerName);
            }

            String line;
            while (myGen == sessionGen.get() && (line = reader.readLine()) != null) {
                SocketP2PListener activeCb = listener;
                if (activeCb != null) {
                    activeCb.onMessageReceived(clientId, line);
                }
            }
        } catch (Exception e) {
            if (myGen == sessionGen.get()) {
                Log.w(TAG, "Socket session ended (" + clientId + "): " + e.getMessage());
            }
        } finally {
            clients.remove(clientId);
            if (session != null) {
                session.closeQuietly();
            } else {
                closeSocketQuietly(s);
            }
            if (myGen == sessionGen.get()) {
                SocketP2PListener cb = listener;
                if (cb != null) {
                    if (connectedNotified) {
                        cb.onDisconnected(clientId);
                    } else if ("host".equals(clientId)) {
                        cb.onError("Handshake with host failed");
                    }
                }
            }
        }
    }

    public void sendMessage(String message) {
        for (String clientId : clients.keySet()) {
            sendMessage(clientId, message);
            return;
        }
    }

    public void sendMessage(String clientId, String message) {
        if (clientId == null || message == null) return;
        final ClientSession session = clients.get(clientId);
        if (session == null) return;
        final int currentGen = sessionGen.get();

        session.writeExecutor.execute(() -> {
            try {
                session.writer.write(message);
                session.writer.write('\n');
                session.writer.flush();
            } catch (IOException e) {
                Log.w(TAG, "Write failed to " + clientId + ": " + e.getMessage());
                clients.remove(clientId);
                session.closeQuietly();
                SocketP2PListener cb = listener;
                if (cb != null && currentGen == sessionGen.get()) {
                    cb.onDisconnected(clientId);
                }
            }
        });
    }

    public void stopAcceptingNewClients() {
        acceptMoreClients = false;
        ServerSocket ss = serverSocket;
        serverSocket = null;
        if (ss != null) {
            lifecycleExecutor.execute(() -> closeServerSocketQuietly(ss));
        }
    }

    public void stopAll() {
        sessionGen.incrementAndGet();
        acceptMoreClients = false;

        final ServerSocket ss = serverSocket;
        serverSocket = null;
        final Socket pending = connectingSocket;
        connectingSocket = null;
        final List<ClientSession> snapshot = new ArrayList<>(clients.values());
        clients.clear();

        // Interrupt blocked reads/accepts on a background thread (never on UI thread).
        Thread closeThread = new Thread(() -> {
            closeServerSocketQuietly(ss);
            closeSocketQuietly(pending);
            for (ClientSession session : snapshot) {
                session.closeQuietly();
            }
        }, "SocketClose");
        closeThread.start();
    }

    private void closeResourcesSync() {
        acceptMoreClients = false;
        closeServerSocketQuietly(serverSocket);
        serverSocket = null;
        closeSocketQuietly(connectingSocket);
        connectingSocket = null;
        for (ClientSession session : clients.values()) {
            session.closeQuietly();
        }
        clients.clear();
    }

    private static void closeServerSocketQuietly(ServerSocket ss) {
        if (ss != null && !ss.isClosed()) {
            try { ss.close(); } catch (Exception ignored) {}
        }
    }

    private static void closeSocketQuietly(Socket s) {
        if (s != null && !s.isClosed()) {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    public static String encodeQrPayload(String ip, int port, String hostName, boolean isTournament) {
        String safeName = sanitizeDisplayName(hostName, "Host");
        return QR_PREFIX + (isTournament ? "TOURN" : "1V1") + "|" + ip + "|" + port + "|" + encodeField(safeName);
    }

    public static QrEndpoint parseQrPayload(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return null;

        if (trimmed.startsWith(QR_PREFIX)) {
            String[] parts = trimmed.split("\\|", -1);
            if (parts.length < 6) return null;
            String mode = parts[2];
            if (!"1V1".equals(mode) && !"TOURN".equals(mode)) return null;
            String ip = parts[3];
            if (!isValidIpv4(ip)) return null;
            int port = parseValidPort(parts[4]);
            if (port <= 0) return null;
            String name = sanitizeDisplayName(decodeField(parts[5]), "Host");
            return new QrEndpoint(ip, port, name, "TOURN".equals(mode));
        }

        // Legacy fallback: "IP:PORT|HOST_NAME"
        int pipeIdx = trimmed.indexOf('|');
        String hostInfo = pipeIdx >= 0 ? trimmed.substring(0, pipeIdx) : trimmed;
        String name = pipeIdx >= 0 ? sanitizeDisplayName(trimmed.substring(pipeIdx + 1), "Host") : "Host";

        int colonIdx = hostInfo.lastIndexOf(':');
        if (colonIdx <= 0 || colonIdx >= hostInfo.length() - 1) return null;
        String ip = hostInfo.substring(0, colonIdx);
        if (!isValidIpv4(ip)) return null;
        int port = parseValidPort(hostInfo.substring(colonIdx + 1));
        if (port <= 0) return null;
        return new QrEndpoint(ip, port, name, false);
    }

    public static boolean isValidIpv4(String ip) {
        return ip != null && IPV4_PATTERN.matcher(ip).matches();
    }

    private static int parseValidPort(String portStr) {
        try {
            int p = Integer.parseInt(portStr);
            return (p >= 1 && p <= 65535) ? p : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @SuppressWarnings("deprecation")
    public static String getLocalIpAddress(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getApplicationContext()
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network active = cm.getActiveNetwork();
                NetworkCapabilities caps = active != null ? cm.getNetworkCapabilities(active) : null;
                if (caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
                    LinkProperties lp = cm.getLinkProperties(active);
                    if (lp != null) {
                        for (LinkAddress la : lp.getLinkAddresses()) {
                            InetAddress addr = la.getAddress();
                            if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                                String hostAddress = addr.getHostAddress();
                                if (isValidIpv4(hostAddress)) {
                                    return hostAddress;
                                }
                            }
                        }
                    }
                }
            }

            List<InterfaceCandidate> candidates = new ArrayList<>();
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                boolean up = intf.isUp();
                boolean loopback = intf.isLoopback();
                boolean virtual = intf.isVirtual();
                String name = intf.getName() != null ? intf.getName().toLowerCase(Locale.ROOT) : "";
                for (InetAddress addr : Collections.list(intf.getInetAddresses())) {
                    if (addr instanceof Inet4Address) {
                        String sAddr = addr.getHostAddress();
                        if (isValidIpv4(sAddr)) {
                            candidates.add(new InterfaceCandidate(
                                    name, sAddr, up, loopback, virtual, addr.isSiteLocalAddress()));
                        }
                    }
                }
            }
            String selected = selectBestIpAddress(candidates);
            if (selected != null) {
                return selected;
            }

            WifiManager wifiManager = (WifiManager) context.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wifiManager != null && wifiManager.isWifiEnabled()) {
                WifiInfo wifiInfo = wifiManager.getConnectionInfo();
                int ipAddress = wifiInfo != null ? wifiInfo.getIpAddress() : 0;
                if (ipAddress != 0) {
                    return String.format(Locale.US, "%d.%d.%d.%d",
                            (ipAddress & 0xff),
                            (ipAddress >> 8 & 0xff),
                            (ipAddress >> 16 & 0xff),
                            (ipAddress >> 24 & 0xff));
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Get IP error", e);
        }
        return null;
    }

    public static String selectBestIpAddress(List<InterfaceCandidate> candidates) {
        if (candidates == null || candidates.isEmpty()) return null;

        String bestIp = null;
        int bestScore = Integer.MIN_VALUE;

        for (InterfaceCandidate c : candidates) {
            if (!c.isUp || c.isLoopback || c.isVirtual) continue;
            if (!isValidIpv4(c.ipAddress) || "127.0.0.1".equals(c.ipAddress) || c.ipAddress.startsWith("169.254.")) {
                continue;
            }
            String ifName = c.interfaceName != null ? c.interfaceName.toLowerCase(Locale.ROOT) : "";
            if (isExcludedInterface(ifName)) continue;

            int score = 0;
            if (ifName.startsWith("ap") || ifName.startsWith("swlan") || ifName.contains("softap")) {
                score += 120; // Hotspot host interface
            } else if (ifName.startsWith("wlan") || ifName.contains("wifi")) {
                score += 100; // Wi-Fi LAN interface
            } else if (ifName.startsWith("eth")) {
                score += 80;
            } else {
                score += 20;
            }

            if (c.isSiteLocal) {
                score += 50;
            }

            if (score > bestScore) {
                bestScore = score;
                bestIp = c.ipAddress;
            }
        }
        return bestIp;
    }

    private static boolean isExcludedInterface(String ifName) {
        return ifName.startsWith("rmnet")
                || ifName.startsWith("ccmni")
                || ifName.startsWith("pdp")
                || ifName.startsWith("tun")
                || ifName.startsWith("tap")
                || ifName.startsWith("ppp")
                || ifName.startsWith("dummy")
                || ifName.startsWith("clat")
                || ifName.startsWith("v4-rmnet")
                || "lo".equals(ifName);
    }

    private static String encodeField(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return value.replace("|", "_").replace("\n", " ");
        }
    }

    private static String decodeField(String value) {
        try {
            return URLDecoder.decode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    private static String sanitizeDisplayName(String value, String fallback) {
        if (value == null) return fallback;
        String trimmed = value.replace("\n", " ").replace("\r", " ").trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }
}
