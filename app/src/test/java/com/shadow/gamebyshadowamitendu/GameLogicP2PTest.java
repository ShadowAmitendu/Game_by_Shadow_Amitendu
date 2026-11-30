package com.shadow.gamebyshadowamitendu;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class GameLogicP2PTest {

    @Test
    public void hostAndClientTurnsStaySynchronized() {
        GameLogic host = new GameLogic();
        host.setP2P(true, true);
        GameLogic client = new GameLogic();
        client.setP2P(true, false);

        assertTrue(host.isMyTurn());
        assertFalse(client.isMyTurn());

        // Client cannot move before host moves
        assertFalse(client.updateGameBoard(1, 1));
        assertEquals(0, client.getStepCount());

        // Host plays (1,1) as X (1)
        assertTrue(host.updateGameBoard(1, 1));
        assertFalse(host.isMyTurn());
        assertFalse(host.updateGameBoard(1, 2)); // Host cannot double-move
        assertEquals(1, host.getGameBoard()[0][0]);
        assertEquals(2, host.getPlayer());
        assertEquals(1, host.getStepCount());

        // Client receives host move
        assertTrue(client.updatePeerBoard(1, 1));
        assertTrue(client.isMyTurn());
        assertEquals(1, client.getGameBoard()[0][0]);
        assertEquals(2, client.getPlayer());
        assertEquals(1, client.getStepCount());

        // Client plays (2,2) as O (2)
        assertTrue(client.updateGameBoard(2, 2));
        assertFalse(client.isMyTurn());
        assertEquals(2, client.getGameBoard()[1][1]);
        assertEquals(1, client.getPlayer());
        assertEquals(2, client.getStepCount());

        // Host receives client move
        assertTrue(host.updatePeerBoard(2, 2));
        assertTrue(host.isMyTurn());
        assertEquals(2, host.getGameBoard()[1][1]);
        assertEquals(1, host.getPlayer());
        assertEquals(2, host.getStepCount());
    }

    @Test
    public void updatePeerBoardRejectsInvalidMovesAndPostGameMoves() {
        GameLogic client = new GameLogic();
        client.setP2P(true, false);

        // Out of bounds
        assertFalse(client.updatePeerBoard(0, 1));
        assertFalse(client.updatePeerBoard(4, 2));
        assertFalse(client.updatePeerBoard(2, 0));

        // Valid peer move
        assertTrue(client.updatePeerBoard(1, 1));
        // Duplicate peer move while myTurn == true must be rejected
        assertFalse(client.updatePeerBoard(1, 2));

        // Client plays (2,1)
        assertTrue(client.updateGameBoard(2, 1));
        // Peer cannot overwrite occupied (1,1)
        assertFalse(client.updatePeerBoard(1, 1));

        // Play remaining moves for host (X) to win row 1: (1,2) and (1,3)
        assertTrue(client.updatePeerBoard(1, 2));
        assertTrue(client.updateGameBoard(2, 2));
        assertTrue(client.updatePeerBoard(1, 3));
        assertTrue(client.winnerCheck());
        assertTrue(client.isGameOver());
        assertFalse(client.isMyTurn());

        // No further moves allowed after game over
        assertFalse(client.updateGameBoard(3, 3));
        assertFalse(client.updatePeerBoard(3, 3));
    }

    @Test
    public void timeoutWinLocksBoardAndResetRestoresInitialTurn() {
        GameLogic host = new GameLogic();
        host.setP2P(true, true);
        AtomicInteger winnerCallback = new AtomicInteger(-1);
        host.setGameListener(new GameLogic.GameListener() {
            @Override
            public void onWinnerFound(int marker) {
                winnerCallback.set(marker);
            }

            @Override
            public void onMoveMade(int row, int col) {}

            @Override
            public void onHeartsUpdated(int hearts) {}
        });

        host.forceTimeoutWin(2);
        assertEquals(2, winnerCallback.get());
        assertTrue(host.isGameOver());
        assertFalse(host.isMyTurn());
        assertFalse(host.updateGameBoard(1, 1));

        host.resetGame();
        host.resetSteps();
        assertFalse(host.isGameOver());
        assertTrue(host.isMyTurn());
        assertEquals(1, host.getPlayer());
        assertEquals(0, host.getStepCount());
    }

    @Test
    public void coinTossRoleConfigurationSupportsOStartingFirstAndSwappedMarkers() {
        // Suppose Client won toss, chose O (2) and chose to start first (startingMarker = 2)
        GameLogic host = new GameLogic();
        host.setP2P(true, true);
        host.configureMatchRoles(1, 2); // Host is X (1), O (2) starts first

        GameLogic client = new GameLogic();
        client.setP2P(true, false);
        client.configureMatchRoles(2, 2); // Client is O (2), O (2) starts first

        assertFalse(host.isMyTurn());
        assertTrue(client.isMyTurn());
        assertEquals(2, host.getPlayer());
        assertEquals(2, client.getPlayer());

        // Client places O (2) first
        assertTrue(client.updateGameBoard(2, 2));
        assertEquals(2, client.getGameBoard()[1][1]);
        assertFalse(client.isMyTurn());
        assertEquals(1, client.getPlayer());

        // Host receives O (2), now it's Host's turn to place X (1)
        assertTrue(host.updatePeerBoard(2, 2));
        assertEquals(2, host.getGameBoard()[1][1]);
        assertTrue(host.isMyTurn());
        assertEquals(1, host.getPlayer());

        assertTrue(host.updateGameBoard(1, 1));
        assertEquals(1, host.getGameBoard()[0][0]);

        // Reset preserves coin-toss startingMarker
        client.resetGame();
        assertEquals(2, client.getPlayer());
        assertTrue(client.isMyTurn());
    }

    @Test
    public void singlePlayerSupportsBotAsXStartingFirst() {
        GameLogic sp = new GameLogic();
        sp.setSinglePlayer(true);
        sp.setDifficulty(2);
        sp.configureMatchRoles(2, 1); // Human is O (2), Bot is X (1) and starts first

        assertEquals(2, sp.getLocalMarker());
        assertEquals(1, sp.getAiMarker());
        assertEquals(1, sp.getPlayer());

        int[] botOpening = sp.getBestMove(null);
        assertNotNull(botOpening);
        assertTrue(sp.updateGameBoard(botOpening[0] + 1, botOpening[1] + 1));
        assertEquals(1, sp.getGameBoard()[botOpening[0]][botOpening[1]]);
        assertEquals(2, sp.getPlayer());
    }
}
