package com.shadow.gamebyshadowamitendu;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;

import java.util.Arrays;
import java.util.Locale;
import java.util.Random;

import nl.dionsegijn.konfetti.core.Party;
import nl.dionsegijn.konfetti.core.PartyFactory;
import nl.dionsegijn.konfetti.core.emitter.Emitter;
import nl.dionsegijn.konfetti.core.emitter.EmitterConfig;
import nl.dionsegijn.konfetti.core.models.Shape;
import nl.dionsegijn.konfetti.xml.KonfettiView;

public class Gamedisplay extends AppCompatActivity {

    private static final String TAG = "Gamedisplay";
    private static final String MSG_MOVE_PREFIX = "MOVE:";
    private static final String MSG_PING_PREFIX = "PING:";
    private static final String MSG_PONG_PREFIX = "PONG:";
    private static final String MSG_RESET_PREFIX = "RESET:";
    private static final String MSG_TOSS_CALL_PREFIX = "TOSS_CALL:";
    private static final String MSG_TOSS_RESULT_PREFIX = "TOSS_RESULT:";
    private static final String MSG_TOSS_CHOICE_PREFIX = "TOSS_CHOICE:";
    private static final String MSG_TIMEOUT = "TIMEOUT";
    private static final long TURN_TIMEOUT_MS = 30000L;
    private static final long PING_INTERVAL_MS = 3000L;

    private TicTacToeBoard ticTacToeBoard;
    private KonfettiView konfettiView;
    private View winOverlay;
    private TextView winTxt;
    private Button overlayPlayAgain;
    private Button overlayHome;

    // Coin Toss Overlay Views
    private View coinTossOverlay;
    private TextView tossSubtitleTxt;
    private TextView tossStatusTxt;
    private MaterialCardView coinCircleCard;
    private TextView coinFaceTxt;
    private View tossCallGroup;
    private Button btnCallHeads;
    private Button btnCallTails;
    private Button btnHostQuickFlip;
    private View tossChoiceGroup;
    private TextView tossPickSymbolLabel;
    private TextView tossPickStarterLabel;
    private MaterialButtonToggleGroup symbolToggleGroup;
    private MaterialButtonToggleGroup starterToggleGroup;
    private com.google.android.material.button.MaterialButton btnStartFirst;
    private com.google.android.material.button.MaterialButton btnStartSecond;
    private Button btnStartMatchAfterToss;

    private NearbyManager nearbyManager;
    private SocketP2PManager socketP2PManager;
    private TournamentManager tournamentManager;
    private TournamentManager.MatchListener activeTournamentMatchListener;
    private GameConnection.ActiveTransport activeTransport = GameConnection.ActiveTransport.NONE;

    private HapticManager haptics;
    private String[] playerNames;
    private String localBaseName = "Player 1";
    private String opponentBaseName = "Player 2";

    private TextView timerTxt, stepsTxt, pingTxt;
    private LinearLayout heartsLayout;
    private CountDownTimer gameTimer;
    private ObjectAnimator coinSpinAnimator;
    private final Random random = new Random();

    private final Handler pingHandler = new Handler(Looper.getMainLooper());
    private final Runnable pingRunnable = new Runnable() {
        @Override
        public void run() {
            if (isP2P && !isGameOver && !isFinishing() && !isDestroyed()) {
                sendP2PMessage(MSG_PING_PREFIX + System.currentTimeMillis());
                pingHandler.postDelayed(this, PING_INTERVAL_MS);
            }
        }
    };

    private boolean isSinglePlayer = false;
    private boolean isP2P = false;
    private boolean isTournamentMode = false;
    private boolean isHost = false;
    private boolean isGameOver = false;
    private boolean isTieResult = false;
    private boolean endedByTimeout = false;
    private boolean endedByOpponentTimeout = false;
    private boolean endedByOpponentDisconnect = false;

    private boolean tossResolved = false;
    private boolean tossWinnerIsLocal = false;
    private int localMarker = 1;
    private int startingMarker = 1;

    private String matchId;
    private String localPeerId;
    private String opponentPeerId;
    private int currentRound = 1;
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

