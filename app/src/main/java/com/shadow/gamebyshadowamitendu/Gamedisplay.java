package com.shadow.gamebyshadowamitendu;

import androidx.appcompat.app.AppCompatActivity;

import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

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
    private TextView winTxt, markerOverlay;
    private NearbyManager nearbyManager;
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
        try {
            setContentView(R.layout.game_display);
            
            haptics = new HapticManager(this);
            ticTacToeBoard = findViewById(R.id.ticTacToeBoard);
            konfettiView = findViewById(R.id.konfettiView);
            winOverlay = findViewById(R.id.winOverlay);
            winTxt = findViewById(R.id.winTxt);
            markerOverlay = findViewById(R.id.markerOverlay);
            timerTxt = findViewById(R.id.timerTxt);
            stepsTxt = findViewById(R.id.stepsTxt);
            pingTxt = findViewById(R.id.pingTxt);
            heartsLayout = findViewById(R.id.heartsLayout);

            View boardCard = findViewById(R.id.boardCard);
            if (boardCard != null) {
                boardCard.setTranslationY(1000f);
                boardCard.animate().translationY(0f).setDuration(800).setInterpolator(new android.view.animation.OvershootInterpolator()).start();
            }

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

            String myMarkerText = "X";
            if (isP2P) {
                myMarkerText = isHost ? "X" : "O";
            }

            if (markerOverlay != null) {
                markerOverlay.setText(myMarkerText);
                markerOverlay.setVisibility(View.VISIBLE);
                markerOverlay.animate().alpha(1f).scaleX(1.5f).scaleY(1.5f).setDuration(500).withEndAction(() -> {
                    markerOverlay.animate().alpha(0f).scaleX(1f).scaleY(1f).setDuration(500).withEndAction(() -> {
                        markerOverlay.setVisibility(View.GONE);
                    }).start();
                }).start();
            }

            if (isSinglePlayer) {
                playerNames = new String[]{savedPlayerName + " (X)", "BOT (O)"};
                updateHeartsUI(5);
            } else if (isP2P) {
                playerNames = new String[]{savedPlayerName + " (X)", "PEER (O)"};
                nearbyManager = GameConnection.getNearbyInstance();
                if (nearbyManager != null) {
                    setupNearbyListener();
                    if (pingTxt != null) pingTxt.setVisibility(View.VISIBLE);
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
                android.animation.ObjectAnimator pulseX = android.animation.ObjectAnimator.ofFloat(playersTurn, "scaleX", 1f, 1.1f);
                android.animation.ObjectAnimator pulseY = android.animation.ObjectAnimator.ofFloat(playersTurn, "scaleY", 1f, 1.1f);
                pulseX.setDuration(1000);
                pulseY.setDuration(1000);
                pulseX.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                pulseY.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                pulseX.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                pulseY.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                pulseX.start();
                pulseY.start();
            }
            
            if (ticTacToeBoard != null && playerNames != null) {
                ticTacToeBoard.setUpGame(playAgainBTN, homeBTN, playersTurn, playerNames);
                ticTacToeBoard.getGame().setScoreDisplay(scoreDisplay);

                ticTacToeBoard.getGame().setGameListener(new GameLogic.GameListener() {
                    @Override
                    public void onWinnerFound(int marker) {
                        isGameOver = true;
                        if (gameTimer != null) gameTimer.cancel();
                        
                        boolean iWon;
                        if (marker == 0) { // Tie
                            showWinOverlay("TIE!!", true);
                            return;
                        }
                        
                        if (isP2P) {
                            iWon = (isHost ? marker == 1 : marker == 2);
                            if (iWon) new HistoryManager(Gamedisplay.this).addWin("P2P Peer");
                        } else if (isSinglePlayer) {
                            iWon = (marker == 1);
                            if (!iWon) {
                                currentHearts--;
                                updateHeartsUI(currentHearts);
                                if (currentHearts <= 0) {
                                    showWinOverlay("TOTAL DEFEAT!", false);
                                    return;
                                }
                            } else {
                                new HistoryManager(Gamedisplay.this).addWin("BOT");
                            }
                        } else {
                            iWon = true; // Local
                            if (marker > 0 && marker <= playerNames.length) {
                                new HistoryManager(Gamedisplay.this).addWin(playerNames[marker-1]);
                            }
                        }
                        
                        showWinOverlay(iWon ? "VICTORY!" : "DEFEAT!", iWon);
                        if (iWon) {
                            if (haptics != null) haptics.victory();
                            triggerConfetti();
                        } else {
                            if (haptics != null) haptics.defeat();
                        }
                    }

                    @Override
                    public void onMoveMade(int row, int col) {
                        if (stepsTxt != null) stepsTxt.setText("Steps: " + ticTacToeBoard.getGame().getStepCount());
                        if (isP2P && ticTacToeBoard.getGame().isMyTurn()) {
                            if (nearbyManager != null) {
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
            winOverlay.setAlpha(0f);
            winOverlay.animate().alpha(1f).setDuration(500).start();
        });
    }

    public void playAgainBtn(View view) {
        if (currentHearts <= 0) {
            currentHearts = 5;
            updateHeartsUI(5);
            if (ticTacToeBoard != null) ticTacToeBoard.getGame().resetGame();
        }
        resetLocalGame();
        if (getIntent().getBooleanExtra("P2P_Mode", false) && nearbyManager != null) {
            nearbyManager.sendMessage("RESET");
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