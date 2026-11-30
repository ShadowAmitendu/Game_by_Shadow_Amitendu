package com.shadow.gamebyshadowamitendu;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure-Java P2P Knockout Tournament coordinator supporting 3 or 4 real players (no bots).
 * Host (P1) acts as a Star Hub bridging both Socket and Nearby clients and relaying M2 / FINALS traffic.
 */
public class TournamentManager {

    public static final String MATCH_M1 = "M1";
    public static final String MATCH_M2 = "M2";
    public static final String MATCH_FINALS = "FINALS";
    public static final String PEER_HOST = "P1";
    public static final String PEER_BYE = "BYE";

    private static final String PREFIX_WELCOME = "T|WELCOME|";
    private static final String PREFIX_STATE = "T|STATE|";
    private static final String PREFIX_LAUNCH = "T|LAUNCH|";
    private static final String PREFIX_RELAY = "T|RELAY|";
    private static final String PREFIX_LIVE = "T|LIVE|";
    private static final String PREFIX_RESULT = "T|RESULT|";
    private static final String PREFIX_RETURN = "T|RETURN|";
    private static final String PREFIX_OPPONENT_LEFT = "T|OPP_LEFT|";
    private static final String PREFIX_CLOSED = "T|CLOSED|";

    public enum Phase {
        LOBBY,
        SEMIFINALS,
        FINALS,
        COMPLETED
    }

    public interface PeerTransport {
        void sendToTransport(String transportId, String message);
    }

    public interface BracketListener {
        void onStateUpdated(TournamentSnapshot snapshot);
        void onLaunchMatch(String matchId, String xPeerId, String oPeerId, String xName, String oName);
        void onLiveBoardUpdated(LiveBoardState liveBoard);
        void onTournamentClosed(String reason);
    }

    public interface MatchListener {
        void onMatchMessage(String matchId, String payload);
        void onOpponentDisconnected(String matchId, String winnerPeerId);
        void onTournamentClosed(String reason);
    }

    public static final class PlayerSlot {
        public final String peerId;
        public final String name;
        public final boolean connected;

        public PlayerSlot(String peerId, String name, boolean connected) {
            this.peerId = peerId;
            this.name = name;
            this.connected = connected;
        }
    }

    public static final class MatchBracketInfo {
        public final String matchId;
        public final String player1Id;
        public final String player1Name;
        public final String player2Id;
        public final String player2Name;
        public final String winnerId;
        public final String status; // WAITING, READY, LIVE, BYE, DONE, LOCKED

        public MatchBracketInfo(String matchId, String player1Id, String player1Name,
                                String player2Id, String player2Name, String winnerId, String status) {
            this.matchId = matchId;
            this.player1Id = player1Id;
            this.player1Name = player1Name;
            this.player2Id = player2Id;
            this.player2Name = player2Name;
            this.winnerId = winnerId;
            this.status = status;
        }
    }

    public static final class LiveBoardState {
        public final String matchId;
        public final String player1Name;
        public final String player2Name;
        public final int[][] board;
        public final int[] winType;
        public final int turnPlayer; // 1 or 2

        public LiveBoardState(String matchId, String player1Name, String player2Name,
                              int[][] board, int[] winType, int turnPlayer) {
            this.matchId = matchId;
            this.player1Name = player1Name;
            this.player2Name = player2Name;
            this.board = board;
            this.winType = winType;
            this.turnPlayer = turnPlayer;
        }
    }

    public static final class TournamentSnapshot {
        public final Phase phase;
        public final List<PlayerSlot> players;
        public final MatchBracketInfo m1;
        public final MatchBracketInfo m2;
        public final MatchBracketInfo finals;
        public final String championId;
        public final String championName;

        public TournamentSnapshot(Phase phase, List<PlayerSlot> players,
                                  MatchBracketInfo m1, MatchBracketInfo m2, MatchBracketInfo finals,
                                  String championId, String championName) {
            this.phase = phase;
            this.players = players;
            this.m1 = m1;
            this.m2 = m2;
            this.finals = finals;
            this.championId = championId;
            this.championName = championName;
        }

        public int getConnectedCount() {
            int count = 0;
            for (PlayerSlot p : players) {
                if (p.connected) count++;
            }
            return count;
        }
    }

    private static final class PeerChannel {
        final String peerId;
        String name;
        final String transportId;
        final PeerTransport transport;
        boolean connected = true;
        boolean inMatchScreen = false;

        PeerChannel(String peerId, String name, String transportId, PeerTransport transport) {
            this.peerId = peerId;
            this.name = name;
            this.transportId = transportId;
            this.transport = transport;
        }
    }

