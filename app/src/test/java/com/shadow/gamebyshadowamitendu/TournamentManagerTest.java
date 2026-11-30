package com.shadow.gamebyshadowamitendu;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class TournamentManagerTest {

    private static class InMemoryCluster {
        final TournamentManager host;
        final Map<String, TournamentManager> clientsByTransport = new HashMap<>();
        final List<String> launchedByPeer = new ArrayList<>();
        final Map<String, List<String>> receivedByPeer = new HashMap<>();
        final Map<String, TournamentManager.LiveBoardState> lastLiveSeen = new HashMap<>();

        InMemoryCluster(String hostName) {
            this.host = new TournamentManager(true, hostName);
            receivedByPeer.put("P1", new ArrayList<>());
            host.setBracketListener(new TournamentManager.BracketListener() {
                @Override public void onStateUpdated(TournamentManager.TournamentSnapshot snapshot) {}
                @Override public void onLaunchMatch(String matchId, String xPeerId, String oPeerId, String xName, String oName) {
                    launchedByPeer.add("P1:" + matchId + ":" + xPeerId + "v" + oPeerId);
                }
                @Override public void onLiveBoardUpdated(TournamentManager.LiveBoardState liveBoard) {
                    lastLiveSeen.put("P1", liveBoard);
                }
                @Override public void onTournamentClosed(String reason) {}
            });
            host.setMatchListener(new TournamentManager.MatchListener() {
                @Override public void onMatchMessage(String matchId, String payload) {
                    receivedByPeer.get("P1").add(matchId + ":" + payload);
                }
                @Override public void onOpponentDisconnected(String matchId, String winnerPeerId) {}
                @Override public void onTournamentClosed(String reason) {}
            });
        }

        TournamentManager addClient(String transportId, String name) {
            TournamentManager client = new TournamentManager(false, name);
            clientsByTransport.put(transportId, client);
            client.setHostTransport(transportId, (id, msg) -> host.onTransportMessage(id, msg));

            client.setBracketListener(new TournamentManager.BracketListener() {
                @Override public void onStateUpdated(TournamentManager.TournamentSnapshot snapshot) {}
                @Override public void onLaunchMatch(String matchId, String xPeerId, String oPeerId, String xName, String oName) {
                    String pid = client.getLocalPeerId();
                    launchedByPeer.add(pid + ":" + matchId + ":" + xPeerId + "v" + oPeerId);
                }
                @Override public void onLiveBoardUpdated(TournamentManager.LiveBoardState liveBoard) {
                    lastLiveSeen.put(client.getLocalPeerId(), liveBoard);
                }
                @Override public void onTournamentClosed(String reason) {}
            });

            String assignedPeerId = host.registerRemoteClient(transportId, name,
                    (id, msg) -> {
                        TournamentManager target = clientsByTransport.get(id);
                        if (target != null) target.onTransportMessage("HOST", msg);
                    });
            assertNotNull(assignedPeerId);
            receivedByPeer.put(assignedPeerId, new ArrayList<>());
            client.setMatchListener(new TournamentManager.MatchListener() {
                @Override public void onMatchMessage(String matchId, String payload) {
                    receivedByPeer.get(assignedPeerId).add(matchId + ":" + payload);
                }
                @Override public void onOpponentDisconnected(String matchId, String winnerPeerId) {}
                @Override public void onTournamentClosed(String reason) {}
            });
            return client;
        }
    }

    @Test
    public void fourPlayerTournamentRunsConcurrentSemisAndRelaysFinalsWithoutBots() {
        InMemoryCluster cluster = new InMemoryCluster("Alice");
        assertFalse(cluster.host.canStartTournament()); // 1 player

        TournamentManager p2 = cluster.addClient("t2", "Bob");
        assertFalse(cluster.host.canStartTournament()); // 2 players

        TournamentManager p3 = cluster.addClient("t3", "Charlie");
        assertTrue(cluster.host.canStartTournament()); // 3 players allowed!

        TournamentManager p4 = cluster.addClient("t4", "Dana");
        assertEquals(4, cluster.host.getSnapshot().getConnectedCount());
        assertEquals(4, p4.getSnapshot().getConnectedCount());

        // Start 4-player knockout: M1 (P1 vs P2) and M2 (P3 vs P4) launch simultaneously
        assertTrue(cluster.host.startTournament());
        assertTrue(cluster.launchedByPeer.contains("P1:M1:P1vP2"));
        assertTrue(cluster.launchedByPeer.contains("P2:M1:P1vP2"));
        assertTrue(cluster.launchedByPeer.contains("P3:M2:P3vP4"));
        assertTrue(cluster.launchedByPeer.contains("P4:M2:P3vP4"));

        // P3 sends a move in M2 -> relayed through P1 hub to P4 while P1 plays M1
        p3.sendMatchMessage("MOVE:1,1");
        assertTrue(cluster.receivedByPeer.get("P4").contains("M2:MOVE:1,1"));
        assertFalse(cluster.receivedByPeer.get("P1").contains("M2:MOVE:1,1"));

        // P2 beats P1 in M1 (host is eliminated, yet hub keeps running!)
        p2.reportMatchResult(TournamentManager.MATCH_M1, "P2");
        cluster.host.notifyReturnedToBracket();
        p2.notifyReturnedToBracket();
        // Finals must NOT launch yet until M2 also finishes
        assertEquals(TournamentManager.Phase.SEMIFINALS, cluster.host.getSnapshot().phase);

        // P4 beats P3 in M2 and returns to bracket
        p4.reportMatchResult(TournamentManager.MATCH_M2, "P4");
        p3.notifyReturnedToBracket();
        p4.notifyReturnedToBracket();

        // Finals now launches between P2 (Winner M1) and P4 (Winner M2)
        assertEquals(TournamentManager.Phase.FINALS, cluster.host.getSnapshot().phase);
        assertTrue(cluster.launchedByPeer.contains("P2:FINALS:P2vP4"));
        assertTrue(cluster.launchedByPeer.contains("P4:FINALS:P2vP4"));
        assertFalse(cluster.launchedByPeer.contains("P1:FINALS:P2vP4"));

        // Relay Finals moves via eliminated host P1
        p2.sendMatchMessage("MOVE:2,2");
        assertTrue(cluster.receivedByPeer.get("P4").contains("FINALS:MOVE:2,2"));

        // Eliminated P1 & P3 receive live spectator board updates from Finals
        int[][] sampleBoard = {{1, 0, 0}, {0, 2, 0}, {0, 0, 0}};
        p2.publishLiveBoard(TournamentManager.MATCH_FINALS, sampleBoard, new int[]{-1, -1, -1}, 2);
        assertNotNull(cluster.lastLiveSeen.get("P1"));
        assertEquals(2, cluster.lastLiveSeen.get("P1").board[1][1]);
        assertNotNull(cluster.lastLiveSeen.get("P3"));

        // P4 wins Finals -> Champion crowned across all clients
        p4.reportMatchResult(TournamentManager.MATCH_FINALS, "P4");
        assertEquals(TournamentManager.Phase.COMPLETED, cluster.host.getSnapshot().phase);
        assertEquals("P4", cluster.host.getSnapshot().championId);
        assertEquals("Dana", p2.getSnapshot().championName);
        assertEquals("Dana", p3.getSnapshot().championName);
    }

    @Test
    public void threePlayerTournamentSeatsP3OnByeWatchingM1LiveThenMatchesWinnerInFinals() {
        InMemoryCluster cluster = new InMemoryCluster("Host");
        TournamentManager p2 = cluster.addClient("t2", "PlayerTwo");
        TournamentManager p3 = cluster.addClient("t3", "PlayerThree");

        assertTrue(cluster.host.startTournament());
        TournamentManager.TournamentSnapshot snap = p3.getSnapshot();
        assertEquals(TournamentManager.Phase.SEMIFINALS, snap.phase);
        assertEquals("BYE", snap.m2.status);
        assertEquals("P3", snap.m2.winnerId);
        assertEquals("P3", snap.finals.player2Id);

        // P3 did NOT launch into M2; P3 watches M1 live!
        assertFalse(cluster.launchedByPeer.contains("P3:M2:P3vBYE"));
        int[][] m1Board = {{1, 0, 0}, {0, 0, 0}, {0, 0, 0}};
        cluster.host.publishLiveBoard(TournamentManager.MATCH_M1, m1Board, new int[]{-1, -1, -1}, 2);
        assertNotNull(cluster.lastLiveSeen.get("P3"));
        assertEquals(1, cluster.lastLiveSeen.get("P3").board[0][0]);

        // Host wins M1 and returns to bracket -> Finals launches automatically: P1 vs P3
        cluster.host.reportMatchResult(TournamentManager.MATCH_M1, "P1");
        p2.notifyReturnedToBracket();
        cluster.host.notifyReturnedToBracket();

        assertEquals(TournamentManager.Phase.FINALS, cluster.host.getSnapshot().phase);
        assertTrue(cluster.launchedByPeer.contains("P1:FINALS:P1vP3"));
        assertTrue(cluster.launchedByPeer.contains("P3:FINALS:P1vP3"));

        // P3 wins Finals
        p3.reportMatchResult(TournamentManager.MATCH_FINALS, "P3");
        assertEquals(TournamentManager.Phase.COMPLETED, cluster.host.getSnapshot().phase);
        assertEquals("PlayerThree", cluster.host.getSnapshot().championName);
    }

    @Test
    public void disconnectDuringMatchAwardsForfeitToOpponent() {
        InMemoryCluster cluster = new InMemoryCluster("Host");
        TournamentManager p2 = cluster.addClient("t2", "P2");
        TournamentManager p3 = cluster.addClient("t3", "P3");
        cluster.addClient("t4", "P4");

        assertTrue(cluster.host.startTournament());
        // P4 disconnects mid-M2 -> P3 wins M2 by forfeit
        cluster.host.onTransportDisconnected("t4");
        assertEquals("P3", cluster.host.getSnapshot().m2.winnerId);

        // Host wins M1 -> both finalists return -> Finals P1 vs P3 starts
        cluster.host.reportMatchResult(TournamentManager.MATCH_M1, "P1");
        p2.notifyReturnedToBracket();
        cluster.host.notifyReturnedToBracket();
        p3.notifyReturnedToBracket();

        assertEquals(TournamentManager.Phase.FINALS, cluster.host.getSnapshot().phase);
        assertEquals("P1", cluster.host.getSnapshot().finals.player1Id);
        assertEquals("P3", cluster.host.getSnapshot().finals.player2Id);
    }
}
