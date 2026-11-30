package com.shadow.gamebyshadowamitendu;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes;
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class NearbyManager {
    private static final String TAG = "NearbyManager";
    private static final String SERVICE_ID = "com.shadow.gamebyshadowamitendu.SERVICE_ID";
    private static final Strategy STRATEGY = Strategy.P2P_STAR;
    public static final String PREFIX_1V1 = "1V1|";
    public static final String PREFIX_TOURNAMENT = "TOURN|";

    private final ConnectionsClient connectionsClient;
    private volatile String localPlayerName;
    private volatile NearbyListener listener;

    private final Map<String, String> endpointNames = new ConcurrentHashMap<>();
    private final Set<String> connectedEndpoints = Collections.synchronizedSet(new LinkedHashSet<>());
    private final Set<String> pendingEndpoints = Collections.synchronizedSet(new LinkedHashSet<>());

    private volatile int maxConnections = 1;
    private volatile boolean isTournamentAdvertising = false;
    private volatile boolean isAdvertisingActive = false;
    private volatile boolean isDiscoveryActive = false;

    public interface NearbyListener {
        void onConnected(String endpointId, String endpointName);
        void onDisconnected(String endpointId);
        void onMessageReceived(String endpointId, String message);
        void onError(String error);
        void onEndpointFound(String endpointId, String rawEndpointName);
        void onEndpointLost(String endpointId);
    }

    public NearbyManager(Context context, String localName, NearbyListener listener) {
        this.connectionsClient = Nearby.getConnectionsClient(context.getApplicationContext());
        this.localPlayerName = sanitizeName(localName);
        this.listener = listener;
    }

    public void setListener(NearbyListener listener) {
        this.listener = listener;
    }

    public void setLocalPlayerName(String localName) {
        this.localPlayerName = sanitizeName(localName);
    }

    public void startAdvertising() {
        startAdvertising(1, false);
    }

    public void startAdvertising(int maxConnections, boolean tournamentMode) {
        this.maxConnections = Math.max(1, maxConnections);
        this.isTournamentAdvertising = tournamentMode;
        String advertisedName = (tournamentMode ? PREFIX_TOURNAMENT : PREFIX_1V1) + localPlayerName;

        try {
            connectionsClient.stopAdvertising();
            AdvertisingOptions advertisingOptions = new AdvertisingOptions.Builder().setStrategy(STRATEGY).build();
            connectionsClient.startAdvertising(advertisedName, SERVICE_ID, connectionLifecycleCallback, advertisingOptions)
                    .addOnSuccessListener(unused -> {
                        isAdvertisingActive = true;
                        Log.d(TAG, "Advertising started as: " + advertisedName);
                    })
                    .addOnFailureListener(e -> {
                        isAdvertisingActive = false;
                        String msg = formatNearbyError("Advertising failed", e);
                        Log.w(TAG, msg, e);
                        NearbyListener cb = listener;
                        if (cb != null) cb.onError(msg);
                    });
        } catch (SecurityException e) {
            isAdvertisingActive = false;
            Log.e(TAG, "SecurityException in startAdvertising", e);
            NearbyListener cb = listener;
            if (cb != null) cb.onError("Nearby permissions are required to host");
        } catch (Exception e) {
            isAdvertisingActive = false;
            Log.e(TAG, "Exception in startAdvertising", e);
            NearbyListener cb = listener;
            if (cb != null) cb.onError("Unable to start Nearby hosting");
        }
    }

    public void startDiscovery() {
        try {
            connectionsClient.stopDiscovery();
            DiscoveryOptions discoveryOptions = new DiscoveryOptions.Builder().setStrategy(STRATEGY).build();
            connectionsClient.startDiscovery(SERVICE_ID, endpointDiscoveryCallback, discoveryOptions)
                    .addOnSuccessListener(unused -> {
                        isDiscoveryActive = true;
                        Log.d(TAG, "Discovery started successfully");
                    })
                    .addOnFailureListener(e -> {
                        isDiscoveryActive = false;
                        String msg = formatNearbyError("Discovery failed", e);
                        Log.w(TAG, msg, e);
                        NearbyListener cb = listener;
                        if (cb != null) cb.onError(msg);
                    });
        } catch (SecurityException e) {
            isDiscoveryActive = false;
            Log.e(TAG, "SecurityException in startDiscovery", e);
            NearbyListener cb = listener;
            if (cb != null) cb.onError("Nearby permissions are required to find games");
        } catch (Exception e) {
            isDiscoveryActive = false;
            Log.e(TAG, "Exception in startDiscovery", e);
            NearbyListener cb = listener;
            if (cb != null) cb.onError("Unable to start Nearby discovery");
        }
    }

    public void stopAdvertising() {
        isAdvertisingActive = false;
        try {
            connectionsClient.stopAdvertising();
        } catch (Exception e) {
            Log.w(TAG, "Error stopping advertising", e);
        }
    }

    public void stopDiscovery() {
        isDiscoveryActive = false;
        try {
            connectionsClient.stopDiscovery();
        } catch (Exception e) {
            Log.w(TAG, "Error stopping discovery", e);
        }
    }

    public void stopAll() {
        isAdvertisingActive = false;
        isDiscoveryActive = false;
        try {
            connectionsClient.stopAdvertising();
            connectionsClient.stopDiscovery();
            connectionsClient.stopAllEndpoints();
        } catch (Exception e) {
            Log.e(TAG, "Error in stopAll", e);
        }
        connectedEndpoints.clear();
        pendingEndpoints.clear();
        endpointNames.clear();
    }

    public void sendMessage(String message) {
        String firstEndpoint = null;
        synchronized (connectedEndpoints) {
            if (!connectedEndpoints.isEmpty()) {
                firstEndpoint = connectedEndpoints.iterator().next();
            }
        }
        if (firstEndpoint != null) {
            sendMessage(firstEndpoint, message);
        }
    }

    public void sendMessage(String endpointId, String message) {
        if (endpointId == null || message == null || !connectedEndpoints.contains(endpointId)) {
            return;
        }
        try {
            connectionsClient.sendPayload(endpointId, Payload.fromBytes(message.getBytes(StandardCharsets.UTF_8)))
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Failed to send payload to " + endpointId + ": " + e.getMessage());
                    });
        } catch (Exception e) {
            Log.e(TAG, "Failed to send message", e);
        }
    }

    public void requestConnection(String endpointId) {
        if (endpointId == null) return;
        this.maxConnections = 1;
        this.isTournamentAdvertising = false;
        try {
            connectionsClient.requestConnection(localPlayerName, endpointId, connectionLifecycleCallback)
                    .addOnFailureListener(e -> {
                        String msg = formatNearbyError("Connection failed", e);
                        Log.w(TAG, msg, e);
                        NearbyListener cb = listener;
                        if (cb != null) cb.onError(msg);
                    });
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException in requestConnection", e);
            NearbyListener cb = listener;
            if (cb != null) cb.onError("Nearby permissions are required to connect");
        } catch (Exception e) {
            Log.e(TAG, "Exception in requestConnection", e);
            NearbyListener cb = listener;
            if (cb != null) cb.onError("Unable to request connection");
        }
    }

    public boolean isAdvertisingActive() {
        return isAdvertisingActive;
    }

    public boolean isDiscoveryActive() {
        return isDiscoveryActive;
    }

    public static String stripEndpointPrefix(String rawName) {
        if (rawName == null) return "Player";
        if (rawName.startsWith(PREFIX_TOURNAMENT)) {
            return rawName.substring(PREFIX_TOURNAMENT.length());
        }
        if (rawName.startsWith(PREFIX_1V1)) {
            return rawName.substring(PREFIX_1V1.length());
        }
        return rawName;
    }

    public static boolean isTournamentEndpoint(String rawName) {
        return rawName != null && rawName.startsWith(PREFIX_TOURNAMENT);
    }

    private final ConnectionLifecycleCallback connectionLifecycleCallback = new ConnectionLifecycleCallback() {
        @Override
        public void onConnectionInitiated(@NonNull String endpointId, @NonNull ConnectionInfo connectionInfo) {
            String peerDisplay = stripEndpointPrefix(connectionInfo.getEndpointName());
            endpointNames.put(endpointId, peerDisplay);

            if (connectedEndpoints.size() + pendingEndpoints.size() >= maxConnections) {
                try {
                    connectionsClient.rejectConnection(endpointId);
                } catch (Exception ignored) {}
                return;
            }

            pendingEndpoints.add(endpointId);
            try {
                connectionsClient.acceptConnection(endpointId, payloadCallback);
            } catch (Exception e) {
                pendingEndpoints.remove(endpointId);
                Log.e(TAG, "Failed to accept connection", e);
                NearbyListener cb = listener;
                if (cb != null) cb.onError("Failed to accept connection");
            }
        }

        @Override
        public void onConnectionResult(@NonNull String endpointId, @NonNull ConnectionResolution result) {
            pendingEndpoints.remove(endpointId);
            if (result.getStatus().isSuccess()) {
                connectedEndpoints.add(endpointId);
                if (!isTournamentAdvertising) {
                    stopDiscovery();
                    stopAdvertising();
                } else if (connectedEndpoints.size() >= maxConnections) {
                    stopAdvertising();
                }
                String name = endpointNames.getOrDefault(endpointId, "Peer");
                NearbyListener cb = listener;
                if (cb != null) cb.onConnected(endpointId, name);
            } else {
                NearbyListener cb = listener;
                if (cb != null) {
                    int code = result.getStatus().getStatusCode();
                    cb.onError("Connection failed (" + ConnectionsStatusCodes.getStatusCodeString(code) + ")");
                }
            }
        }

        @Override
        public void onDisconnected(@NonNull String endpointId) {
            pendingEndpoints.remove(endpointId);
            connectedEndpoints.remove(endpointId);
            NearbyListener cb = listener;
            if (cb != null) cb.onDisconnected(endpointId);
        }
    };

    private final EndpointDiscoveryCallback endpointDiscoveryCallback = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String endpointId, @NonNull DiscoveredEndpointInfo info) {
            String rawName = info.getEndpointName();
            endpointNames.put(endpointId, stripEndpointPrefix(rawName));
            NearbyListener cb = listener;
            if (cb != null) cb.onEndpointFound(endpointId, rawName);
        }

        @Override
        public void onEndpointLost(@NonNull String endpointId) {
            Log.d(TAG, "Endpoint lost: " + endpointId);
            endpointNames.remove(endpointId);
            NearbyListener cb = listener;
            if (cb != null) cb.onEndpointLost(endpointId);
        }
    };

    private final PayloadCallback payloadCallback = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String endpointId, @NonNull Payload payload) {
            if (payload.getType() == Payload.Type.BYTES && payload.asBytes() != null) {
                String message = new String(payload.asBytes(), StandardCharsets.UTF_8);
                NearbyListener cb = listener;
                if (cb != null) cb.onMessageReceived(endpointId, message);
            }
        }

        @Override
        public void onPayloadTransferUpdate(@NonNull String endpointId, @NonNull PayloadTransferUpdate update) {
        }
    };

    private static String formatNearbyError(String prefix, Exception e) {
        if (e instanceof ApiException) {
            int code = ((ApiException) e).getStatusCode();
            switch (code) {
                case ConnectionsStatusCodes.STATUS_BLUETOOTH_ERROR:
                    return prefix + ": Enable Bluetooth and Wi-Fi to connect nearby";
                case ConnectionsStatusCodes.STATUS_ERROR:
                    return prefix + ": Nearby service unavailable";
                default:
                    if (code == 8034) {
                        return prefix + ": Turn on device Location services for Nearby discovery";
                    }
                    if (code >= 8030 && code <= 8036) {
                        return prefix + ": Required Nearby/Bluetooth permission missing";
                    }
                    if (code == ConnectionsStatusCodes.INTERNAL_ERROR) {
                        return prefix + ": Enable Bluetooth, Wi-Fi & Nearby permissions (INTERNAL_ERROR)";
                    }
                    return prefix + " (" + ConnectionsStatusCodes.getStatusCodeString(code) + ")";
            }
        }
        return prefix + (e.getMessage() != null ? ": " + e.getMessage() : "");
    }

    private static String sanitizeName(String name) {
        if (name == null) return "Player 1";
        String trimmed = name.replace("|", "_").replace("\n", " ").trim();
        return trimmed.isEmpty() ? "Player 1" : trimmed;
    }
}