    private final boolean isHostHub;
    private volatile String localPeerId;
    private volatile String localName;

    // Host hub state
    private final Map<String, PeerChannel> hostPeersByPeerId = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, String> transportToPeerId = new ConcurrentHashMap<>();
    private final Set<String> launchedMatches = Collections.synchronizedSet(new HashSet<>());
    private int nextPeerNumber = 2;

    // Client upstream transport (when !isHostHub)
    private volatile String hostTransportId;
    private volatile PeerTransport hostTransport;

    // Shared synchronized bracket state
    private volatile Phase phase = Phase.LOBBY;
    private final List<PlayerSlot> playerSlots = new ArrayList<>();
    private volatile String m1P1 = "", m1P2 = "", m1Winner = "", m1Status = "WAITING";
    private volatile String m2P1 = "", m2P2 = "", m2Winner = "", m2Status = "WAITING";
    private volatile String finP1 = "", finP2 = "", finWinner = "", finStatus = "LOCKED";
    private volatile String championId = "";
    private volatile String championName = "";

    // Active local match context
    private volatile String activeMatchId;
    private volatile String activeMatchXId;
    private volatile String activeMatchOId;
    private volatile boolean localInMatchScreen = false;

    private final Map<String, LiveBoardState> liveBoards = new ConcurrentHashMap<>();
    private volatile BracketListener bracketListener;
    private volatile MatchListener matchListener;

    public TournamentManager(boolean isHostHub, String localName) {
        this.isHostHub = isHostHub;
        this.localName = sanitize(localName, "Player 1");
        if (isHostHub) {
            this.localPeerId = PEER_HOST;
            PeerChannel hostChannel = new PeerChannel(PEER_HOST, this.localName, "LOCAL", null);
            hostPeersByPeerId.put(PEER_HOST, hostChannel);
            rebuildLobbyFromHostPeers();
        } else {
            this.localPeerId = "";
        }
    }

    public boolean isHostHub() {
        return isHostHub;
    }

    public String getLocalPeerId() {
        return localPeerId;
    }

    public String getLocalName() {
        return localName;
    }

    public String getActiveMatchId() {
        return activeMatchId;
    }

    public void setBracketListener(BracketListener listener) {
        this.bracketListener = listener;
        if (listener != null) {
            listener.onStateUpdated(getSnapshot());
        }
    }

    public void setMatchListener(MatchListener listener) {
        this.matchListener = listener;
    }

    public void clearMatchListener(MatchListener expected) {
        if (this.matchListener == expected) {
            this.matchListener = null;
        }
    }

    public void setHostTransport(String transportId, PeerTransport transport) {
        this.hostTransportId = transportId;
        this.hostTransport = transport;
    }

    public synchronized void updateLocalHostName(String newName) {
        this.localName = sanitize(newName, "Player 1");
        if (isHostHub) {
            PeerChannel host = hostPeersByPeerId.get(PEER_HOST);
            if (host != null) {
                host.name = this.localName;
            }
            if (phase == Phase.LOBBY) {
                rebuildLobbyFromHostPeers();
                broadcastState();
            }
        }
    }

    // ==================== Host Hub Peer Lifecycle ====================

    public synchronized String registerRemoteClient(String transportId, String peerName, PeerTransport transport) {
        if (!isHostHub || transportId == null || transport == null) return null;
        if (phase != Phase.LOBBY || getConnectedLobbyCount() >= 4) {
            transport.sendToTransport(transportId, PREFIX_CLOSED + encode("Tournament already full or in progress"));
            return null;
        }

        String existingPeerId = transportToPeerId.get(transportId);
        if (existingPeerId != null) {
            return existingPeerId;
        }

        String assignedId = allocateNextPeerId();
        if (assignedId == null) {
            transport.sendToTransport(transportId, PREFIX_CLOSED + encode("Tournament lobby is full (4 players max)"));
            return null;
        }

        PeerChannel channel = new PeerChannel(assignedId, sanitize(peerName, "Player " + assignedId.substring(1)), transportId, transport);
        hostPeersByPeerId.put(assignedId, channel);
        transportToPeerId.put(transportId, assignedId);

        transport.sendToTransport(transportId, PREFIX_WELCOME + assignedId);
        rebuildLobbyFromHostPeers();
        broadcastState();
        return assignedId;
    }

    private String allocateNextPeerId() {
        for (int i = 2; i <= 4; i++) {
            String candidate = "P" + i;
            PeerChannel existing = hostPeersByPeerId.get(candidate);
            if (existing == null || !existing.connected) {
                return candidate;
            }
        }
        return null;
    }

