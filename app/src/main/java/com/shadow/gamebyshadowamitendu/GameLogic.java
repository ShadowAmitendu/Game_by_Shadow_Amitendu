package com.shadow.gamebyshadowamitendu;

import android.annotation.SuppressLint;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Random;

public class GameLogic {
    private final int[][] gameBoard;
    private String[] playerNames = {"Player 1", "Player 2"};
    private int[] winType = {-1, -1, -1};
    private Button playAgainBTN;
    private Button homeBTN;
    private TextView playerTurn;
    private TextView scoreDisplay;
    private int player = 1;
    private int localMarker = 1;
    private int aiMarker = 2;
    private int startingMarker = 1;
    private int score1 = 0;
    private int score2 = 0;
    private boolean isSinglePlayer = false;
    private boolean isP2P = false;
    private boolean isHost = false;
    private boolean myTurn = true;
    private boolean forceGameEnded = false;

    // Advanced Features
    private int hearts = 5;
    private int stepCount = 0;
    private int difficulty = 1; // 0: Easy, 1: Medium, 2: Hard

    public interface GameListener {
        void onWinnerFound(int marker);
        void onMoveMade(int row, int col);
        void onHeartsUpdated(int hearts);
    }

    private GameListener gameListener;

    public GameLogic() {
        gameBoard = new int[3][3];
        resetBoard();
    }

