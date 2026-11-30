package com.shadow.gamebyshadowamitendu;

import android.content.Context;

public class GameConnection {

    public enum ActiveTransport {
        NONE,
        SOCKET,
        NEARBY,
        TOURNAMENT
    }

    private static NearbyManager nearbyInstance;
    private static SocketP2PManager socketInstance;
    private static TournamentManager tournamentInstance;
    private static ActiveTransport activeTransport = ActiveTransport.NONE;
    private static String activeEndpointId;
    private static String activePeerName = "Peer";

    public static synchronized NearbyManager getNearbyInstance(Context context, String name, NearbyManager.NearbyListener listener) {
        if (nearbyInstance == null) {
            nearbyInstance = new NearbyManager(context.getApplicationContext(), name, listener);
        } else {
            nearbyInstance.setLocalPlayerName(name);
            nearbyInstance.setListener(listener);
        }
        return nearbyInstance;
    }

    public static synchronized NearbyManager getNearbyInstance() {
        return nearbyInstance;
    }

    public static synchronized SocketP2PManager getSocketInstance(String name, SocketP2PManager.SocketP2PListener listener) {
        if (socketInstance == null) {
            socketInstance = new SocketP2PManager(name, listener);
        } else {
            socketInstance.setLocalName(name);
            socketInstance.setListener(listener);
        }
        return socketInstance;
    }

    public static synchronized SocketP2PManager getSocketInstance() {
        return socketInstance;
    }

    public static synchronized TournamentManager createTournamentHost(String localName) {
        tournamentInstance = new TournamentManager(true, localName);
        return tournamentInstance;
    }

    public static synchronized TournamentManager createTournamentClient(String localName) {
        tournamentInstance = new TournamentManager(false, localName);
        return tournamentInstance;
    }

    public static synchronized TournamentManager getTournamentInstance() {
        return tournamentInstance;
    }

    public static synchronized void setActiveSession(ActiveTransport transport, String endpointId, String peerName) {
        activeTransport = transport != null ? transport : ActiveTransport.NONE;
        activeEndpointId = endpointId;
        activePeerName = (peerName != null && !peerName.trim().isEmpty()) ? peerName.trim() : "Peer";
    }

    public static synchronized ActiveTransport getActiveTransport() {
        return activeTransport;
    }

    public static synchronized String getActiveEndpointId() {
        return activeEndpointId;
    }

    public static synchronized String getActivePeerName() {
        return activePeerName;
    }

    public static synchronized void clearTournament() {
        tournamentInstance = null;
        if (activeTransport == ActiveTransport.TOURNAMENT) {
            activeTransport = ActiveTransport.NONE;
        }
    }

    public static synchronized void clearAll() {
        activeTransport = ActiveTransport.NONE;
        activeEndpointId = null;
        activePeerName = "Peer";
        tournamentInstance = null;
        if (socketInstance != null) {
            socketInstance.setListener(null);
            socketInstance.stopAll();
            socketInstance = null;
        }
        if (nearbyInstance != null) {
            nearbyInstance.setListener(null);
            nearbyInstance.stopAll();
            nearbyInstance = null;
        }
    }
}
