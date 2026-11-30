package com.shadow.gamebyshadowamitendu;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class SocketP2PManager {
    private static final String TAG = "SocketP2PManager";
    private static final int DEFAULT_PORT = 8888;

    private ServerSocket serverSocket;
    private Socket socket;
    private BufferedReader reader;
    private PrintWriter writer;
    private Thread serverThread;
    private Thread clientThread;
    private Thread listenerThread;
    private boolean isRunning = false;

    private String localName = "Player 1";
    private SocketP2PListener listener;

    public interface SocketP2PListener {
        void onServerStarted(String qrPayload);
        void onTargetIdentified(String targetInfo);
        void onConnected(String peerName);
        void onDisconnected();
        void onMessageReceived(String message);
        void onError(String error);
    }

    public SocketP2PManager(String localName, SocketP2PListener listener) {
        this.localName = localName;
        this.listener = listener;
    }

    public void setListener(SocketP2PListener listener) {
        this.listener = listener;
    }

    /**
     * Asynchronously starts Host ServerSocket off the main UI thread to prevent NetworkOnMainThreadException.
     */
    public void startHostServerAsync(Context context) {
        stopAll();
        isRunning = true;
        Log.d(TAG, "Starting Host ServerSocket on background thread...");

        serverThread = new Thread(() -> {
            try {
                try {
                    serverSocket = new ServerSocket(DEFAULT_PORT);
                } catch (Exception e) {
                    serverSocket = new ServerSocket(0); // Fallback to available port
                }

                int port = serverSocket.getLocalPort();
                String ipAddress = getLocalIpAddress(context);
                String payload = ipAddress + ":" + port + "|" + localName;

                Log.i(TAG, "Host Server bound on " + ipAddress + ":" + port + " | Payload: " + payload);

                if (listener != null) {
                    listener.onServerStarted(payload);
                }

                if (serverSocket == null || serverSocket.isClosed()) return;
                Log.d(TAG, "Host Server listening for client connections...");
                Socket clientSocket = serverSocket.accept();
                socket = clientSocket;
                Log.i(TAG, "Client socket connected from " + clientSocket.getInetAddress());

                setupStreamsAndStartListening();
            } catch (Exception e) {
                Log.e(TAG, "Server socket error", e);
                if (listener != null) {
                    listener.onError("Failed to start host server: " + e.getMessage());
                }
            }
        });
        serverThread.start();
    }

    /**
     * Connects to Host using QR code payload: "IP:PORT|HOST_NAME"
     */
    public void connectToHost(Context context, String qrPayload) {
        stopAll();
        isRunning = true;
        Log.d(TAG, "connectToHost called with payload: " + qrPayload);

        if (qrPayload == null || !qrPayload.contains(":")) {
            Log.e(TAG, "Invalid QR Code payload format: " + qrPayload);
            if (listener != null) listener.onError("Invalid QR Code payload");
            return;
        }

        try {
            String[] parts = qrPayload.split("\\|");
            String hostInfo = parts[0];
            String hostName = parts.length > 1 ? parts[1] : "Host";

            String[] ipPort = hostInfo.split(":");
            String ip = ipPort[0];
            int port = Integer.parseInt(ipPort[1]);

            Log.i(TAG, "Connecting to Host target: " + hostName + " at " + ip + ":" + port);

            if (listener != null) {
                listener.onTargetIdentified("Target: " + hostName);
            }

            clientThread = new Thread(() -> {
                try {
                    socket = new Socket(ip, port);
                    Log.i(TAG, "Connected to Host socket at " + ip + ":" + port);
                    setupStreamsAndStartListening();
                } catch (Exception e) {
                    Log.e(TAG, "Client connection error to " + ip + ":" + port, e);
                    if (listener != null) listener.onError("Connection failed: " + e.getMessage());
                }
            });
            clientThread.start();

        } catch (Exception e) {
            Log.e(TAG, "Failed to parse host connection info", e);
            if (listener != null) listener.onError("Failed to parse host connection info");
        }
    }

    private void setupStreamsAndStartListening() {
        try {
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            writer = new PrintWriter(socket.getOutputStream(), true);

            // Send local name first
            writer.println("NAME:" + localName);
            Log.d(TAG, "Sent local name to peer: " + localName);

            // Read peer name
            String firstLine = reader.readLine();
            String peerName = "Peer";
            if (firstLine != null && firstLine.startsWith("NAME:")) {
                peerName = firstLine.substring(5);
            }
            Log.i(TAG, "Received peer name: " + peerName);

            if (listener != null) {
                listener.onConnected(peerName);
            }

            // Message listener loop
            listenerThread = new Thread(() -> {
                try {
                    String line;
                    while (isRunning && (line = reader.readLine()) != null) {
                        Log.d(TAG, "Received socket message: " + line);
                        if (listener != null) {
                            listener.onMessageReceived(line);
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Message listener stopped", e);
                } finally {
                    if (isRunning && listener != null) {
                        Log.i(TAG, "Peer disconnected from socket");
                        listener.onDisconnected();
                    }
                }
            });
            listenerThread.start();

        } catch (Exception e) {
            Log.e(TAG, "Setup streams error", e);
            if (listener != null) listener.onError("Failed to establish stream");
        }
    }

    public void sendMessage(String message) {
        new Thread(() -> {
            try {
                if (writer != null) {
                    writer.println(message);
                    Log.d(TAG, "Sent socket message: " + message);
                }
            } catch (Exception e) {
                Log.e(TAG, "Send message error", e);
            }
        }).start();
    }

    public void stopAll() {
        isRunning = false;
        try {
            if (writer != null) writer.close();
            if (reader != null) reader.close();
            if (socket != null && !socket.isClosed()) socket.close();
            if (serverSocket != null && !serverSocket.isClosed()) serverSocket.close();
            Log.d(TAG, "SocketP2PManager stopped all sockets and threads");
        } catch (Exception e) {
            Log.e(TAG, "Stop all error", e);
        }
    }

    @SuppressWarnings("deprecation")
    public static String getLocalIpAddress(Context context) {
        try {
            WifiManager wifiManager = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifiManager != null && wifiManager.isWifiEnabled()) {
                WifiInfo wifiInfo = wifiManager.getConnectionInfo();
                int ipAddress = wifiInfo.getIpAddress();
                if (ipAddress != 0) {
                    String ip = String.format(Locale.US, "%d.%d.%d.%d",
                            (ipAddress & 0xff),
                            (ipAddress >> 8 & 0xff),
                            (ipAddress >> 16 & 0xff),
                            (ipAddress >> 24 & 0xff));
                    Log.d(TAG, "Found Wi-Fi IP Address: " + ip);
                    return ip;
                }
            }
            List<NetworkInterface> interfaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface intf : interfaces) {
                List<InetAddress> addrs = Collections.list(intf.getInetAddresses());
                for (InetAddress addr : addrs) {
                    if (!addr.isLoopbackAddress()) {
                        String sAddr = addr.getHostAddress();
                        if (sAddr != null && sAddr.indexOf(':') < 0) { // IPv4
                            Log.d(TAG, "Found Network Interface IP Address: " + sAddr);
                            return sAddr;
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Get IP error", e);
        }
        return "127.0.0.1";
    }
}
