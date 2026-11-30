package com.shadow.gamebyshadowamitendu;

import android.content.Context;

public class GameConnection {
    private static NearbyManager nearbyInstance;
    private static SocketP2PManager socketInstance;

    public static synchronized NearbyManager getNearbyInstance(Context context, String name, NearbyManager.NearbyListener listener) {
        if (nearbyInstance == null) {
            nearbyInstance = new NearbyManager(context, name, listener);
        }
        return nearbyInstance;
    }

    public static NearbyManager getNearbyInstance() {
        return nearbyInstance;
    }

    public static void setNearbyInstance(NearbyManager manager) {
        nearbyInstance = manager;
    }

    public static synchronized SocketP2PManager getSocketInstance(String name, SocketP2PManager.SocketP2PListener listener) {
        if (socketInstance == null) {
            socketInstance = new SocketP2PManager(name, listener);
        } else {
            socketInstance.setListener(listener);
        }
        return socketInstance;
    }

    public static SocketP2PManager getSocketInstance() {
        return socketInstance;
    }

    public static void setSocketInstance(SocketP2PManager manager) {
        socketInstance = manager;
    }
}