    private void resetBoard() {
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                gameBoard[r][c] = 0;
            }
        }
    }

    @SuppressLint("SetTextI18n")
    public boolean updateGameBoard(int row, int col) {
        if (row < 1 || row > 3 || col < 1 || col > 3) {
            throw new IllegalArgumentException("Row and Column must be between 1 and 3");
        }
        if (isGameOver()) {
            return false;
        }

        if (gameBoard[row - 1][col - 1] == 0) {
            // Check if it's currently our turn in P2P mode
            if (isP2P && !myTurn) return false;

            // Place local marker
            gameBoard[row - 1][col - 1] = player;
            stepCount++;

            // Notify listener (send move if P2P)
            if (gameListener != null) {
                gameListener.onMoveMade(row, col);
            }

            // Centralized turn advancement
            advanceTurn();

            // In P2P mode, my turn ends here
            if (isP2P) {
                myTurn = false;
            }

            return true;
        } else {
            return false;
        }
    }

    // Validated P2P move receiving
    public boolean updatePeerBoard(int row, int col) {
        if (row < 1 || row > 3 || col < 1 || col > 3) return false;
        if (!isP2P || myTurn || isGameOver()) return false;
        if (gameBoard[row - 1][col - 1] != 0) return false;

        // Place the peer's marker (which is the current turn's player)
        gameBoard[row - 1][col - 1] = player;
        stepCount++;

        // Advance turn locally to match
        advanceTurn();

        myTurn = true; // Now it's the local player's turn
        return true;
    }

    public void forceTimeoutWin(int winnerMarker) {
        if (isGameOver()) return;
        forceGameEnded = true;
        myTurn = false;
        if (winnerMarker == 1) score1++;
        else if (winnerMarker == 2) score2++;
        updateScoreDisplay();
        if (gameListener != null) {
            gameListener.onWinnerFound(winnerMarker);
        }
    }

    public void lockBoard() {
        forceGameEnded = true;
        myTurn = false;
    }

    public void advanceTurn() {
        player = (player == 1 ? 2 : 1);
        updateTurnDisplay();
    }

    public void updateTurnDisplay() {
        if (playerTurn != null) {
            playerTurn.setText(String.format(playerTurn.getContext().getString(R.string.player_turn), playerNames[player - 1]));
        }
    }

    public boolean winnerCheck() {
        boolean isWinner = false;

        // Check rows
        for (int r = 0; r < 3; r++) {
            if (gameBoard[r][0] == gameBoard[r][1] && gameBoard[r][0] == gameBoard[r][2] && gameBoard[r][0] != 0) {
                winType = new int[]{r, 0, 1};
                isWinner = true;
                break;
            }
        }

        // Check columns
        if (!isWinner) {
            for (int c = 0; c < 3; c++) {
                if (gameBoard[0][c] == gameBoard[1][c] && gameBoard[0][c] == gameBoard[2][c] && gameBoard[0][c] != 0) {
                    winType = new int[]{0, c, 2};
                    isWinner = true;
                    break;
                }
            }
        }

        // Check diagonals
        if (!isWinner) {
            if (gameBoard[0][0] == gameBoard[1][1] && gameBoard[0][0] == gameBoard[2][2] && gameBoard[0][0] != 0) {
                winType = new int[]{0, 2, 3};
                isWinner = true;
            } else if (gameBoard[2][0] == gameBoard[1][1] && gameBoard[2][0] == gameBoard[0][2] && gameBoard[2][0] != 0) {
                winType = new int[]{2, 2, 4};
                isWinner = true;
            }
        }

        if (isWinner) {
            int marker = 0;
            if (winType[2] == 1) marker = gameBoard[winType[0]][0];
            else if (winType[2] == 2) marker = gameBoard[0][winType[1]];
            else if (winType[2] == 3) marker = gameBoard[0][0];
            else if (winType[2] == 4) marker = gameBoard[2][0];

            if (marker == 1) score1++;
            else score2++;
            updateScoreDisplay();

            if (isP2P) {
                myTurn = false;
            }
            if (gameListener != null) {
                gameListener.onWinnerFound(marker);
            }
            return true;
        }

        // Check if board is full (Tie)
        if (isBoardFull()) {
            winType = new int[]{-1, -1, -1};
            if (isP2P) {
                myTurn = false;
            }
            if (gameListener != null) {
                gameListener.onWinnerFound(0); // 0 for Tie
            }
            return true;
        }

        return false;
    }

    public void setP2P(boolean p2p, boolean host) {
        isP2P = p2p;
        isHost = host;
        localMarker = host ? 1 : 2;
        aiMarker = (localMarker == 1) ? 2 : 1;
        startingMarker = 1;
        player = startingMarker;
        if (isP2P) {
            myTurn = (startingMarker == localMarker);
        } else {
            myTurn = true; // Always true for same-device multiplayer
        }
        updateTurnDisplay();
    }

    public void configureMatchRoles(int localMarker, int startingMarker) {
        this.localMarker = (localMarker == 2) ? 2 : 1;
        this.aiMarker = (this.localMarker == 1) ? 2 : 1;
        this.startingMarker = (startingMarker == 2) ? 2 : 1;
        this.player = this.startingMarker;
        if (isP2P) {
            this.myTurn = (this.startingMarker == this.localMarker);
        } else {
            this.myTurn = true;
        }
        updateTurnDisplay();
    }

    public int getLocalMarker() {
        return localMarker;
    }

    public int getAiMarker() {
        return aiMarker;
    }

    public int getStartingMarker() {
        return startingMarker;
    }

    public void setMyTurn(boolean myTurn) {
        this.myTurn = myTurn;
    }

    public boolean isMyTurn() {
        return myTurn;
    }

    private void updateScoreDisplay() {
        if (scoreDisplay != null) {
            scoreDisplay.setText(String.format(scoreDisplay.getContext().getString(R.string.score_display),
                    playerNames[0], score1, playerNames[1], score2));
        }
    }

    public int[] getBestMove() {
        return getBestMove(playerTurn != null ? playerTurn.getContext() : null);
    }

    public int[] getBestMove(android.content.Context context) {
        Random random = new Random();
        int chance = random.nextInt(100);

        double baseSmartProb;
        if (difficulty == 0) {
            baseSmartProb = 0.10; // Easy
        } else if (difficulty == 2) {
            baseSmartProb = 0.85; // Hard
        } else {
            baseSmartProb = 0.50; // Medium
        }

        // Apply ML Dynamic Retention Adjustment in background
        if (context != null) {
            BotMlEngine mlEngine = new BotMlEngine(context);
            int lossStreak = mlEngine.getLossStreak();
            int winStreak = mlEngine.getWinStreak();

            if (lossStreak >= 2) {
                baseSmartProb -= 0.25; // Ease up to give player a satisfying comeback win
            } else if (winStreak >= 2) {
                baseSmartProb += 0.15; // Increase challenge
            }
        }

        baseSmartProb = Math.max(0.05, Math.min(0.95, baseSmartProb));

        if (chance >= (baseSmartProb * 100)) {
            return getRandomMove();
        }
        return getMinimaxMove();
    }

    private int[] getRandomMove() {
        ArrayList<int[]> availableMoves = new ArrayList<>();
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                if (gameBoard[r][c] == 0) availableMoves.add(new int[]{r, c});
            }
        }
        if (availableMoves.isEmpty()) return null;
        return availableMoves.get(new Random().nextInt(availableMoves.size()));
    }

    private int[] getMinimaxMove() {
        int bestScore = Integer.MIN_VALUE;
        int[] move = new int[]{-1, -1};

        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                if (gameBoard[r][c] == 0) {
                    gameBoard[r][c] = aiMarker;
                    int score = minimax(gameBoard, 0, false);
                    gameBoard[r][c] = 0;
                    if (score > bestScore) {
                        bestScore = score;
                        move = new int[]{r, c};
                    }
                }
            }
        }
        return move[0] == -1 ? getRandomMove() : move;
    }

    private int minimax(int[][] board, int depth, boolean isMaximizing) {
        int result = checkMiniWinner();
        if (result != -1) {
            return result == aiMarker ? 10 - depth : depth - 10;
        }
        if (isBoardFull()) return 0;

        if (isMaximizing) {
            int bestScore = Integer.MIN_VALUE;
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    if (board[r][c] == 0) {
                        board[r][c] = aiMarker;
                        int score = minimax(board, depth + 1, false);
                        board[r][c] = 0;
                        bestScore = Math.max(score, bestScore);
                    }
                }
            }
            return bestScore;
        } else {
            int bestScore = Integer.MAX_VALUE;
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    if (board[r][c] == 0) {
                        board[r][c] = localMarker;
                        int score = minimax(board, depth + 1, true);
                        board[r][c] = 0;
                        bestScore = Math.min(score, bestScore);
                    }
                }
            }
            return bestScore;
        }
    }

    private int checkMiniWinner() {
        // Rows
        for (int i = 0; i < 3; i++)
            if (gameBoard[i][0] == gameBoard[i][1] && gameBoard[i][0] == gameBoard[i][2] && gameBoard[i][0] != 0)
                return gameBoard[i][0];
        // Cols
        for (int i = 0; i < 3; i++)
            if (gameBoard[0][i] == gameBoard[1][i] && gameBoard[0][i] == gameBoard[2][i] && gameBoard[0][i] != 0)
                return gameBoard[0][i];
        // Diagonals
        if (gameBoard[0][0] == gameBoard[1][1] && gameBoard[0][0] == gameBoard[2][2] && gameBoard[0][0] != 0)
            return gameBoard[0][0];
        if (gameBoard[2][0] == gameBoard[1][1] && gameBoard[2][0] == gameBoard[0][2] && gameBoard[2][0] != 0)
            return gameBoard[2][0];
        return -1;
    }

    private boolean isBoardFull() {
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++)
                if (gameBoard[r][c] == 0) return false;
        return true;
    }

    public void setDifficulty(int difficulty) {
        this.difficulty = difficulty;
    }

    public int getHearts() { return hearts; }
    public void loseHeart() { 
        hearts--; 
        if (gameListener != null) gameListener.onHeartsUpdated(hearts);
    }
    public void resetHearts() { hearts = 5; }

    public int getStepCount() { return stepCount; }
    public void resetSteps() { stepCount = 0; }

    public void resetGame() {
        resetBoard();
        player = startingMarker;
        winType = new int[]{-1, -1, -1};
        forceGameEnded = false;
        myTurn = isP2P ? (startingMarker == localMarker) : true;

        if (playAgainBTN != null) playAgainBTN.setVisibility(View.GONE);
        if (homeBTN != null) homeBTN.setVisibility(View.GONE);
        updateTurnDisplay();
    }

    public void setGameListener(GameListener gameListener) {
        this.gameListener = gameListener;
    }

    public void setPlayAgainBTN(Button playAgainBTN) {
        this.playAgainBTN = playAgainBTN;
    }

    public void setHomeBTN(Button homeBTN) {
        this.homeBTN = homeBTN;
    }

    public void setPlayerTurn(TextView playerTurn) {
        this.playerTurn = playerTurn;
    }

    public void setScoreDisplay(TextView scoreDisplay) {
        this.scoreDisplay = scoreDisplay;
        updateScoreDisplay();
    }

    public void setPlayerNames(String[] playerNames) {
        this.playerNames = playerNames;
        updateScoreDisplay();
    }

    public void setSinglePlayer(boolean singlePlayer) {
        isSinglePlayer = singlePlayer;
    }

    public boolean isSinglePlayer() {
        return isSinglePlayer;
    }

    public boolean isP2P() {
        return isP2P;
    }

    public boolean isGameOver() {
        if (forceGameEnded) return true;
        if (getWinType()[2] != -1) return true;
        return isBoardFull();
    }

    public int[][] getGameBoard() {
        return gameBoard;
    }

    public void setPlayer(int player) {
        this.player = player;
    }

    public int getPlayer() {
        return player;
    }

    public int[] getWinType() {
        return winType;
    }
}