    private int getConnectedLobbyCount() {
        int count = 0;
        for (PeerChannel ch : hostPeersByPeerId.values()) {
            if (ch.connected) count++;
        }
        return count;
    }

    public synchronized boolean canStartTournament() {
        return isHostHub && phase == Phase.LOBBY && getConnectedLobbyCount() >= 3;
    }

    public synchronized boolean startTournament() {
        if (!canStartTournament()) return false;

        List<PeerChannel> seated = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            PeerChannel ch = hostPeersByPeerId.get("P" + i);
            if (ch != null && ch.connected) {
                seated.add(ch);
            }
        }
        if (seated.size() < 3) return false;

        phase = Phase.SEMIFINALS;
        launchedMatches.clear();
        liveBoards.clear();

        m1P1 = seated.get(0).peerId;
        m1P2 = seated.get(1).peerId;
        m1Winner = "";
        m1Status = "LIVE";

        if (seated.size() >= 4) {
            m2P1 = seated.get(2).peerId;
            m2P2 = seated.get(3).peerId;
            m2Winner = "";
            m2Status = "LIVE";
            finP1 = "";
            finP2 = "";
            finWinner = "";
            finStatus = "LOCKED";
        } else {
            // 3 players: P3 waits on bracket watching M1 live and advances to Finals via Bye!
            m2P1 = seated.get(2).peerId;
            m2P2 = PEER_BYE;
            m2Winner = m2P1;
            m2Status = "BYE";
            finP1 = "";
            finP2 = m2Winner;
            finWinner = "";
            finStatus = "WAITING";
        }

        championId = "";
        championName = "";

