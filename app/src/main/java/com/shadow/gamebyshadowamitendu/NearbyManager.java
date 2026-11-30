package com.shadow.gamebyshadowamitendu;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;

import java.nio.charset.StandardCharsets;

public class NearbyManager {
    private static final String TAG = "NearbyManager";
    private static final String SERVICE_ID = "com.shadow.gamebyshadowamitendu.SERVICE_ID";
    private static final Strategy STRATEGY = Strategy.P2P_STAR;

    private final ConnectionsClient connectionsClient;
    private final String localPlayerName;
    private NearbyListener listener;
    private String remoteEndpointId;

    public interface NearbyListener {
        void onConnected(String endpointName);
        void onDisconnected();
        void onMessageReceived(String message);
        void onError(String error);
        void onEndpointFound(String endpointId, String endpointName);
    }

    public NearbyManager(Context context, String localName, NearbyListener listener) {
        this.connectionsClient = Nearby.getConnectionsClient(context);
        this.localPlayerName = localName;
        this.listener = listener;
    }

    public void setListener(NearbyListener listener) {
        this.listener = listener;
    }

    public void startAdvertising() {
        try {
            connectionsClient.stopAdvertising();
            AdvertisingOptions advertisingOptions = new AdvertisingOptions.Builder().setStrategy(STRATEGY).build();
            connectionsClient.startAdvertising(localPlayerName, SERVICE_ID, connectionLifecycleCallback, advertisingOptions)
                    .addOnSuccessListener(unused -> Log.d(TAG, "Advertising started successfully"))
                    .addOnFailureListener(e -> {
                        String msg = e.getMessage() != null ? e.getMessage() : "";
                        Log.w(TAG, "Advertising status: " + msg);
                    });
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException in startAdvertising", e);
            if (listener != null) listener.onError("Permissions required for hosting");
        } catch (Exception e) {
            Log.e(TAG, "Exception in startAdvertising", e);
        }
    }

    public void startDiscovery() {
        try {
            connectionsClient.stopDiscovery();
            DiscoveryOptions discoveryOptions = new DiscoveryOptions.Builder().setStrategy(STRATEGY).build();
            connectionsClient.startDiscovery(SERVICE_ID, endpointDiscoveryCallback, discoveryOptions)
                    .addOnSuccessListener(unused -> Log.d(TAG, "Discovery started successfully"))
                    .addOnFailureListener(e -> {
                        String msg = e.getMessage() != null ? e.getMessage() : "";
                        Log.w(TAG, "Discovery status: " + msg);
                    });
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException in startDiscovery", e);
            if (listener != null) listener.onError("Permissions required for searching");
        } catch (Exception e) {
            Log.e(TAG, "Exception in startDiscovery", e);
        }
    }

    public void stopAll() {
        try {
            connectionsClient.stopAdvertising();
            connectionsClient.stopDiscovery();
            connectionsClient.stopAllEndpoints();
        } catch (Exception e) {
            Log.e(TAG, "Error in stopAll", e);
        }
        remoteEndpointId = null;
    }

    public void sendMessage(String message) {
        if (remoteEndpointId != null) {
            try {
                connectionsClient.sendPayload(remoteEndpointId, Payload.fromBytes(message.getBytes(StandardCharsets.UTF_8)));
            } catch (Exception e) {
                Log.e(TAG, "Failed to send message", e);
            }
        }
    }

    public void requestConnection(String endpointId) {
        try {
            connectionsClient.requestConnection(localPlayerName, endpointId, connectionLifecycleCallback)
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Connection request status: " + e.getMessage());
                    });
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException in requestConnection", e);
            if (listener != null) listener.onError("Permissions required to connect");
        } catch (Exception e) {
            Log.e(TAG, "Exception in requestConnection", e);
        }
    }

    private final ConnectionLifecycleCallback connectionLifecycleCallback = new ConnectionLifecycleCallback() {
        @Override
        public void onConnectionInitiated(@NonNull String endpointId, @NonNull ConnectionInfo connectionInfo) {
            try {
                connectionsClient.acceptConnection(endpointId, payloadCallback);
            } catch (Exception e) {
                Log.e(TAG, "Failed to accept connection", e);
            }
        }

        @Override
        public void onConnectionResult(@NonNull String endpointId, @NonNull ConnectionResolution result) {
            if (result.getStatus().isSuccess()) {
                remoteEndpointId = endpointId;
                if (listener != null) listener.onConnected(endpointId);
            } else {
                if (listener != null) listener.onError("Connection failed");
            }
        }

        @Override
        public void onDisconnected(@NonNull String endpointId) {
            remoteEndpointId = null;
            if (listener != null) listener.onDisconnected();
        }
    };

    private final EndpointDiscoveryCallback endpointDiscoveryCallback = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String endpointId, @NonNull DiscoveredEndpointInfo info) {
            if (listener != null) listener.onEndpointFound(endpointId, info.getEndpointName());
        }

        @Override
        public void onEndpointLost(@NonNull String endpointId) {
            Log.d(TAG, "Endpoint lost: " + endpointId);
        }
    };

    private final PayloadCallback payloadCallback = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String endpointId, @NonNull Payload payload) {
            if (payload.getType() == Payload.Type.BYTES) {
                String message = new String(payload.asBytes(), StandardCharsets.UTF_8);
                if (listener != null) listener.onMessageReceived(message);
            }
        }

        @Override
        public void onPayloadTransferUpdate(@NonNull String endpointId, @NonNull PayloadTransferUpdate update) {
            // Progress updates
        }
    };
}