            com.google.android.material.appbar.MaterialToolbar topAppBar = findViewById(R.id.topAppBar);
            if (topAppBar != null) {
                topAppBar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
            }

            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    confirmAndQuit();
                }
            });

            haptics = new HapticManager(this);
            ticTacToeBoard = findViewById(R.id.ticTacToeBoard);
            konfettiView = findViewById(R.id.konfettiView);
            winOverlay = findViewById(R.id.winOverlay);
            winTxt = findViewById(R.id.winTxt);
            overlayPlayAgain = findViewById(R.id.overlayPlayAgain);
            overlayHome = findViewById(R.id.overlayHome);
            timerTxt = findViewById(R.id.timerTxt);
            stepsTxt = findViewById(R.id.stepsTxt);
            pingTxt = findViewById(R.id.pingTxt);
            heartsLayout = findViewById(R.id.heartsLayout);

            initCoinTossViews();

            Button playAgainBTN = findViewById(R.id.play_Again);
            Button homeBTN = findViewById(R.id.home_btn);
            TextView playersTurn = findViewById(R.id.playerDisplay);
            TextView scoreDisplay = findViewById(R.id.scoreDisplay);

            if (playAgainBTN != null) playAgainBTN.setVisibility(View.GONE);
            if (homeBTN != null) homeBTN.setVisibility(View.GONE);

            Intent intent = getIntent();
            isSinglePlayer = intent != null && intent.getBooleanExtra("Single_Player", false);
            isP2P = intent != null && intent.getBooleanExtra("P2P_Mode", false);
            isTournamentMode = intent != null && intent.getBooleanExtra("Tournament_Mode", false);
            isHost = intent != null && intent.getBooleanExtra("Is_Host", false);
            matchId = intent != null ? intent.getStringExtra("Match_Id") : null;
            localPeerId = intent != null ? intent.getStringExtra("Local_Peer_Id") : null;
            opponentPeerId = intent != null ? intent.getStringExtra("Opponent_Peer_Id") : null;

            if (topAppBar != null && isTournamentMode && matchId != null) {
                topAppBar.setTitle("Tournament • " + matchId);
            }

            if (ticTacToeBoard != null) {
                ticTacToeBoard.getGame().setSinglePlayer(isSinglePlayer);
                ticTacToeBoard.getGame().setP2P(isP2P, isHost);

                if (intent != null && intent.getBooleanExtra("Speed_Run", false)) {
                    int randomDiff = random.nextInt(3);
                    ticTacToeBoard.getGame().setDifficulty(randomDiff);
                } else {
                    int savedDiff = getSharedPreferences("GameSettings", MODE_PRIVATE).getInt("Difficulty", 1);
                    ticTacToeBoard.getGame().setDifficulty(savedDiff);
                }
            }

            String[] intentNames = (intent != null) ? intent.getStringArrayExtra("Player_Names") : null;
            String savedPlayerName = getSharedPreferences("GameSettings", MODE_PRIVATE).getString("Player1_Name", "YOU");

            if (isSinglePlayer) {
                localBaseName = savedPlayerName;
                opponentBaseName = "BOT";
                playerNames = new String[]{localBaseName + " (X)", opponentBaseName + " (O)"};
                updateHeartsUI(5);
            } else if (isP2P) {
                String peerExtra = intent != null ? intent.getStringExtra("Peer_Name") : null;
                String peerName = (peerExtra != null && !peerExtra.trim().isEmpty())
                        ? peerExtra.trim() : GameConnection.getActivePeerName();
                localBaseName = savedPlayerName;
                opponentBaseName = peerName;
                if (isHost) {
                    localMarker = 1;
                    playerNames = new String[]{localBaseName + " (X)", opponentBaseName + " (O)"};
                } else {
                    localMarker = 2;
                    playerNames = new String[]{opponentBaseName + " (X)", localBaseName + " (O)"};
                }
                bindActiveP2PTransport();
                if (pingTxt != null) pingTxt.setVisibility(View.VISIBLE);
            } else {
                if (intentNames == null || intentNames.length < 2) {
                    localBaseName = savedPlayerName;
                    opponentBaseName = "PLAYER 2";
                } else {
                    localBaseName = (intentNames[0] == null || intentNames[0].trim().isEmpty()) ? savedPlayerName : intentNames[0].trim();
                    opponentBaseName = (intentNames[1] == null || intentNames[1].trim().isEmpty()) ? "PLAYER 2" : intentNames[1].trim();
                }
                playerNames = new String[]{localBaseName + " (X)", opponentBaseName + " (O)"};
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
                        handleWinnerFound(marker);
                    }

                    @Override
                    public void onMoveMade(int row, int col) {
                        if (stepsTxt != null) {
                            stepsTxt.setText("Steps: " + ticTacToeBoard.getGame().getStepCount());
                        }
                        if (isP2P) {
                            sendP2PMessage(MSG_MOVE_PREFIX + row + "," + col);
                            if (isTournamentMode) {
                                ticTacToeBoard.post(() -> publishTournamentLiveSnapshot());
                            }
                            if (!isGameOver) {
                                startTurnTimer();
                            }
                        }
                    }

                    @Override
                    public void onHeartsUpdated(int hearts) {
                        updateHeartsUI(hearts);
                    }
                });
            }

            beginCoinToss();
            if (isP2P) {
                pingHandler.postDelayed(pingRunnable, 1000L);
            }
        } catch (Exception e) {
            Log.e(TAG, "Crash in onCreate", e);
            finish();
        }
    }

    private void initCoinTossViews() {
        coinTossOverlay = findViewById(R.id.coinTossOverlay);
        tossSubtitleTxt = findViewById(R.id.tossSubtitleTxt);
        tossStatusTxt = findViewById(R.id.tossStatusTxt);
        coinCircleCard = findViewById(R.id.coinCircleCard);
        coinFaceTxt = findViewById(R.id.coinFaceTxt);
        tossCallGroup = findViewById(R.id.tossCallGroup);
        btnCallHeads = findViewById(R.id.btnCallHeads);
        btnCallTails = findViewById(R.id.btnCallTails);
        btnHostQuickFlip = findViewById(R.id.btnHostQuickFlip);
        tossChoiceGroup = findViewById(R.id.tossChoiceGroup);
        tossPickSymbolLabel = findViewById(R.id.tossPickSymbolLabel);
        tossPickStarterLabel = findViewById(R.id.tossPickStarterLabel);
        symbolToggleGroup = findViewById(R.id.symbolToggleGroup);
        starterToggleGroup = findViewById(R.id.starterToggleGroup);
        btnStartFirst = findViewById(R.id.btnStartFirst);
        btnStartSecond = findViewById(R.id.btnStartSecond);
        btnStartMatchAfterToss = findViewById(R.id.btnStartMatchAfterToss);

        if (btnCallHeads != null) {
            btnCallHeads.setOnClickListener(v -> onTossCalled("HEADS"));
        }
        if (btnCallTails != null) {
            btnCallTails.setOnClickListener(v -> onTossCalled("TAILS"));
        }
        if (btnHostQuickFlip != null) {
            btnHostQuickFlip.setOnClickListener(v -> {
                if (isP2P && isHost && !tossResolved) {
                    resolveP2PTossOnHost("HEADS");
                }
            });
        }
    }

    private void beginCoinToss() {
        if (coinTossOverlay == null) {
            startTurnTimer();
            return;
        }

        if (gameTimer != null) gameTimer.cancel();
        if (timerTxt != null) timerTxt.setText("00:30");
        if (coinSpinAnimator != null) coinSpinAnimator.cancel();

        tossResolved = false;
        tossWinnerIsLocal = false;

        coinTossOverlay.setVisibility(View.VISIBLE);
        if (coinCircleCard != null) coinCircleCard.setRotationY(0f);
        if (coinFaceTxt != null) coinFaceTxt.setText("H");
        if (tossChoiceGroup != null) tossChoiceGroup.setVisibility(View.GONE);
        if (symbolToggleGroup != null) symbolToggleGroup.check(R.id.btnPickX);
        if (starterToggleGroup != null) starterToggleGroup.check(R.id.btnStartFirst);

        if (isP2P) {
            if (isHost) {
                if (tossSubtitleTxt != null) {
                    tossSubtitleTxt.setText("Coin Toss vs " + opponentBaseName);
                }
                if (tossStatusTxt != null) {
                    tossStatusTxt.setText("Waiting for " + opponentBaseName + " to call Heads or Tails...");
                }
                if (tossCallGroup != null) tossCallGroup.setVisibility(View.GONE);
                if (btnHostQuickFlip != null) btnHostQuickFlip.setVisibility(View.VISIBLE);
            } else {
                if (tossSubtitleTxt != null) {
                    tossSubtitleTxt.setText("Call Heads or Tails against " + opponentBaseName + "!");
                }
                if (tossStatusTxt != null) {
                    tossStatusTxt.setText("Pick Heads or Tails to flip the coin");
                }
                if (tossCallGroup != null) tossCallGroup.setVisibility(View.VISIBLE);
                if (btnCallHeads != null) btnCallHeads.setEnabled(true);
                if (btnCallTails != null) btnCallTails.setEnabled(true);
                if (btnHostQuickFlip != null) btnHostQuickFlip.setVisibility(View.GONE);
            }
        } else {
            if (tossSubtitleTxt != null) {
                tossSubtitleTxt.setText(isSinglePlayer
                        ? "Win the toss to pick Symbol & who goes first!"
                        : localBaseName + " vs " + opponentBaseName + " — Coin Toss!");
            }
            if (tossStatusTxt != null) {
                tossStatusTxt.setText(localBaseName + ", call Heads or Tails");
            }
            if (tossCallGroup != null) tossCallGroup.setVisibility(View.VISIBLE);
            if (btnCallHeads != null) btnCallHeads.setEnabled(true);
            if (btnCallTails != null) btnCallTails.setEnabled(true);
            if (btnHostQuickFlip != null) btnHostQuickFlip.setVisibility(View.GONE);
        }
    }

    private void onTossCalled(String calledSide) {
        if (tossResolved) return;
        if (btnCallHeads != null) btnCallHeads.setEnabled(false);
        if (btnCallTails != null) btnCallTails.setEnabled(false);

        if (isP2P) {
            if (tossStatusTxt != null) {
                tossStatusTxt.setText("Called " + calledSide + " — flipping coin...");
            }
            sendP2PMessage(MSG_TOSS_CALL_PREFIX + calledSide);
        } else {
            tossResolved = true;
            boolean landedHeads = random.nextBoolean();
            boolean player1Won = (landedHeads == "HEADS".equals(calledSide));
            playCoinFlipAnimation(landedHeads, player1Won);
        }
    }

    private void resolveP2PTossOnHost(String callerChoice) {
        if (!isP2P || !isHost || tossResolved) return;
        tossResolved = true;
        String safeCall = "TAILS".equalsIgnoreCase(callerChoice) ? "TAILS" : "HEADS";
        boolean landedHeads = random.nextBoolean();
        String landedSide = landedHeads ? "HEADS" : "TAILS";
        boolean joinerWon = landedSide.equals(safeCall);
        boolean hostWon = !joinerWon;

        sendP2PMessage(MSG_TOSS_RESULT_PREFIX + safeCall + "," + landedSide + "," + hostWon);
        playCoinFlipAnimation(landedHeads, hostWon);
    }

    private void playCoinFlipAnimation(boolean landedHeads, boolean localWon) {
        if (haptics != null) haptics.tick();
        if (tossCallGroup != null) tossCallGroup.setVisibility(View.GONE);
        if (btnHostQuickFlip != null) btnHostQuickFlip.setVisibility(View.GONE);
        if (tossStatusTxt != null) tossStatusTxt.setText("Flipping coin...");

        if (coinCircleCard == null) {
            onCoinLanded(landedHeads, localWon);
            return;
        }

        if (coinSpinAnimator != null) coinSpinAnimator.cancel();
        coinSpinAnimator = ObjectAnimator.ofFloat(coinCircleCard, "rotationY", 0f, 1080f);
        coinSpinAnimator.setDuration(900L);
        coinSpinAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        coinSpinAnimator.addUpdateListener(anim -> {
            if (coinFaceTxt == null) return;
            float val = (float) anim.getAnimatedValue();
            if (val < 720f) {
                int halfTurns = (int) (val / 180f);
                coinFaceTxt.setText((halfTurns % 2 == 0) ? "H" : "T");
            } else {
                coinFaceTxt.setText(landedHeads ? "H" : "T");
            }
        });
        coinSpinAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (isFinishing() || isDestroyed()) return;
                if (coinFaceTxt != null) coinFaceTxt.setText(landedHeads ? "H" : "T");
                onCoinLanded(landedHeads, localWon);
            }
        });
        coinSpinAnimator.start();
    }

    private void onCoinLanded(boolean landedHeads, boolean localWon) {
        tossWinnerIsLocal = localWon;
        String landedLabel = landedHeads ? "HEADS" : "TAILS";
        if (haptics != null) haptics.tick();

        if (isP2P) {
            String winnerName = localWon ? localBaseName : opponentBaseName;
            if (localWon) {
                if (tossStatusTxt != null) {
                    tossStatusTxt.setText(landedLabel + "! You won the toss!");
                }
                showWinnerChoiceControls(true, localBaseName, opponentBaseName, (chosenMarker, winnerStarts) -> {
                    sendP2PMessage(MSG_TOSS_CHOICE_PREFIX + chosenMarker + "," + winnerStarts);
                    int startM = winnerStarts ? chosenMarker : (chosenMarker == 1 ? 2 : 1);
                    applyTossResultAndStartMatch(chosenMarker, startM);
                });
            } else {
                if (tossStatusTxt != null) {
                    tossStatusTxt.setText(landedLabel + "! " + winnerName + " won — picking Symbol & Starter...");
                }
                if (tossChoiceGroup != null) tossChoiceGroup.setVisibility(View.GONE);
            }
        } else if (isSinglePlayer) {
            if (localWon) {
                if (tossStatusTxt != null) {
                    tossStatusTxt.setText(landedLabel + "! You won the toss!");
                }
                showWinnerChoiceControls(true, localBaseName, "BOT", (chosenMarker, winnerStarts) -> {
                    int startM = winnerStarts ? chosenMarker : (chosenMarker == 1 ? 2 : 1);
                    applyTossResultAndStartMatch(chosenMarker, startM);
                });
            } else {
                final int botMarker = random.nextBoolean() ? 1 : 2;
                final boolean botStarts = random.nextBoolean();
                final int humanMarker = (botMarker == 1) ? 2 : 1;
                final int startM = botStarts ? botMarker : humanMarker;
                if (tossStatusTxt != null) {
                    tossStatusTxt.setText(landedLabel + "! BOT won — picks "
                            + (botMarker == 1 ? "X" : "O")
                            + (botStarts ? " & starts first!" : " & lets you start!"));
                }
                showBotConfirmationOnly(() -> applyTossResultAndStartMatch(humanMarker, startM));
            }
        } else {
            String winnerName = localWon ? localBaseName : opponentBaseName;
            String loserName = localWon ? opponentBaseName : localBaseName;
            if (tossStatusTxt != null) {
                tossStatusTxt.setText(landedLabel + "! " + winnerName + " won the toss!");
            }
            showWinnerChoiceControls(false, winnerName, loserName, (winnerMarker, winnerStarts) -> {
                int p1Marker = localWon ? winnerMarker : (winnerMarker == 1 ? 2 : 1);
                int startM = winnerStarts ? winnerMarker : (winnerMarker == 1 ? 2 : 1);
                applyTossResultAndStartMatch(p1Marker, startM);
            });
        }
    }

    private interface TossChoiceCallback {
        void onConfirmed(int winnerMarker, boolean winnerStartsFirst);
    }

    private void showWinnerChoiceControls(boolean localIsWinner, String winnerName, String otherName,
                                          TossChoiceCallback callback) {
        if (tossChoiceGroup == null) return;
        tossChoiceGroup.setVisibility(View.VISIBLE);
        if (tossPickSymbolLabel != null) {
            tossPickSymbolLabel.setVisibility(View.VISIBLE);
            tossPickSymbolLabel.setText(localIsWinner ? "Your Symbol" : winnerName + "'s Symbol");
        }
        if (symbolToggleGroup != null) {
            symbolToggleGroup.setVisibility(View.VISIBLE);
            symbolToggleGroup.check(R.id.btnPickX);
        }
        if (tossPickStarterLabel != null) {
            tossPickStarterLabel.setVisibility(View.VISIBLE);
            tossPickStarterLabel.setText("Who Starts First");
        }
        if (starterToggleGroup != null) {
            starterToggleGroup.setVisibility(View.VISIBLE);
            starterToggleGroup.check(R.id.btnStartFirst);
        }
        if (btnStartFirst != null) {
            btnStartFirst.setText(localIsWinner ? "I Start First" : winnerName + " First");
        }
        if (btnStartSecond != null) {
            btnStartSecond.setText(otherName + " First");
        }
        if (btnStartMatchAfterToss != null) {
            btnStartMatchAfterToss.setVisibility(View.VISIBLE);
            btnStartMatchAfterToss.setOnClickListener(v -> {
                int chosenMarker = (symbolToggleGroup != null && symbolToggleGroup.getCheckedButtonId() == R.id.btnPickO) ? 2 : 1;
                boolean winnerStarts = starterToggleGroup == null || starterToggleGroup.getCheckedButtonId() != R.id.btnStartSecond;
                callback.onConfirmed(chosenMarker, winnerStarts);
            });
        }
    }

    private void showBotConfirmationOnly(Runnable onStart) {
        if (tossChoiceGroup == null) {
            onStart.run();
            return;
        }
        tossChoiceGroup.setVisibility(View.VISIBLE);
        if (tossPickSymbolLabel != null) tossPickSymbolLabel.setVisibility(View.GONE);
        if (symbolToggleGroup != null) symbolToggleGroup.setVisibility(View.GONE);
        if (tossPickStarterLabel != null) tossPickStarterLabel.setVisibility(View.GONE);
        if (starterToggleGroup != null) starterToggleGroup.setVisibility(View.GONE);
        if (btnStartMatchAfterToss != null) {
            btnStartMatchAfterToss.setVisibility(View.VISIBLE);
            btnStartMatchAfterToss.setOnClickListener(v -> onStart.run());
        }
    }

    private void applyTossResultAndStartMatch(int resolvedLocalMarker, int resolvedStartingMarker) {
        this.localMarker = (resolvedLocalMarker == 2) ? 2 : 1;
        this.startingMarker = (resolvedStartingMarker == 2) ? 2 : 1;

        String xName = (this.localMarker == 1) ? localBaseName : opponentBaseName;
        String oName = (this.localMarker == 2) ? localBaseName : opponentBaseName;
        playerNames = new String[]{xName + " (X)", oName + " (O)"};

        if (ticTacToeBoard != null) {
            GameLogic game = ticTacToeBoard.getGame();
            game.setPlayerNames(playerNames);
            game.configureMatchRoles(this.localMarker, this.startingMarker);
        }

        if (coinTossOverlay != null) {
            coinTossOverlay.setVisibility(View.GONE);
        }

        startTurnTimer();
        if (isSinglePlayer && ticTacToeBoard != null) {
            ticTacToeBoard.triggerCpuMoveIfNeeded();
        }
        if (isTournamentMode) {
            publishTournamentLiveSnapshot();
        }
    }

    @Override
    protected void onDestroy() {
        if (gameTimer != null) gameTimer.cancel();
        if (coinSpinAnimator != null) coinSpinAnimator.cancel();
        pingHandler.removeCallbacksAndMessages(null);
        if (tournamentManager != null && activeTournamentMatchListener != null) {
            tournamentManager.clearMatchListener(activeTournamentMatchListener);
        }
        if (isFinishing() && isP2P && !isTournamentMode) {
            GameConnection.clearAll();
        }
        super.onDestroy();
    }

    private void bindActiveP2PTransport() {
        activeTransport = GameConnection.getActiveTransport();
        if (activeTransport == GameConnection.ActiveTransport.TOURNAMENT || isTournamentMode) {
            tournamentManager = GameConnection.getTournamentInstance();
            if (tournamentManager != null) {
                setupTournamentMatchListener();
            } else {
                Toast.makeText(this, "Tournament session unavailable", Toast.LENGTH_SHORT).show();
                finish();
            }
            return;
        }

        if (activeTransport == GameConnection.ActiveTransport.SOCKET) {
            socketP2PManager = GameConnection.getSocketInstance();
            if (socketP2PManager != null) {
                setupSocketListener();
            }
        } else if (activeTransport == GameConnection.ActiveTransport.NEARBY) {
            nearbyManager = GameConnection.getNearbyInstance();
            if (nearbyManager != null) {
                setupNearbyListener();
            }
        } else {
            socketP2PManager = GameConnection.getSocketInstance();
            if (socketP2PManager != null) {
                setupSocketListener();
            } else {
                nearbyManager = GameConnection.getNearbyInstance();
                if (nearbyManager != null) {
                    setupNearbyListener();
                }
            }
        }
    }

    private void handleWinnerFound(int marker) {
        isGameOver = true;
        isTieResult = (marker == 0);
        if (gameTimer != null) gameTimer.cancel();
        pingHandler.removeCallbacks(pingRunnable);

        if (isTournamentMode) {
            publishTournamentLiveSnapshot();
        }

        boolean iWon = false;
        String winnerName;
        String resultStr;

        if (marker == 0) {
            winnerName = "DRAW";
            resultStr = "TIE";
            showWinOverlay(isTournamentMode ? "TIE — REMATCH!" : "TIE!!", true);
            if (isSinglePlayer) {
                new BotMlEngine(Gamedisplay.this).recordMatchResult(false, true);
            }
        } else {
            if (isP2P) {
                iWon = (marker == localMarker);
                winnerName = (marker == 1) ? playerNames[0] : playerNames[1];
                if (iWon) new HistoryManager(Gamedisplay.this).addWin("P2P Peer");

                if (isTournamentMode && tournamentManager != null && matchId != null) {
                    String winnerPeerId = iWon ? localPeerId : opponentPeerId;
                    if (winnerPeerId != null && !winnerPeerId.isEmpty()) {
                        tournamentManager.reportMatchResult(matchId, winnerPeerId);
                    }
                }
            } else if (isSinglePlayer) {
                iWon = (marker == localMarker);
                winnerName = iWon ? playerNames[localMarker - 1] : "BOT";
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
                iWon = true;
                winnerName = (marker > 0 && marker <= playerNames.length) ? playerNames[marker - 1] : "Player " + marker;
                if (marker > 0 && marker <= playerNames.length) {
                    new HistoryManager(Gamedisplay.this).addWin(playerNames[marker - 1]);
                }
            }

            resultStr = iWon ? "VICTORY" : "DEFEAT";
            if (currentHearts > 0 || isP2P || !isSinglePlayer) {
                String banner;
                if (endedByTimeout) {
                    banner = "TIME'S UP!";
                } else if (endedByOpponentTimeout) {
                    banner = "OPPONENT TIMED OUT!";
                } else if (endedByOpponentDisconnect) {
                    banner = "OPPONENT LEFT — YOU WIN!";
                } else if (isTournamentMode && !iWon) {
                    banner = "ELIMINATED";
                } else {
                    banner = iWon ? "VICTORY!" : "DEFEAT!";
                }
                showWinOverlay(banner, iWon);
            }

            if (iWon) {
                if (haptics != null) haptics.victory();
                triggerConfetti();
            } else {
                if (haptics != null) haptics.defeat();
            }
        }

        configureOverlayButtonsForMode(iWon);

        String p1 = (playerNames != null && playerNames.length > 0) ? playerNames[0] : "Player 1";
        String p2 = (playerNames != null && playerNames.length > 1) ? playerNames[1] : "Player 2";
        new HistoryManager(Gamedisplay.this).addMatchRecord(
                isSinglePlayer,
                p1, p2, winnerName, resultStr, System.currentTimeMillis(),
                ticTacToeBoard.getGame().getGameBoard(),
                ticTacToeBoard.getGame().getWinType()
        );
    }

    private void configureOverlayButtonsForMode(boolean iWon) {
        runOnUiThread(() -> {
            if (overlayPlayAgain == null || overlayHome == null) return;
            if (isTournamentMode) {
                if (isTieResult) {
                    overlayPlayAgain.setText("Play Rematch");
                } else if (TournamentManager.MATCH_FINALS.equals(matchId)) {
                    overlayPlayAgain.setText("View Bracket");
                } else {
                    overlayPlayAgain.setText(iWon ? "Continue to Bracket" : "Watch Bracket");
                }
                overlayHome.setText("Leave Tournament");
            } else {
                overlayPlayAgain.setText(R.string.play_againBtn);
                overlayHome.setText(R.string.homeBtn);
            }
        });
    }

    private void publishTournamentLiveSnapshot() {
        if (!isTournamentMode || tournamentManager == null || ticTacToeBoard == null || matchId == null) return;
        GameLogic game = ticTacToeBoard.getGame();
        String xName = (localMarker == 1) ? localBaseName : opponentBaseName;
        String oName = (localMarker == 2) ? localBaseName : opponentBaseName;
        tournamentManager.publishLiveBoard(matchId, game.getGameBoard(), game.getWinType(), game.getPlayer(), xName, oName);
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

    private void startTurnTimer() {
        if (gameTimer != null) gameTimer.cancel();
        if (timerTxt != null) {
            timerTxt.setText("00:30");
        }
        gameTimer = new CountDownTimer(TURN_TIMEOUT_MS, 1000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                if (timerTxt != null) {
                    timerTxt.setText(String.format(Locale.getDefault(), "00:%02d", millisUntilFinished / 1000L));
                }
            }

            @Override
            public void onFinish() {
                if (isGameOver) return;
                if (timerTxt != null) timerTxt.setText("00:00");

                if (isP2P) {
                    if (ticTacToeBoard != null && ticTacToeBoard.getGame().isMyTurn()) {
                        endedByTimeout = true;
                        sendP2PMessage(MSG_TIMEOUT);
                        int winnerMarker = (localMarker == 1) ? 2 : 1;
                        ticTacToeBoard.getGame().forceTimeoutWin(winnerMarker);
                    }
                } else {
                    isGameOver = true;
                    if (ticTacToeBoard != null) {
                        ticTacToeBoard.getGame().lockBoard();
                    }
                    showWinOverlay("TIME'S UP!", false);
                }
            }
        }.start();
    }

    private void sendP2PMessage(String message) {
        if (message == null) return;
        if (isTournamentMode && tournamentManager != null) {
            tournamentManager.sendMatchMessage(message);
        } else if (activeTransport == GameConnection.ActiveTransport.SOCKET && socketP2PManager != null) {
            socketP2PManager.sendMessage(message);
        } else if (activeTransport == GameConnection.ActiveTransport.NEARBY && nearbyManager != null) {
            nearbyManager.sendMessage(message);
        } else if (socketP2PManager != null) {
            socketP2PManager.sendMessage(message);
        } else if (nearbyManager != null) {
            nearbyManager.sendMessage(message);
        }
    }

    private void handleP2PMessage(String message) {
        if (message == null || isFinishing() || isDestroyed()) return;

        if (message.startsWith(MSG_PING_PREFIX)) {
            String ts = message.substring(MSG_PING_PREFIX.length());
            sendP2PMessage(MSG_PONG_PREFIX + ts);
            return;
        }

        if (message.startsWith(MSG_PONG_PREFIX)) {
            try {
                long sentTime = Long.parseLong(message.substring(MSG_PONG_PREFIX.length()).trim());
                long rtt = Math.max(0L, System.currentTimeMillis() - sentTime);
                if (pingTxt != null) pingTxt.setText("Ping: " + rtt + " ms");
            } catch (NumberFormatException ignored) {}
            return;
        }

        if (message.startsWith(MSG_TOSS_CALL_PREFIX)) {
            String call = message.substring(MSG_TOSS_CALL_PREFIX.length()).trim();
            resolveP2PTossOnHost(call);
            return;
        }

        if (message.startsWith(MSG_TOSS_RESULT_PREFIX)) {
            if (!isHost && !tossResolved) {
                String[] parts = message.substring(MSG_TOSS_RESULT_PREFIX.length()).split(",");
                if (parts.length >= 3) {
                    tossResolved = true;
                    boolean landedHeads = "HEADS".equalsIgnoreCase(parts[1].trim());
                    boolean hostWon = Boolean.parseBoolean(parts[2].trim());
                    playCoinFlipAnimation(landedHeads, !hostWon);
                }
            }
            return;
        }

        if (message.startsWith(MSG_TOSS_CHOICE_PREFIX)) {
            if (!tossWinnerIsLocal) {
                String[] parts = message.substring(MSG_TOSS_CHOICE_PREFIX.length()).split(",");
                if (parts.length >= 2) {
                    try {
                        int peerMarker = Integer.parseInt(parts[0].trim());
                        boolean winnerStarts = Boolean.parseBoolean(parts[1].trim());
                        int myMarker = (peerMarker == 1) ? 2 : 1;
                        int startM = winnerStarts ? peerMarker : myMarker;
                        applyTossResultAndStartMatch(myMarker, startM);
                    } catch (NumberFormatException ignored) {}
                }
            }
            return;
        }

        if (MSG_TIMEOUT.equals(message)) {
            if (!isGameOver && ticTacToeBoard != null) {
                endedByOpponentTimeout = true;
                ticTacToeBoard.getGame().forceTimeoutWin(localMarker);
            }
            return;
        }

        if (message.startsWith(MSG_RESET_PREFIX)) {
            try {
                int targetRound = Integer.parseInt(message.substring(MSG_RESET_PREFIX.length()).trim());
                if (targetRound > currentRound) {
                    currentRound = targetRound;
                    resetLocalGame();
                }
            } catch (NumberFormatException ignored) {}
            return;
        }

        if ("RESET".equals(message)) {
            if (isGameOver || (ticTacToeBoard != null && ticTacToeBoard.getGame().getStepCount() > 0)) {
                currentRound++;
                resetLocalGame();
            }
            return;
        }

        String coords = message.startsWith(MSG_MOVE_PREFIX)
                ? message.substring(MSG_MOVE_PREFIX.length()) : message;
        String[] parts = coords.split(",");
        if (parts.length >= 2 && ticTacToeBoard != null) {
            try {
                int r = Integer.parseInt(parts[0].trim());
                int c = Integer.parseInt(parts[1].trim());
                if (ticTacToeBoard.applyPeerMove(r, c)) {
                    if (stepsTxt != null) {
                        stepsTxt.setText("Steps: " + ticTacToeBoard.getGame().getStepCount());
                    }
                    if (isTournamentMode) {
                        publishTournamentLiveSnapshot();
                    }
                    if (!isGameOver) {
                        startTurnTimer();
                    }
                }
            } catch (NumberFormatException ignored) {}
        }
    }

    private void setupSocketListener() {
        if (socketP2PManager == null) return;
        socketP2PManager.setListener(new SocketP2PManager.SocketP2PListener() {
            @Override public void onServerStarted(String qrPayload) {}
            @Override public void onQrUnavailable(String reason) {}
            @Override public void onTargetIdentified(String targetInfo, boolean isTournament) {}
            @Override public void onConnected(String clientId, String peerName) {}

            @Override
            public void onDisconnected(String clientId) {
                runOnUiThread(() -> {
                    Toast.makeText(Gamedisplay.this, "Peer Disconnected", Toast.LENGTH_SHORT).show();
                    quitGame();
                });
            }

            @Override
            public void onMessageReceived(String clientId, String message) {
                runOnUiThread(() -> handleP2PMessage(message));
            }

            @Override public void onError(String error) {}
        });
    }

    private void setupNearbyListener() {
        if (nearbyManager == null) return;
        nearbyManager.setListener(new NearbyManager.NearbyListener() {
            @Override public void onConnected(String endpointId, String endpointName) {}

            @Override
            public void onDisconnected(String endpointId) {
                runOnUiThread(() -> {
                    Toast.makeText(Gamedisplay.this, "Peer Disconnected", Toast.LENGTH_SHORT).show();
                    quitGame();
                });
            }

            @Override
            public void onMessageReceived(String endpointId, String message) {
                runOnUiThread(() -> handleP2PMessage(message));
            }

            @Override public void onError(String error) {}
            @Override public void onEndpointFound(String endpointId, String rawEndpointName) {}
            @Override public void onEndpointLost(String endpointId) {}
        });
    }

    private void setupTournamentMatchListener() {
        if (tournamentManager == null) return;
        activeTournamentMatchListener = new TournamentManager.MatchListener() {
            @Override
            public void onMatchMessage(String incomingMatchId, String payload) {
                runOnUiThread(() -> {
                    if (matchId != null && matchId.equals(incomingMatchId)) {
                        handleP2PMessage(payload);
                    }
                });
            }

            @Override
            public void onOpponentDisconnected(String incomingMatchId, String winnerPeerId) {
                runOnUiThread(() -> {
                    if (!isGameOver && ticTacToeBoard != null && matchId != null && matchId.equals(incomingMatchId)) {
                        if (coinTossOverlay != null) coinTossOverlay.setVisibility(View.GONE);
                        endedByOpponentDisconnect = true;
                        ticTacToeBoard.getGame().forceTimeoutWin(localMarker);
                    }
                });
            }

            @Override
            public void onTournamentClosed(String reason) {
                runOnUiThread(() -> {
                    Toast.makeText(Gamedisplay.this, reason, Toast.LENGTH_LONG).show();
                    quitGame();
                });
            }
        };
        tournamentManager.setMatchListener(activeTournamentMatchListener);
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
        if (isTournamentMode && !isTieResult) {
            if (gameTimer != null) gameTimer.cancel();
            pingHandler.removeCallbacksAndMessages(null);
            TransitionManager.finish(this);
            return;
        }

        if (currentHearts <= 0) {
            currentHearts = 5;
            updateHeartsUI(5);
            if (ticTacToeBoard != null) ticTacToeBoard.getGame().resetGame();
        }
        if (isP2P) {
            currentRound++;
            sendP2PMessage(MSG_RESET_PREFIX + currentRound);
        }
        resetLocalGame();
    }

    private void resetLocalGame() {
        isGameOver = false;
        isTieResult = false;
        endedByTimeout = false;
        endedByOpponentTimeout = false;
        endedByOpponentDisconnect = false;

        if (winOverlay != null) winOverlay.setVisibility(View.GONE);
        if (ticTacToeBoard != null) {
            ticTacToeBoard.resetGame();
            ticTacToeBoard.getGame().resetSteps();
        }
        if (stepsTxt != null) stepsTxt.setText("Steps: 0");
        beginCoinToss();
        if (isP2P) {
            pingHandler.removeCallbacks(pingRunnable);
            pingHandler.postDelayed(pingRunnable, 1000L);
        }
    }

    public void homeBtnClick(View view) {
        confirmAndQuit();
    }

    private void confirmAndQuit() {
        if (!isGameOver || isTournamentMode) {
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(isTournamentMode ? "Leave Tournament?" : "Quit Game?")
                    .setMessage(isTournamentMode
                            ? "Leaving will forfeit your match and exit the tournament."
                            : "Are you sure you want to quit the current match?")
                    .setPositiveButton("Quit", (dialog, which) -> quitGame())
                    .setNegativeButton("Keep Playing", null)
                    .show();
        } else {
            quitGame();
        }
    }

    private void quitGame() {
        try {
            if (gameTimer != null) gameTimer.cancel();
            if (coinSpinAnimator != null) coinSpinAnimator.cancel();
            pingHandler.removeCallbacksAndMessages(null);
            if (isTournamentMode && tournamentManager != null && tournamentManager.isHostHub()) {
                tournamentManager.closeTournament("Host left the tournament");
            }
            if (isP2P) {
                GameConnection.clearAll();
            }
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
