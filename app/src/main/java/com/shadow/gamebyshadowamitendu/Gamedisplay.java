package com.shadow.gamebyshadowamitendu;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Arrays;
import java.util.Locale;

import nl.dionsegijn.konfetti.core.Party;
import nl.dionsegijn.konfetti.core.PartyFactory;
import nl.dionsegijn.konfetti.core.emitter.Emitter;
import nl.dionsegijn.konfetti.core.emitter.EmitterConfig;
import nl.dionsegijn.konfetti.core.models.Shape;
import nl.dionsegijn.konfetti.xml.KonfettiView;

public class Gamedisplay extends AppCompatActivity {

    private TicTacToeBoard ticTacToeBoard;
    private KonfettiView konfettiView;
    private View winOverlay;
    private TextView winTxt;
    private NearbyManager nearbyManager;
    private SocketP2PManager socketP2PManager;
    private HapticManager haptics;
    private String[] playerNames;

    private TextView timerTxt, stepsTxt, pingTxt;
    private LinearLayout heartsLayout;
    private CountDownTimer gameTimer;
    private boolean isGameOver = false;
    private boolean isHost = false;
    private int currentHearts = 5;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        try {
            setContentView(R.layout.game_display);

            View root = findViewById(R.id.gameDisplayRoot);
            if (root != null) {
                ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                    Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                    v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                    return insets;
                });
            }

            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    if (!isGameOver) {
                        new com.google.android.material.dialog.MaterialAlertDialogBuilder(Gamedisplay.this)
                                .setTitle("Quit Game?")
                                .setMessage("Are you sure you want to quit the current match?")
                                .setPositiveButton("Quit", (dialog, which) -> quitGame())
                                .setNegativeButton("Keep Playing", null)
                                .show();
                    } else {
                        quitGame();
                    }
                }
            });

            haptics = new HapticManager(this);
            ticTacToeBoard = findViewById(R.id.ticTacToeBoard);
            konfettiView = findViewById(R.id.konfettiView);
            winOverlay = findViewById(R.id.winOverlay);
            winTxt = findViewById(R.id.winTxt);
            timerTxt = findViewById(R.id.timerTxt);
            stepsTxt = findViewById(R.id.stepsTxt);
            pingTxt = findViewById(R.id.pingTxt);
            heartsLayout = findViewById(R.id.heartsLayout);

            Button playAgainBTN = findViewById(R.id.play_Again);
            Button homeBTN = findViewById(R.id.home_btn);
            TextView playersTurn = findViewById(R.id.playerDisplay);
            TextView scoreDisplay = findViewById(R.id.scoreDisplay);

            if (playAgainBTN != null) playAgainBTN.setVisibility(View.GONE);
            if (homeBTN != null) homeBTN.setVisibility(View.GONE);

            Intent intent = getIntent();
            boolean isSinglePlayer = intent != null && intent.getBooleanExtra("Single_Player", false);
            boolean isP2P = intent != null && intent.getBooleanExtra("P2P_Mode", false);
            isHost = intent != null && intent.getBooleanExtra("Is_Host", false);

            if (ticTacToeBoard != null) {
                ticTacToeBoard.getGame().setSinglePlayer(isSinglePlayer);
                ticTacToeBoard.getGame().setP2P(isP2P, isHost);

                if (intent != null && intent.getBooleanExtra("Speed_Run", false)) {
                    int randomDiff = new java.util.Random().nextInt(3);
                    ticTacToeBoard.getGame().setDifficulty(randomDiff);
                } else {
                    int savedDiff = getSharedPreferences("GameSettings", MODE_PRIVATE).getInt("Difficulty", 1);
                    ticTacToeBoard.getGame().setDifficulty(savedDiff);
                }
            }

            playerNames = (intent != null) ? intent.getStringArrayExtra("Player_Names") : null;
            String savedPlayerName = getSharedPreferences("GameSettings", MODE_PRIVATE).getString("Player1_Name", "YOU");

            if (isSinglePlayer) {
                playerNames = new String[]{savedPlayerName + " (X)", "BOT (O)"};
                updateHeartsUI(5);
            } else if (isP2P) {
                playerNames = new String[]{savedPlayerName + " (X)", "PEER (O)"};
                socketP2PManager = GameConnection.getSocketInstance();
                if (socketP2PManager != null) {
                    setupSocketListener();
                    if (pingTxt != null) pingTxt.setVisibility(View.VISIBLE);
                } else {
                    nearbyManager = GameConnection.getNearbyInstance();
                    if (nearbyManager != null) {
                        setupNearbyListener();
                        if (pingTxt != null) pingTxt.setVisibility(View.VISIBLE);
                    }
                }
            } else {
                if (playerNames == null || playerNames.length < 2) {
                    playerNames = new String[]{savedPlayerName + " (X)", "PLAYER 2 (O)"};
                } else {
                    String p1 = (playerNames[0] == null || playerNames[0].trim().isEmpty()) ? savedPlayerName : playerNames[0];
                    String p2 = (playerNames[1] == null || playerNames[1].trim().isEmpty()) ? "PLAYER 2" : playerNames[1];
                    playerNames = new String[]{p1 + " (X)", p2 + " (O)"};
                }
            }

            if (playersTurn != null && playerNames != null && playerNames.length > 0) {
                playersTurn.setText(getString(R.string.player_turn, playerNames[0]));
            }

            if (ticTacToeBoard != null && playerNames != null) {
                ticTacToeBoard.setUpGame(playAgainBTN, homeBTN, playersTurn, playerNames);
                ticTacToeBoard.getGame().setScoreDisplay(scoreDisplay);

                ticTacToeBoard.getGame().setGameListener(new GameLogic.GameListener() {
                    @Override
                    public void onWinnerFound(int marker) {
                        isGameOver = true;
                        if (gameTimer != null) gameTimer.cancel();

                        boolean iWon = false;
                        String winnerName;
                        String resultStr;

                        if (marker == 0) { // Tie
                            winnerName = "DRAW";
                            resultStr = "TIE";
                            showWinOverlay("TIE!!", true);
                            if (isSinglePlayer) {
                                new BotMlEngine(Gamedisplay.this).recordMatchResult(false, true);
                            }
                        } else {
                            if (isP2P) {
                                iWon = (isHost ? marker == 1 : marker == 2);
                                winnerName = iWon ? "YOU" : "PEER";
                                if (iWon) new HistoryManager(Gamedisplay.this).addWin("P2P Peer");
                            } else if (isSinglePlayer) {
                                iWon = (marker == 1);
                                winnerName = iWon ? "YOU" : "BOT";
                                new BotMlEngine(Gamedisplay.this).recordMatchResult(iWon, false);
                                if (!iWon) {
                                    currentHearts--;
                                    updateHeartsUI(currentHearts);
                                    if (currentHearts <= 0) {
                                        showWinOverlay("TOTAL DEFEAT!", false);
                                    }
                                } else {
                                    new HistoryManager(Gamedisplay.this).addWin("BOT");
                                }
                            } else {
                                iWon = true; // Local
                                winnerName = (marker > 0 && marker <= playerNames.length) ? playerNames[marker-1] : "Player " + marker;
                                if (marker > 0 && marker <= playerNames.length) {
                                    new HistoryManager(Gamedisplay.this).addWin(playerNames[marker-1]);
                                }
                            }

                            resultStr = iWon ? "VICTORY" : "DEFEAT";
                            if (currentHearts > 0 || isP2P || !isSinglePlayer) {
                                showWinOverlay(iWon ? "VICTORY!" : "DEFEAT!", iWon);
                            }
                            if (iWon) {
                                if (haptics != null) haptics.victory();
                                triggerConfetti();
                            } else {
                                if (haptics != null) haptics.defeat();
                            }
                        }

                        String p1 = (playerNames != null && playerNames.length > 0) ? playerNames[0] : "Player 1";
                        String p2 = (playerNames != null && playerNames.length > 1) ? playerNames[1] : "Player 2";
                        new HistoryManager(Gamedisplay.this).addMatchRecord(
                                isSinglePlayer,
                                p1, p2, winnerName, resultStr, System.currentTimeMillis(),
                                ticTacToeBoard.getGame().getGameBoard(),
                                ticTacToeBoard.getGame().getWinType()
                        );
                    }

                    @Override
                    public void onMoveMade(int row, int col) {
                        if (stepsTxt != null) stepsTxt.setText("Steps: " + ticTacToeBoard.getGame().getStepCount());
                        if (isP2P && ticTacToeBoard.getGame().isMyTurn()) {
                            if (socketP2PManager != null) {
                                socketP2PManager.sendMessage(row + "," + col + "," + System.currentTimeMillis());
                            } else if (nearbyManager != null) {
                                nearbyManager.sendMessage(row + "," + col + "," + System.currentTimeMillis());
                            }
                        }
                    }

                    @Override
                    public void onHeartsUpdated(int hearts) {
                        updateHeartsUI(hearts);
                    }
                });
            }

            startTimer();
        } catch (Exception e) {
            Log.e("Gamedisplay", "Crash in onCreate", e);
            finish();
        }
    }

    private void updateHeartsUI(int count) {
        runOnUiThread(() -> {
            if (heartsLayout == null) return;
            heartsLayout.removeAllViews();
            for (int i = 0; i < 5; i++) {
                ImageView heart = new ImageView(this);
                heart.setLayoutParams(new LinearLayout.LayoutParams(60, 60));
                heart.setImageResource(i < count ? android.R.drawable.btn_star_big_on : android.R.drawable.btn_star_big_off);
                heartsLayout.addView(heart);
            }
        });
    }

    private void startTimer() {
        if (gameTimer != null) gameTimer.cancel();
        gameTimer = new CountDownTimer(30000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                if (timerTxt != null) {
                    timerTxt.setText(String.format(Locale.getDefault(), "00:%02d", millisUntilFinished / 1000));
                }
            }

            @Override
            public void onFinish() {
                if (!isGameOver) {
                    if (timerTxt != null) timerTxt.setText("00:00");
                    showWinOverlay("TIME'S UP!", false);
                }
            }
        }.start();
    }

    private void setupSocketListener() {
        if (socketP2PManager == null) return;
        socketP2PManager.setListener(new SocketP2PManager.SocketP2PListener() {
            @Override
            public void onServerStarted(String qrPayload) {}

            @Override
            public void onTargetIdentified(String targetInfo) {}

            @Override
            public void onConnected(String peerName) {}

            @Override
            public void onDisconnected() {
                runOnUiThread(() -> {
                    android.widget.Toast.makeText(Gamedisplay.this, "Peer Disconnected", android.widget.Toast.LENGTH_SHORT).show();
                    finish();
                });
            }

            @Override
            public void onMessageReceived(String message) {
                runOnUiThread(() -> {
                    if ("RESET".equals(message)) {
                        resetLocalGame();
                    } else {
                        String[] parts = message.split(",");
                        if (parts.length >= 2) {
                            try {
                                int r = Integer.parseInt(parts[0]);
                                int c = Integer.parseInt(parts[1]);
                                if (parts.length == 3 && pingTxt != null) {
                                    long sentTime = Long.parseLong(parts[2]);
                                    long latency = System.currentTimeMillis() - sentTime;
                                    pingTxt.setText("Ping: " + latency + " ms");
                                }
                                if (ticTacToeBoard != null) {
                                    ticTacToeBoard.getGame().updatePeerBoard(r, c);
                                    ticTacToeBoard.invalidate();
                                    ticTacToeBoard.getGame().winnerCheck();
                                }
                            } catch (Exception ignored) {}
                        }
                    }
                });
            }

            @Override
            public void onError(String error) {}
        });
    }

    private void setupNearbyListener() {
        if (nearbyManager == null) return;
        nearbyManager.setListener(new NearbyManager.NearbyListener() {
            @Override
            public void onConnected(String endpointName) {}

            @Override
            public void onDisconnected() {
                runOnUiThread(() -> {
                    android.widget.Toast.makeText(Gamedisplay.this, "Peer Disconnected", android.widget.Toast.LENGTH_SHORT).show();
                    finish();
                });
            }

            @Override
            public void onMessageReceived(String message) {
                runOnUiThread(() -> {
                    if (message.equals("RESET")) {
                        resetLocalGame();
                    } else {
                        String[] parts = message.split(",");
                        if (parts.length >= 2) {
                            try {
                                int r = Integer.parseInt(parts[0]);
                                int c = Integer.parseInt(parts[1]);
                                if (parts.length == 3 && pingTxt != null) {
                                    long sentTime = Long.parseLong(parts[2]);
                                    long latency = System.currentTimeMillis() - sentTime;
                                    pingTxt.setText("Ping: " + latency + " ms");
                                }
                                if (ticTacToeBoard != null) {
                                    ticTacToeBoard.getGame().updatePeerBoard(r, c);
                                    ticTacToeBoard.invalidate();
                                    ticTacToeBoard.getGame().winnerCheck();
                                }
                            } catch (Exception ignored) {}
                        }
                    }
                });
            }

            @Override
            public void onError(String error) {}

            @Override
            public void onEndpointFound(String endpointId, String endpointName) {}
        });
    }

    private void showWinOverlay(String text, boolean win) {
        runOnUiThread(() -> {
            if (winOverlay == null || winTxt == null) return;
            winTxt.setText(text);
            winTxt.setTextColor(win ? 0xFF4CAF50 : 0xFFE91E63);
            winOverlay.setVisibility(View.VISIBLE);
        });
    }

    public void playAgainBtn(View view) {
        if (currentHearts <= 0) {
            currentHearts = 5;
            updateHeartsUI(5);
            if (ticTacToeBoard != null) ticTacToeBoard.getGame().resetGame();
        }
        resetLocalGame();
        if (getIntent().getBooleanExtra("P2P_Mode", false)) {
            if (socketP2PManager != null) {
                socketP2PManager.sendMessage("RESET");
            } else if (nearbyManager != null) {
                nearbyManager.sendMessage("RESET");
            }
        }
    }

    private void resetLocalGame() {
        isGameOver = false;
        if (winOverlay != null) winOverlay.setVisibility(View.GONE);
        if (ticTacToeBoard != null) {
            ticTacToeBoard.resetGame();
            ticTacToeBoard.getGame().resetSteps();
        }
        if (stepsTxt != null) stepsTxt.setText("Steps: 0");
        startTimer();
    }

    public void homeBtnClick(View view) {
        if (!isGameOver) {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Quit Game?")
                    .setMessage("Are you sure you want to quit?")
                    .setPositiveButton("Yes", (dialog, which) -> quitGame())
                    .setNegativeButton("No", null)
                    .show();
        } else {
            quitGame();
        }
    }

    private void quitGame() {
        try {
            if (gameTimer != null) gameTimer.cancel();
            if (nearbyManager != null) nearbyManager.stopAll();
            Intent intent = new Intent(this, MainActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
            TransitionManager.finish(this);
        } catch (Exception e) {
            finish();
        }
    }

    private void triggerConfetti() {
        if (konfettiView == null) return;
        EmitterConfig emitterConfig = new Emitter(5L, java.util.concurrent.TimeUnit.SECONDS).perSecond(30);
        Party party = new PartyFactory(emitterConfig)
                .angle(270)
                .spread(360)
                .setSpeedBetween(10f, 30f)
                .position(0.5, 0.3)
                .shapes(Arrays.asList(Shape.Square.INSTANCE, Shape.Circle.INSTANCE))
                .colors(Arrays.asList(0xfce18a, 0xff726d, 0xf4306d, 0xb981ff))
                .build();
        konfettiView.start(party);
    }
}