        broadcastState();
        launchMatchIfReady(MATCH_M1, m1P1, m1P2);
        if (seated.size() >= 4) {
            launchMatchIfReady(MATCH_M2, m2P1, m2P2);
        }
        return true;
    }

    private void rebuildLobbyFromHostPeers() {
        playerSlots.clear();
        for (int i = 1; i <= 4; i++) {
            String pid = "P" + i;
            PeerChannel ch = hostPeersByPeerId.get(pid);
            if (ch != null && ch.connected) {
                playerSlots.add(new PlayerSlot(pid, ch.name, true));
            } else {
                playerSlots.add(new PlayerSlot(pid, "Waiting for player...", false));
            }
        }

        m1P1 = playerSlots.get(0).connected ? playerSlots.get(0).peerId : "";
        m1P2 = playerSlots.get(1).connected ? playerSlots.get(1).peerId : "";
        m1Winner = "";
        m1Status = (!m1P1.isEmpty() && !m1P2.isEmpty()) ? "READY" : "WAITING";

        m2P1 = playerSlots.get(2).connected ? playerSlots.get(2).peerId : "";
        m2P2 = playerSlots.get(3).connected ? playerSlots.get(3).peerId : "";
        m2Winner = "";
        if (!m2P1.isEmpty() && !m2P2.isEmpty()) {
            m2Status = "READY";
        } else if (!m2P1.isEmpty()) {
            m2Status = "BYE IF 3P";
        } else {
            m2Status = "WAITING";
        }

        finP1 = "";
        finP2 = "";
        finWinner = "";
        finStatus = "LOCKED";
        championId = "";
        championName = "";
    }

    // ==================== Message Handling ====================

    public void onTransportMessage(String sourceTransportId, String message) {
        if (message == null) return;
        if (isHostHub) {
            String fromPeerId = transportToPeerId.get(sourceTransportId);
            if (fromPeerId != null) {
                handleMessageAsHost(fromPeerId, message);
            }
        } else {
            handleMessageAsClient(message);
        }
    }

    public synchronized void onTransportDisconnected(String transportId) {
        if (!isHostHub) {
            if (phase != Phase.COMPLETED) {
                notifyClosed("Tournament host disconnected");
            }
            return;
        }

        String peerId = transportToPeerId.remove(transportId);
        if (peerId == null) return;

        PeerChannel ch = hostPeersByPeerId.get(peerId);
        if (ch != null) {
            ch.connected = false;
            ch.inMatchScreen = false;
        }

        if (phase == Phase.LOBBY) {
            hostPeersByPeerId.remove(peerId);
            rebuildLobbyFromHostPeers();
            broadcastState();
            return;
        }

        if (phase == Phase.SEMIFINALS) {
            handleDisconnectDuringMatch(MATCH_M1, m1P1, m1P2, m1Winner, peerId);
            if (!PEER_BYE.equals(m2P2)) {
                handleDisconnectDuringMatch(MATCH_M2, m2P1, m2P2, m2Winner, peerId);
            }
            // If P3 (waiting on bye in 3P) disconnects before Finals:
            if (PEER_BYE.equals(m2P2) && peerId.equals(m2Winner) && !m1Winner.isEmpty()) {
                crownChampion(m1Winner);
            } else {
                broadcastState();
                maybeLaunchFinalsOnHost();
            }
        } else if (phase == Phase.FINALS) {
            handleDisconnectDuringMatch(MATCH_FINALS, finP1, finP2, finWinner, peerId);
            broadcastState();
        }
    }

    private void handleDisconnectDuringMatch(String matchId, String p1, String p2, String existingWinner, String disconnectedPeerId) {
        if (!existingWinner.isEmpty()) {
            // Check if disconnected peer was the winner waiting for Finals
            if (phase == Phase.SEMIFINALS && disconnectedPeerId.equals(existingWinner)) {
                String otherWinner = MATCH_M1.equals(matchId) ? m2Winner : m1Winner;
                if (!otherWinner.isEmpty() && isPeerConnected(otherWinner)) {
                    crownChampion(otherWinner);
                }
            }
            return;
        }
        if (disconnectedPeerId.equals(p1) || disconnectedPeerId.equals(p2)) {
            String survivor = disconnectedPeerId.equals(p1) ? p2 : p1;
            if (isPeerConnected(survivor)) {
                sendDirectToPeer(survivor, PREFIX_OPPONENT_LEFT + matchId + "|" + survivor);
                recordMatchResultAsHost(matchId, survivor);
            }
        }
    }

    private void handleMessageAsHost(String fromPeerId, String msg) {
        if (msg.startsWith(PREFIX_RELAY)) {
            String[] parts = msg.split("\\|", 5);
            if (parts.length < 5) return;
            String matchId = parts[2];
            String payload = parts[4];
            String targetPeerId = findOpponentFor(matchId, fromPeerId);
            if (targetPeerId == null) return;

            if (PEER_HOST.equals(targetPeerId)) {
                MatchListener ml = matchListener;
                if (ml != null && matchId.equals(activeMatchId)) {
                    ml.onMatchMessage(matchId, payload);
                }
            } else {
                sendDirectToPeer(targetPeerId, PREFIX_RELAY + matchId + "|" + fromPeerId + "|" + payload);
            }
        } else if (msg.startsWith(PREFIX_LIVE)) {
            handleLiveBroadcastAsHost(msg, fromPeerId);
        } else if (msg.startsWith(PREFIX_RESULT)) {
            String[] parts = msg.split("\\|", -1);
            if (parts.length >= 4) {
                recordMatchResultAsHost(parts[2], parts[3]);
            }
        } else if (msg.startsWith(PREFIX_RETURN)) {
            String[] parts = msg.split("\\|", -1);
            if (parts.length >= 3) {
                markPeerReturnedToBracket(parts[2]);
            }
        }
    }

    private void handleMessageAsClient(String msg) {
        if (msg.startsWith(PREFIX_WELCOME)) {
            this.localPeerId = msg.substring(PREFIX_WELCOME.length()).trim();
        } else if (msg.startsWith(PREFIX_STATE)) {
            applySerializedState(msg);
        } else if (msg.startsWith(PREFIX_LAUNCH)) {
            String[] parts = msg.split("\\|", -1);
            if (parts.length >= 5) {
                String matchId = parts[2];
                String xId = parts[3];
                String oId = parts[4];
                if (localPeerId != null && (localPeerId.equals(xId) || localPeerId.equals(oId))) {
                    triggerLocalMatchLaunch(matchId, xId, oId);
                }
            }
        } else if (msg.startsWith(PREFIX_RELAY)) {
            String[] parts = msg.split("\\|", 5);
            if (parts.length >= 5) {
                String matchId = parts[2];
                String payload = parts[4];
                MatchListener ml = matchListener;
                if (ml != null && matchId.equals(activeMatchId)) {
                    ml.onMatchMessage(matchId, payload);
                }
            }
        } else if (msg.startsWith(PREFIX_LIVE)) {
            applyLiveBoardFrame(msg);
        } else if (msg.startsWith(PREFIX_OPPONENT_LEFT)) {
            String[] parts = msg.split("\\|", -1);
            if (parts.length >= 4) {
                String matchId = parts[2];
                String winnerId = parts[3];
                MatchListener ml = matchListener;
                if (ml != null && matchId.equals(activeMatchId)) {
                    ml.onOpponentDisconnected(matchId, winnerId);
                }
            }
        } else if (msg.startsWith(PREFIX_CLOSED)) {
            String reason = decode(msg.substring(PREFIX_CLOSED.length()));
            notifyClosed(reason.isEmpty() ? "Tournament closed" : reason);
        }
    }

    // ==================== Active Match Controls ====================

    public void sendMatchMessage(String payload) {
        String matchId = activeMatchId;
        if (matchId == null || payload == null) return;

        if (isHostHub) {
            String opponentId = findOpponentFor(matchId, PEER_HOST);
            if (opponentId != null && !PEER_HOST.equals(opponentId)) {
                sendDirectToPeer(opponentId, PREFIX_RELAY + matchId + "|" + PEER_HOST + "|" + payload);
            }
        } else {
            PeerTransport t = hostTransport;
            if (t != null && hostTransportId != null) {
                t.sendToTransport(hostTransportId, PREFIX_RELAY + matchId + "|" + localPeerId + "|" + payload);
            }
        }
    }

    public void publishLiveBoard(String matchId, int[][] board, int[] winType, int turnPlayer) {
        publishLiveBoard(matchId, board, winType, turnPlayer, null, null);
    }

    public void publishLiveBoard(String matchId, int[][] board, int[] winType, int turnPlayer, String xName, String oName) {
        if (matchId == null || board == null) return;
        StringBuilder b = new StringBuilder(9);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                b.append(board[r][c]);
            }
        }
        int wt0 = (winType != null && winType.length >= 3) ? winType[0] : -1;
        int wt1 = (winType != null && winType.length >= 3) ? winType[1] : -1;
        int wt2 = (winType != null && winType.length >= 3) ? winType[2] : -1;
        String frame = PREFIX_LIVE + matchId + "|" + b + "|" + wt0 + "," + wt1 + "," + wt2 + "|" + turnPlayer
                + "|" + encode(xName != null ? xName : "")
                + "|" + encode(oName != null ? oName : "");

        if (isHostHub) {
            handleLiveBroadcastAsHost(frame, PEER_HOST);
        } else {
            PeerTransport t = hostTransport;
            if (t != null && hostTransportId != null) {
                t.sendToTransport(hostTransportId, frame);
            }
        }
    }

    public void reportMatchResult(String matchId, String winnerPeerId) {
        if (matchId == null || winnerPeerId == null || winnerPeerId.isEmpty()) return;
        if (isHostHub) {
            recordMatchResultAsHost(matchId, winnerPeerId);
        } else {
            PeerTransport t = hostTransport;
            if (t != null && hostTransportId != null) {
                t.sendToTransport(hostTransportId, PREFIX_RESULT + matchId + "|" + winnerPeerId);
            }
        }
    }

    public boolean isLocalInMatchScreen() {
        return localInMatchScreen;
    }

    public void notifyReturnedToBracket() {
        if (!localInMatchScreen && activeMatchId == null) return;
        localInMatchScreen = false;
        activeMatchId = null;
        if (isHostHub) {
            markPeerReturnedToBracket(PEER_HOST);
        } else {
            PeerTransport t = hostTransport;
            if (t != null && hostTransportId != null && localPeerId != null && !localPeerId.isEmpty()) {
                t.sendToTransport(hostTransportId, PREFIX_RETURN + localPeerId);
            }
        }
    }

    public void closeTournament(String reason) {
        if (isHostHub) {
            broadcastToClients(PREFIX_CLOSED + encode(reason != null ? reason : "Host ended the tournament"));
        }
        notifyClosed(reason != null ? reason : "Tournament closed");
    }

    private synchronized void recordMatchResultAsHost(String matchId, String winnerPeerId) {
        if (MATCH_M1.equals(matchId) && m1Winner.isEmpty()
                && (winnerPeerId.equals(m1P1) || winnerPeerId.equals(m1P2))) {
            m1Winner = winnerPeerId;
            m1Status = "DONE";
            finP1 = m1Winner;
            updateFinalsPendingStatus();
            broadcastState();
            maybeLaunchFinalsOnHost();
        } else if (MATCH_M2.equals(matchId) && m2Winner.isEmpty()
                && (winnerPeerId.equals(m2P1) || winnerPeerId.equals(m2P2))) {
            m2Winner = winnerPeerId;
            m2Status = "DONE";
            finP2 = m2Winner;
            updateFinalsPendingStatus();
            broadcastState();
            maybeLaunchFinalsOnHost();
        } else if (MATCH_FINALS.equals(matchId) && finWinner.isEmpty()
                && (winnerPeerId.equals(finP1) || winnerPeerId.equals(finP2))) {
            finWinner = winnerPeerId;
            finStatus = "DONE";
            crownChampion(winnerPeerId);
        }
    }

    private void updateFinalsPendingStatus() {
        if (!m1Winner.isEmpty() && !m2Winner.isEmpty() && finWinner.isEmpty()) {
            finP1 = m1Winner;
            finP2 = m2Winner;
            finStatus = "READY";
        } else if ((!m1Winner.isEmpty() || !m2Winner.isEmpty()) && finWinner.isEmpty()) {
            finStatus = "WAITING";
        }
    }

    private synchronized void markPeerReturnedToBracket(String peerId) {
        PeerChannel ch = hostPeersByPeerId.get(peerId);
        if (ch != null) {
            ch.inMatchScreen = false;
        }
        maybeLaunchFinalsOnHost();
    }

    private synchronized void maybeLaunchFinalsOnHost() {
        if (phase != Phase.SEMIFINALS) return;
        if (m1Winner.isEmpty() || m2Winner.isEmpty()) return;
        if (launchedMatches.contains(MATCH_FINALS)) return;

        PeerChannel ch1 = hostPeersByPeerId.get(m1Winner);
        PeerChannel ch2 = hostPeersByPeerId.get(m2Winner);
        boolean ch1Ok = ch1 != null && ch1.connected;
        boolean ch2Ok = ch2 != null && ch2.connected;
        if (!ch1Ok && !ch2Ok) {
            closeTournament("Finalists disconnected");
            return;
        }
        if (!ch1Ok) {
            crownChampion(m2Winner);
            return;
        }
        if (!ch2Ok) {
            crownChampion(m1Winner);
            return;
        }

        // Wait until both finalists have returned from their semifinal Gamedisplay screen!
        if (ch1.inMatchScreen || ch2.inMatchScreen) return;

        phase = Phase.FINALS;
        finP1 = m1Winner;
        finP2 = m2Winner;
        finStatus = "LIVE";
        broadcastState();
        launchMatchIfReady(MATCH_FINALS, finP1, finP2);
    }

    private synchronized void crownChampion(String winnerPeerId) {
        phase = Phase.COMPLETED;
        finWinner = winnerPeerId;
        finStatus = "DONE";
        championId = winnerPeerId;
        championName = getPlayerName(winnerPeerId);
        broadcastState();
    }

    private void launchMatchIfReady(String matchId, String xId, String oId) {
        if (launchedMatches.contains(matchId)) return;
        launchedMatches.add(matchId);

        PeerChannel chX = hostPeersByPeerId.get(xId);
        PeerChannel chO = hostPeersByPeerId.get(oId);
        if (chX != null) chX.inMatchScreen = true;
        if (chO != null) chO.inMatchScreen = true;

        String frame = PREFIX_LAUNCH + matchId + "|" + xId + "|" + oId;
        broadcastToClients(frame);
        if (PEER_HOST.equals(xId) || PEER_HOST.equals(oId)) {
            triggerLocalMatchLaunch(matchId, xId, oId);
        }
    }

    private void triggerLocalMatchLaunch(String matchId, String xId, String oId) {
        activeMatchId = matchId;
        activeMatchXId = xId;
        activeMatchOId = oId;
        localInMatchScreen = true;

        BracketListener bl = bracketListener;
        if (bl != null) {
            bl.onLaunchMatch(matchId, xId, oId, getPlayerName(xId), getPlayerName(oId));
        }
    }

    private void handleLiveBroadcastAsHost(String frame, String senderPeerId) {
        applyLiveBoardFrame(frame);
        String[] parts = frame.split("\\|", -1);
        String matchId = parts.length >= 3 ? parts[2] : "";
        for (PeerChannel ch : hostPeersByPeerId.values()) {
            if (!PEER_HOST.equals(ch.peerId) && ch.connected && !ch.peerId.equals(senderPeerId)) {
                sendDirectToPeer(ch.peerId, frame);
            }
        }
        // Keep sender info unused beyond avoiding echo; non-match spectators render it.
        if (matchId.isEmpty()) return;
    }

    private void applyLiveBoardFrame(String frame) {
        String[] parts = frame.split("\\|", -1);
        if (parts.length < 6) return;
        String matchId = parts[2];
        String boardDigits = parts[3];
        String winTypeStr = parts[4];
        if (boardDigits.length() != 9) return;

        int[][] board = new int[3][3];
        for (int i = 0; i < 9; i++) {
            char ch = boardDigits.charAt(i);
            board[i / 3][i % 3] = (ch == '1' || ch == '2') ? (ch - '0') : 0;
        }

        int[] winType = new int[]{-1, -1, -1};
        String[] wtParts = winTypeStr.split(",");
        if (wtParts.length == 3) {
            try {
                winType[0] = Integer.parseInt(wtParts[0]);
                winType[1] = Integer.parseInt(wtParts[1]);
                winType[2] = Integer.parseInt(wtParts[2]);
            } catch (NumberFormatException ignored) {}
        }

        int turnPlayer = 1;
        try {
            turnPlayer = Integer.parseInt(parts[5]);
        } catch (NumberFormatException ignored) {}

        String customX = parts.length >= 7 ? decode(parts[6]) : "";
        String customO = parts.length >= 8 ? decode(parts[7]) : "";
        String p1Name = !customX.isEmpty() ? customX : getMatchPlayerName(matchId, true);
        String p2Name = !customO.isEmpty() ? customO : getMatchPlayerName(matchId, false);
        LiveBoardState state = new LiveBoardState(matchId, p1Name, p2Name, board, winType, turnPlayer);
        liveBoards.put(matchId, state);

        BracketListener bl = bracketListener;
        if (bl != null) {
            bl.onLiveBoardUpdated(state);
        }
    }

    private String getMatchPlayerName(String matchId, boolean first) {
        if (MATCH_M1.equals(matchId)) return getPlayerName(first ? m1P1 : m1P2);
        if (MATCH_M2.equals(matchId)) return getPlayerName(first ? m2P1 : m2P2);
        if (MATCH_FINALS.equals(matchId)) return getPlayerName(first ? finP1 : finP2);
        return first ? "Player 1" : "Player 2";
    }

    private String findOpponentFor(String matchId, String peerId) {
        if (MATCH_M1.equals(matchId)) {
            if (peerId.equals(m1P1)) return m1P2;
            if (peerId.equals(m1P2)) return m1P1;
        } else if (MATCH_M2.equals(matchId)) {
            if (peerId.equals(m2P1)) return m2P2;
            if (peerId.equals(m2P2)) return m2P1;
        } else if (MATCH_FINALS.equals(matchId)) {
            if (peerId.equals(finP1)) return finP2;
            if (peerId.equals(finP2)) return finP1;
        }
        return null;
    }

    private boolean isPeerConnected(String peerId) {
        if (peerId == null || peerId.isEmpty() || PEER_BYE.equals(peerId)) return false;
        PeerChannel ch = hostPeersByPeerId.get(peerId);
        return ch != null && ch.connected;
    }

    private void broadcastState() {
        String serialized = serializeState();
        broadcastToClients(serialized);
        BracketListener bl = bracketListener;
        if (bl != null) {
            bl.onStateUpdated(getSnapshot());
        }
    }

    private void broadcastToClients(String message) {
        List<PeerChannel> snapshot;
        synchronized (hostPeersByPeerId) {
            snapshot = new ArrayList<>(hostPeersByPeerId.values());
        }
        for (PeerChannel ch : snapshot) {
            if (!PEER_HOST.equals(ch.peerId) && ch.connected && ch.transport != null) {
                ch.transport.sendToTransport(ch.transportId, message);
            }
        }
    }

    private void sendDirectToPeer(String peerId, String message) {
        PeerChannel ch = hostPeersByPeerId.get(peerId);
        if (ch != null && ch.connected && ch.transport != null) {
            ch.transport.sendToTransport(ch.transportId, message);
        }
    }

    private void notifyClosed(String reason) {
        BracketListener bl = bracketListener;
        if (bl != null) bl.onTournamentClosed(reason);
        MatchListener ml = matchListener;
        if (ml != null) ml.onTournamentClosed(reason);
    }

    // ==================== Serialization & Snapshot ====================

    public String serializeState() {
        StringBuilder slotsSb = new StringBuilder();
        synchronized (this) {
            for (int i = 0; i < 4; i++) {
                if (i > 0) slotsSb.append(';');
                if (i < playerSlots.size()) {
                    PlayerSlot s = playerSlots.get(i);
                    slotsSb.append(s.peerId).append(':')
                            .append(s.connected ? '1' : '0').append(':')
                            .append(encode(s.name));
                } else {
                    slotsSb.append("P").append(i + 1).append(":0:").append(encode("Waiting for player..."));
                }
            }
            return PREFIX_STATE
                    + phase.name() + "|"
                    + slotsSb + "|"
                    + m1P1 + "," + m1P2 + "," + m1Winner + "," + encode(m1Status) + "|"
                    + m2P1 + "," + m2P2 + "," + m2Winner + "," + encode(m2Status) + "|"
                    + finP1 + "," + finP2 + "," + finWinner + "," + encode(finStatus) + "|"
                    + championId + "|"
                    + encode(championName);
        }
    }

    private synchronized void applySerializedState(String frame) {
        String[] parts = frame.split("\\|", -1);
        if (parts.length < 9) return;
        try {
            phase = Phase.valueOf(parts[2]);
        } catch (Exception e) {
            return;
        }

        playerSlots.clear();
        String[] slotItems = parts[3].split(";", -1);
        for (String item : slotItems) {
            String[] fields = item.split(":", 3);
            if (fields.length == 3) {
                playerSlots.add(new PlayerSlot(fields[0], decode(fields[2]), "1".equals(fields[1])));
            }
        }

        String[] m1Parts = parts[4].split(",", -1);
        if (m1Parts.length >= 4) {
            m1P1 = m1Parts[0];
            m1P2 = m1Parts[1];
            m1Winner = m1Parts[2];
            m1Status = decode(m1Parts[3]);
        }
        String[] m2Parts = parts[5].split(",", -1);
        if (m2Parts.length >= 4) {
            m2P1 = m2Parts[0];
            m2P2 = m2Parts[1];
            m2Winner = m2Parts[2];
            m2Status = decode(m2Parts[3]);
        }
        String[] fParts = parts[6].split(",", -1);
        if (fParts.length >= 4) {
            finP1 = fParts[0];
            finP2 = fParts[1];
            finWinner = fParts[2];
            finStatus = decode(fParts[3]);
        }
        championId = parts[7];
        championName = decode(parts[8]);

        BracketListener bl = bracketListener;
        if (bl != null) {
            bl.onStateUpdated(getSnapshot());
        }
    }

    public synchronized TournamentSnapshot getSnapshot() {
        List<PlayerSlot> copy = new ArrayList<>(playerSlots);
        MatchBracketInfo m1Info = new MatchBracketInfo(
                MATCH_M1, m1P1, resolveSlotLabel(m1P1, "Slot 1"),
                m1P2, resolveSlotLabel(m1P2, "Slot 2"), m1Winner, m1Status);
        MatchBracketInfo m2Info = new MatchBracketInfo(
                MATCH_M2, m2P1, resolveSlotLabel(m2P1, "Slot 3"),
                m2P2, PEER_BYE.equals(m2P2) ? "BYE" : resolveSlotLabel(m2P2, "Slot 4"), m2Winner, m2Status);
        MatchBracketInfo fInfo = new MatchBracketInfo(
                MATCH_FINALS,
                finP1, finP1.isEmpty() ? "Winner M1" : getPlayerName(finP1),
                finP2, finP2.isEmpty() ? "Winner M2" : getPlayerName(finP2),
                finWinner, finStatus);
        return new TournamentSnapshot(phase, copy, m1Info, m2Info, fInfo, championId, championName);
    }

    public LiveBoardState getPreferredLiveBoardForLocalPlayer() {
        if (localInMatchScreen) return null;
        if (phase == Phase.FINALS && liveBoards.containsKey(MATCH_FINALS)) {
            return liveBoards.get(MATCH_FINALS);
        }
        if (phase == Phase.SEMIFINALS) {
            if (m1Winner.isEmpty() && liveBoards.containsKey(MATCH_M1)) {
                return liveBoards.get(MATCH_M1);
            }
            if (m2Winner.isEmpty() && !PEER_BYE.equals(m2P2) && liveBoards.containsKey(MATCH_M2)) {
                return liveBoards.get(MATCH_M2);
            }
        }
        for (LiveBoardState state : liveBoards.values()) {
            return state;
        }
        return null;
    }

    public synchronized String getPlayerName(String peerId) {
        if (peerId == null || peerId.isEmpty()) return "TBD";
        if (PEER_BYE.equals(peerId)) return "BYE";
        for (PlayerSlot s : playerSlots) {
            if (peerId.equals(s.peerId)) return s.name;
        }
        PeerChannel ch = hostPeersByPeerId.get(peerId);
        return ch != null ? ch.name : peerId;
    }

    private String resolveSlotLabel(String peerId, String fallback) {
        if (peerId == null || peerId.isEmpty()) return fallback;
        return getPlayerName(peerId);
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception e) {
            return value == null ? "" : value.replace("|", "_").replace(";", "_").replace(":", "_");
        }
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value == null ? "" : value, "UTF-8");
        } catch (Exception e) {
            return value == null ? "" : value;
        }
    }

    private static String sanitize(String value, String fallback) {
        if (value == null) return fallback;
        String trimmed = value.replace("\n", " ").replace("\r", " ").trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }
}
