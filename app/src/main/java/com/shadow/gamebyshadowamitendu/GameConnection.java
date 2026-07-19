package com.shadow.gamebyshadowamitendu;

import android.content.Context;

public class GameConnection {
    private static NearbyManager nearbyInstance;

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
}