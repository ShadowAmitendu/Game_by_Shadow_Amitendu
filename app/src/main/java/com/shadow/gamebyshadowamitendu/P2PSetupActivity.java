package com.shadow.gamebyshadowamitendu;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.textfield.TextInputEditText;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.ResultPoint;
import com.google.zxing.WriterException;
import com.journeyapps.barcodescanner.BarcodeCallback;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import com.journeyapps.barcodescanner.BarcodeResult;
import com.journeyapps.barcodescanner.DecoratedBarcodeView;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.util.ArrayList;
import java.util.List;

public class P2PSetupActivity extends AppCompatActivity {

    private static final String TAG = "P2PSetupActivity";

    private enum PendingAction {
        NONE,
        DISCOVERY,
        HOST_1V1,
        HOST_TOURNAMENT,
        SCAN_QR
    }

    private static final class DiscoveredPeer {
        final String endpointId;
        final String displayName;
        final boolean isTournament;

        DiscoveredPeer(String endpointId, String displayName, boolean isTournament) {
            this.endpointId = endpointId;
            this.displayName = displayName;
            this.isTournament = isTournament;
        }

        String getLabel() {
            return isTournament ? "[Tournament] " + displayName : displayName;
        }
    }

    private TextView joinStatusTxt;
    private ListView discoveredList;
    private ProgressBar discoveryLoading;
    private TextInputEditText localNameEdit;
    private Button hostGameBtn, scanQrBtn, viewMatchBoardBtn;

    private NearbyManager nearbyManager;
    private SocketP2PManager socketP2PManager;
    private TournamentManager tournamentManager;

    private PendingAction pendingAction = PendingAction.NONE;
    private boolean isHostingSession = false;
    private boolean isTournamentFlow = false;
    private boolean launchedGameScreen = false;
    private String latestQrPayload;

    private BottomSheetDialog activeHostQrSheet;
    private BottomSheetDialog activeScanBottomSheet;
    private DecoratedBarcodeView activeScanView;

    // Live Tournament BottomSheet views
    private BottomSheetDialog activeTournamentSheet;
    private TextView tournamentStatusTxt;
    private TextView tournamentRosterTxt;
    private View tournamentWatchCard;
    private TextView watchMatchTitleTxt;
    private TextView watchMatchTurnTxt;
    private TicTacToeBoard watchLiveBoard;
    private ListView tournamentMatchListView;
    private Button tournamentShowQrBtn;
    private Button tournamentStartBtn;
    private Button tournamentCloseBtn;
    private TournamentAdapter tournamentAdapter;
    private final ArrayList<TournamentManager.MatchBracketInfo> bracketRows = new ArrayList<>();

    private final ArrayList<DiscoveredPeer> discoveredPeers = new ArrayList<>();
    private final ArrayList<String> discoveredLabels = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                if (result.getContents() != null) {
                    onTargetScanned(result.getContents());
                }
            });

    private final ActivityResultLauncher<String[]> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                PendingAction action = pendingAction;
                pendingAction = PendingAction.NONE;

                boolean allGranted = !result.isEmpty();
                for (Boolean granted : result.values()) {
                    if (!Boolean.TRUE.equals(granted)) {
                        allGranted = false;
                        break;
                    }
                }

                if (action == PendingAction.SCAN_QR) {
                    if (hasCameraPermission() && hasLocalNetworkPermission()) {
                        showScanQrBottomSheet();
                    } else {
                        Toast.makeText(this, "Camera & Local Network permissions are needed to scan & connect", Toast.LENGTH_LONG).show();
                    }
                    return;
                }

                if (action == PendingAction.HOST_1V1) {
                    if (hasLocalNetworkPermission()) {
                        startHosting1v1();
                    } else {
                        Toast.makeText(this, "Local Network permission is required to host on Wi-Fi", Toast.LENGTH_LONG).show();
                    }
                    return;
                }

                if (action == PendingAction.HOST_TOURNAMENT) {
                    if (hasLocalNetworkPermission()) {
                        startTournamentHosting();
                    } else {
                        Toast.makeText(this, "Local Network permission is required to host tournament", Toast.LENGTH_LONG).show();
                    }
                    return;
                }

                if (hasNearbyPermissions()) {
                    startDiscovery();
                } else if (!allGranted) {
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    if (joinStatusTxt != null) {
                        joinStatusTxt.setText("Nearby permission denied — use Host Game / Scan QR on same Wi-Fi");
                    }
                    Toast.makeText(this, "Nearby permissions denied. You can still play via Host Game & Scan QR on Wi-Fi.", Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_p2p_setup);

        View root = findViewById(R.id.p2pRoot);
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return insets;
            });
        }

        joinStatusTxt = findViewById(R.id.joinStatusTxt);
        discoveredList = findViewById(R.id.discoveredList);
        discoveryLoading = findViewById(R.id.discoveryLoading);
        localNameEdit = findViewById(R.id.localNameEdit);
        hostGameBtn = findViewById(R.id.hostGameBtn);
        scanQrBtn = findViewById(R.id.scanQrBtn);
        viewMatchBoardBtn = findViewById(R.id.viewMatchBoardBtn);

        com.google.android.material.appbar.MaterialToolbar topAppBar = findViewById(R.id.topAppBar);
        if (topAppBar != null) {
            topAppBar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        }

        String savedName = getSharedPreferences("GameSettings", MODE_PRIVATE).getString("Player1_Name", "Player 1");
        if (localNameEdit != null) {
            localNameEdit.setText(savedName);
            localNameEdit.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void afterTextChanged(Editable s) {
                    String newName = s.toString().trim();
                    if (!newName.isEmpty()) {
                        getSharedPreferences("GameSettings", MODE_PRIVATE).edit()
                                .putString("Player1_Name", newName)
                                .apply();
                        if (nearbyManager != null) {
                            nearbyManager.setLocalPlayerName(newName);
                        }
                        if (socketP2PManager != null) {
                            socketP2PManager.setLocalName(newName);
                        }
                        if (tournamentManager != null && tournamentManager.isHostHub()) {
                            tournamentManager.updateLocalHostName(newName);
                        }
                    }
                }
            });
        }

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, discoveredLabels);
        if (discoveredList != null) {
            discoveredList.setAdapter(adapter);
            discoveredList.setOnItemClickListener((parent, view, position, id) -> {
                if (position >= 0 && position < discoveredPeers.size()) {
                    connectToDiscoveredPeer(discoveredPeers.get(position));
                }
            });
        }

        if (hostGameBtn != null) {
            hostGameBtn.setOnClickListener(v -> startHosting1v1());
        }

        if (scanQrBtn != null) {
            scanQrBtn.setOnClickListener(v -> {
                if (hasCameraPermission() && hasLocalNetworkPermission()) {
                    showScanQrBottomSheet();
                } else {
                    pendingAction = PendingAction.SCAN_QR;
                    requestPermissionLauncher.launch(getScanQrPermissions());
                }
            });
        }

        if (viewMatchBoardBtn != null) {
            viewMatchBoardBtn.setOnClickListener(v -> {
                if (tournamentManager != null) {
                    showTournamentBoardBottomSheet();
                } else {
                    startTournamentHosting();
                }
            });
        }

        if (hasNearbyPermissions()) {
            startDiscovery();
        } else {
            if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
            if (joinStatusTxt != null) {
                joinStatusTxt.setText("Grant Nearby permissions to auto-discover, or use Host / Scan QR");
            }
            checkNearbyPermissionsAndExplain();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        launchedGameScreen = false;
        if (activeScanView != null && activeScanBottomSheet != null && activeScanBottomSheet.isShowing()) {
            activeScanView.resume();
        }
        tournamentManager = GameConnection.getTournamentInstance();
        if (tournamentManager != null) {
            attachTournamentBracketListener();
            tournamentManager.notifyReturnedToBracket();
            showTournamentBoardBottomSheet();
            renderTournamentState(tournamentManager.getSnapshot());
            renderLiveBoard(tournamentManager.getPreferredLiveBoardForLocalPlayer());
        } else {
            dismissDialogSafely(activeTournamentSheet);
        }
    }

    @Override
    protected void onPause() {
        if (activeScanView != null) {
            activeScanView.pause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        isHostingSession = false;
        dismissDialogSafely(activeHostQrSheet);
        dismissDialogSafely(activeScanBottomSheet);
        dismissDialogSafely(activeTournamentSheet);
        if (isFinishing() && !launchedGameScreen) {
            GameConnection.clearAll();
        }
        super.onDestroy();
    }

    private String getLocalPlayerName() {
        String name = (localNameEdit != null && localNameEdit.getText() != null)
                ? localNameEdit.getText().toString().trim() : "";
        return name.isEmpty() ? "Player 1" : name;
    }

    private void startDiscovery() {
        if (!hasNearbyPermissions()) return;

        isHostingSession = false;
        isTournamentFlow = false;
        String localName = getLocalPlayerName();
        initNearby(localName);

        discoveredPeers.clear();
        discoveredLabels.clear();
        if (adapter != null) adapter.notifyDataSetChanged();

        if (nearbyManager != null) {
            nearbyManager.stopAdvertising();
            nearbyManager.startDiscovery();
        }
        if (joinStatusTxt != null) joinStatusTxt.setText("Nearby Host Games");
        if (discoveryLoading != null) discoveryLoading.setVisibility(View.VISIBLE);
    }

    private void startHosting1v1() {
        if (!hasLocalNetworkPermission()) {
            pendingAction = PendingAction.HOST_1V1;
            requestPermissionLauncher.launch(getNearbyPermissions());
            return;
        }
        GameConnection.clearTournament();
        tournamentManager = null;
        isHostingSession = true;
        isTournamentFlow = false;
        latestQrPayload = null;

        String localName = getLocalPlayerName();
        initSocketP2P(localName);
        socketP2PManager.startHostServerAsync(this, 1, false);

        if (hasNearbyPermissions()) {
            initNearby(localName);
            nearbyManager.stopDiscovery();
            nearbyManager.startAdvertising(1, false);
        }

        if (discoveryLoading != null) discoveryLoading.setVisibility(View.VISIBLE);
        if (joinStatusTxt != null) joinStatusTxt.setText("Hosting 1v1 game — waiting for peer...");
    }

    private void startTournamentHosting() {
        if (!hasLocalNetworkPermission()) {
            pendingAction = PendingAction.HOST_TOURNAMENT;
            requestPermissionLauncher.launch(getNearbyPermissions());
            return;
        }
        isHostingSession = true;
        isTournamentFlow = true;
        latestQrPayload = null;

        String localName = getLocalPlayerName();
        tournamentManager = GameConnection.createTournamentHost(localName);
        attachTournamentBracketListener();

        initSocketP2P(localName);
        socketP2PManager.startHostServerAsync(this, 3, true);

        if (hasNearbyPermissions()) {
            initNearby(localName);
            nearbyManager.stopDiscovery();
            nearbyManager.startAdvertising(3, true);
        }

        showTournamentBoardBottomSheet();
        renderTournamentState(tournamentManager.getSnapshot());
    }

    private void stopHostingAndResumeDiscovery() {
        isHostingSession = false;
        isTournamentFlow = false;
        latestQrPayload = null;
        if (socketP2PManager != null) {
            socketP2PManager.stopAll();
        }
        if (nearbyManager != null) {
            nearbyManager.stopAll();
        }
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (hasNearbyPermissions()) {
            startDiscovery();
        } else {
            if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
            if (joinStatusTxt != null) joinStatusTxt.setText("Ready — Host Game or Scan QR");
        }
    }

    private void connectToDiscoveredPeer(DiscoveredPeer peer) {
        isHostingSession = false;
        isTournamentFlow = peer.isTournament;
        latestQrPayload = null;

        if (socketP2PManager != null) {
            socketP2PManager.stopAll();
        }
        dismissDialogSafely(activeHostQrSheet);

        String localName = getLocalPlayerName();
        if (isTournamentFlow) {
            tournamentManager = GameConnection.createTournamentClient(localName);
            attachTournamentBracketListener();
        } else {
            GameConnection.clearTournament();
            tournamentManager = null;
        }

        if (joinStatusTxt != null) joinStatusTxt.setText("Connecting to " + peer.displayName + "...");
        if (discoveryLoading != null) discoveryLoading.setVisibility(View.VISIBLE);

        initNearby(localName);
        nearbyManager.requestConnection(peer.endpointId);
    }

    private void onTargetScanned(String scannedPayload) {
        if (scannedPayload == null || scannedPayload.trim().isEmpty()) return;

        SocketP2PManager.QrEndpoint endpoint = SocketP2PManager.parseQrPayload(scannedPayload);
        if (endpoint == null) {
            Toast.makeText(this, "Invalid QR code. Scan a valid host QR code.", Toast.LENGTH_LONG).show();
            return;
        }

        isHostingSession = false;
        isTournamentFlow = endpoint.isTournament;
        latestQrPayload = null;

        if (nearbyManager != null) {
            nearbyManager.stopAll();
        }
        dismissDialogSafely(activeHostQrSheet);

        String localName = getLocalPlayerName();
        if (isTournamentFlow) {
            tournamentManager = GameConnection.createTournamentClient(localName);
            attachTournamentBracketListener();
        } else {
            GameConnection.clearTournament();
            tournamentManager = null;
        }

        if (discoveryLoading != null) discoveryLoading.setVisibility(View.VISIBLE);
        initSocketP2P(localName);
        socketP2PManager.connectToHost(this, scannedPayload.trim());
    }

    private void showHostQrBottomSheet(String localName, String qrPayload, boolean forTournament) {
        if (isFinishing() || isDestroyed()) return;
        try {
            dismissDialogSafely(activeHostQrSheet);

            BottomSheetDialog dialog = new BottomSheetDialog(this);
            View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_qr, null);

            TextView titleTxt = sheetView.findViewById(R.id.qrTitleTxt);
            TextView statusTxt = sheetView.findViewById(R.id.qrHostStatusTxt);
            ImageView qrImg = sheetView.findViewById(R.id.qrCodeImgModal);
            Button closeBtn = sheetView.findViewById(R.id.qrCloseBtn);

            if (titleTxt != null) {
                titleTxt.setText(forTournament ? "Tournament Invite QR" : "Host Room QR Code");
            }
            if (statusTxt != null) {
                statusTxt.setText(forTournament ? "Tournament Host: " + localName : "Hosting as " + localName);
            }

            if (qrImg != null) {
                try {
                    BarcodeEncoder barcodeEncoder = new BarcodeEncoder();
                    Bitmap bitmap = barcodeEncoder.encodeBitmap(qrPayload, BarcodeFormat.QR_CODE, 450, 450);
                    qrImg.setImageBitmap(bitmap);
                } catch (WriterException e) {
                    Log.e(TAG, "QR generation failed", e);
                }
            }

            if (closeBtn != null) {
                closeBtn.setOnClickListener(v -> dialog.dismiss());
            }

            dialog.setOnCancelListener(d -> {
                if (!forTournament && !launchedGameScreen && isHostingSession) {
                    stopHostingAndResumeDiscovery();
                }
            });
            dialog.setOnDismissListener(d -> {
                if (!forTournament && !launchedGameScreen && isHostingSession && activeHostQrSheet == dialog) {
                    stopHostingAndResumeDiscovery();
                }
                if (activeHostQrSheet == dialog) {
                    activeHostQrSheet = null;
                }
            });

            activeHostQrSheet = dialog;
            dialog.setContentView(sheetView);
            dialog.show();
        } catch (Exception e) {
            Log.e(TAG, "Failed showing host QR bottom sheet", e);
        }
    }

    private void showScanQrBottomSheet() {
        try {
            dismissDialogSafely(activeScanBottomSheet);
            BottomSheetDialog dialog = new BottomSheetDialog(this);
            View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_scan, null);

            DecoratedBarcodeView scannerView = sheetView.findViewById(R.id.bottomSheetScannerView);
            Button cancelBtn = sheetView.findViewById(R.id.scanCancelBtn);

            if (scannerView != null) {
                if (scannerView.getStatusView() != null) {
                    scannerView.getStatusView().setVisibility(View.GONE);
                }
                scannerView.setStatusText("");
                scannerView.decodeSingle(new BarcodeCallback() {
                    @Override
                    public void barcodeResult(BarcodeResult result) {
                        if (result.getText() != null) {
                            runOnUiThread(() -> {
                                scannerView.pause();
                                dialog.dismiss();
                                onTargetScanned(result.getText());
                            });
                        }
                    }

                    @Override
                    public void possibleResultPoints(List<ResultPoint> resultPoints) {}
                });
                activeScanView = scannerView;
            }

            dialog.setOnShowListener(d -> {
                if (scannerView != null) scannerView.resume();
            });
            dialog.setOnDismissListener(d -> {
                if (scannerView != null) scannerView.pause();
                if (activeScanView == scannerView) activeScanView = null;
                if (activeScanBottomSheet == dialog) activeScanBottomSheet = null;
            });

            if (cancelBtn != null) {
                cancelBtn.setOnClickListener(v -> dialog.dismiss());
            }

            activeScanBottomSheet = dialog;
            dialog.setContentView(sheetView);
            dialog.show();
        } catch (Exception e) {
            ScanOptions options = new ScanOptions();
            options.setPrompt("Scan Host's QR Code");
            options.setBeepEnabled(true);
            barcodeLauncher.launch(options);
        }
    }

    private void showTournamentBoardBottomSheet() {
        if (isFinishing() || isDestroyed()) return;
        if (activeTournamentSheet != null && activeTournamentSheet.isShowing()) {
            return;
        }
        try {
            BottomSheetDialog dialog = new BottomSheetDialog(this);
            dialog.setCancelable(false);
            View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_tournament_board, null);

            tournamentStatusTxt = sheetView.findViewById(R.id.tournamentStatusTxt);
            tournamentRosterTxt = sheetView.findViewById(R.id.tournamentRosterTxt);
            tournamentWatchCard = sheetView.findViewById(R.id.tournamentWatchCard);
            watchMatchTitleTxt = sheetView.findViewById(R.id.watchMatchTitleTxt);
            watchMatchTurnTxt = sheetView.findViewById(R.id.watchMatchTurnTxt);
            watchLiveBoard = sheetView.findViewById(R.id.watchLiveBoard);
            tournamentMatchListView = sheetView.findViewById(R.id.tournamentMatchList);
            tournamentShowQrBtn = sheetView.findViewById(R.id.tournamentShowQrBtn);
            tournamentStartBtn = sheetView.findViewById(R.id.tournamentStartBtn);
            tournamentCloseBtn = sheetView.findViewById(R.id.tournamentCloseBtn);

            tournamentAdapter = new TournamentAdapter(bracketRows);
            if (tournamentMatchListView != null) {
                tournamentMatchListView.setAdapter(tournamentAdapter);
            }

            if (tournamentShowQrBtn != null) {
                tournamentShowQrBtn.setOnClickListener(v -> {
                    if (latestQrPayload != null) {
                        showHostQrBottomSheet(getLocalPlayerName(), latestQrPayload, true);
                    } else {
                        Toast.makeText(this, "Connect to Wi-Fi or Hotspot for QR invite (Nearby discovery is active)", Toast.LENGTH_SHORT).show();
                    }
                });
            }

            if (tournamentStartBtn != null) {
                tournamentStartBtn.setOnClickListener(v -> {
                    if (tournamentManager != null && tournamentManager.canStartTournament()) {
                        if (socketP2PManager != null) socketP2PManager.stopAcceptingNewClients();
                        if (nearbyManager != null) nearbyManager.stopAdvertising();
                        tournamentManager.startTournament();
                    }
                });
            }

            if (tournamentCloseBtn != null) {
                tournamentCloseBtn.setOnClickListener(v -> confirmAndLeaveTournament());
            }

            activeTournamentSheet = dialog;
            dialog.setContentView(sheetView);
            dialog.show();

            if (tournamentManager != null) {
                renderTournamentState(tournamentManager.getSnapshot());
                renderLiveBoard(tournamentManager.getPreferredLiveBoardForLocalPlayer());
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed showing tournament sheet", e);
        }
    }

    private void confirmAndLeaveTournament() {
        if (tournamentManager == null) {
            dismissDialogSafely(activeTournamentSheet);
            return;
        }
        TournamentManager.Phase phase = tournamentManager.getSnapshot().phase;
        if (phase == TournamentManager.Phase.COMPLETED) {
            leaveTournamentCleanup();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Leave Tournament?")
                .setMessage(tournamentManager.isHostHub()
                        ? "Leaving will end the tournament for all connected players."
                        : "Are you sure you want to leave the tournament?")
                .setPositiveButton("Leave", (d, w) -> leaveTournamentCleanup())
                .setNegativeButton("Stay", null)
                .show();
    }

    private void leaveTournamentCleanup() {
        if (tournamentManager != null) {
            tournamentManager.setBracketListener(null);
            if (tournamentManager.isHostHub()) {
                tournamentManager.closeTournament("Host ended the tournament");
            }
        }
        tournamentManager = null;
        dismissDialogSafely(activeTournamentSheet);
        dismissDialogSafely(activeHostQrSheet);
        GameConnection.clearAll();
        isHostingSession = false;
        isTournamentFlow = false;
        latestQrPayload = null;
        if (hasNearbyPermissions()) {
            startDiscovery();
        }
    }

    private void renderTournamentState(TournamentManager.TournamentSnapshot snap) {
        if (snap == null) return;
        bracketRows.clear();
        bracketRows.add(snap.m1);
        bracketRows.add(snap.m2);
        bracketRows.add(snap.finals);
        if (tournamentAdapter != null) tournamentAdapter.notifyDataSetChanged();

        StringBuilder roster = new StringBuilder();
        for (int i = 0; i < snap.players.size(); i++) {
            TournamentManager.PlayerSlot slot = snap.players.get(i);
            if (i > 0) roster.append(" • ");
            roster.append(slot.peerId).append(": ").append(slot.connected ? slot.name : "Waiting...");
        }
        if (tournamentRosterTxt != null) {
            tournamentRosterTxt.setText(roster.toString());
        }

        boolean isHostHub = tournamentManager != null && tournamentManager.isHostHub();
        int count = snap.getConnectedCount();

        if (tournamentStatusTxt != null) {
            switch (snap.phase) {
                case LOBBY:
                    if (count < 3) {
                        tournamentStatusTxt.setText("Lobby (" + count + "/4 Players) — Need at least 3 players");
                    } else if (count == 3) {
                        tournamentStatusTxt.setText("3 Players Ready (P3 gets Bye & watches M1!) or wait for 4th");
                    } else {
                        tournamentStatusTxt.setText("All 4 Players Ready — Start Semifinals!");
                    }
                    break;
                case SEMIFINALS:
                    tournamentStatusTxt.setText("Semifinals in progress — watch live below while waiting!");
                    break;
                case FINALS:
                    tournamentStatusTxt.setText("FINALS LIVE: " + snap.finals.player1Name + " vs " + snap.finals.player2Name);
                    break;
                case COMPLETED:
                    tournamentStatusTxt.setText("CHAMPION: " + snap.championName + "!");
                    break;
            }
        }

        if (tournamentShowQrBtn != null) {
            tournamentShowQrBtn.setVisibility(isHostHub && snap.phase == TournamentManager.Phase.LOBBY ? View.VISIBLE : View.GONE);
        }
        if (tournamentStartBtn != null) {
            boolean showStart = isHostHub && snap.phase == TournamentManager.Phase.LOBBY;
            tournamentStartBtn.setVisibility(showStart ? View.VISIBLE : View.GONE);
            tournamentStartBtn.setEnabled(tournamentManager != null && tournamentManager.canStartTournament());
            tournamentStartBtn.setText(count == 3 ? "Start (3P)" : "Start (4P)");
        }
        if (tournamentCloseBtn != null) {
            tournamentCloseBtn.setText(snap.phase == TournamentManager.Phase.COMPLETED ? "Done" : "Leave");
        }
        if (snap.phase != TournamentManager.Phase.LOBBY) {
            dismissDialogSafely(activeHostQrSheet);
        }
        if (snap.phase == TournamentManager.Phase.COMPLETED && tournamentWatchCard != null) {
            // Keep final winning board visible if one is shown
        }
    }

    private void renderLiveBoard(TournamentManager.LiveBoardState liveBoard) {
        if (tournamentWatchCard == null || watchLiveBoard == null) return;
        if (liveBoard == null) {
            tournamentWatchCard.setVisibility(View.GONE);
            return;
        }
        tournamentWatchCard.setVisibility(View.VISIBLE);
        if (watchMatchTitleTxt != null) {
            watchMatchTitleTxt.setText("LIVE " + liveBoard.matchId + ": " + liveBoard.player1Name + " (X) vs " + liveBoard.player2Name + " (O)");
        }
        if (watchMatchTurnTxt != null) {
            if (liveBoard.winType != null && liveBoard.winType.length >= 3 && liveBoard.winType[2] != -1) {
                watchMatchTurnTxt.setText("Match Finished!");
            } else {
                String activePlayer = liveBoard.turnPlayer == 1 ? liveBoard.player1Name : liveBoard.player2Name;
                watchMatchTurnTxt.setText(activePlayer + "'s Turn");
            }
        }
        watchLiveBoard.setReadOnlyBoard(liveBoard.board, liveBoard.winType);
    }

    private class TournamentAdapter extends BaseAdapter {
        private final List<TournamentManager.MatchBracketInfo> list;

        TournamentAdapter(List<TournamentManager.MatchBracketInfo> list) {
            this.list = list;
        }

        @Override
        public int getCount() {
            return list.size();
        }

        @Override
        public Object getItem(int position) {
            return list.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(P2PSetupActivity.this)
                        .inflate(R.layout.item_tournament_match, parent, false);
            }

            TournamentManager.MatchBracketInfo match = list.get(position);
            TextView matchLabel = convertView.findViewById(R.id.matchNumberTxt);
            TextView p1Txt = convertView.findViewById(R.id.player1Txt);
            TextView p2Txt = convertView.findViewById(R.id.player2Txt);
            TextView statusBadge = convertView.findViewById(R.id.matchStatusBadge);

            if (matchLabel != null) matchLabel.setText(match.matchId);
            if (p1Txt != null) p1Txt.setText(match.player1Name);
            if (p2Txt != null) p2Txt.setText(match.player2Name);
            if (statusBadge != null) {
                if ("DONE".equals(match.status) && !match.winnerId.isEmpty() && tournamentManager != null) {
                    statusBadge.setText("WON: " + tournamentManager.getPlayerName(match.winnerId));
                } else {
                    statusBadge.setText(match.status);
                }
            }
            return convertView;
        }
    }

    private void attachTournamentBracketListener() {
        if (tournamentManager == null) return;
        tournamentManager.setBracketListener(new TournamentManager.BracketListener() {
            @Override
            public void onStateUpdated(TournamentManager.TournamentSnapshot snapshot) {
                runOnUiThread(() -> {
                    if (!launchedGameScreen && (activeTournamentSheet == null || !activeTournamentSheet.isShowing())) {
                        showTournamentBoardBottomSheet();
                    }
                    renderTournamentState(snapshot);
                    renderLiveBoard(tournamentManager != null ? tournamentManager.getPreferredLiveBoardForLocalPlayer() : null);
                });
            }

            @Override
            public void onLaunchMatch(String matchId, String xPeerId, String oPeerId, String xName, String oName) {
                runOnUiThread(() -> {
                    if (tournamentManager == null || launchedGameScreen) return;
                    String myPeerId = tournamentManager.getLocalPeerId();
                    boolean amX = myPeerId != null && myPeerId.equals(xPeerId);
                    String opponentName = amX ? oName : xName;

                    launchedGameScreen = true;
                    dismissDialogSafely(activeHostQrSheet);
                    GameConnection.setActiveSession(GameConnection.ActiveTransport.TOURNAMENT, matchId, opponentName);

                    Intent intent = new Intent(P2PSetupActivity.this, Gamedisplay.class);
                    intent.putExtra("P2P_Mode", true);
                    intent.putExtra("Tournament_Mode", true);
                    intent.putExtra("Match_Id", matchId);
                    intent.putExtra("Is_Host", amX);
                    intent.putExtra("Peer_Name", opponentName);
                    intent.putExtra("Local_Peer_Id", myPeerId);
                    intent.putExtra("Opponent_Peer_Id", amX ? oPeerId : xPeerId);
                    TransitionManager.start(P2PSetupActivity.this, intent);
                });
            }

            @Override
            public void onLiveBoardUpdated(TournamentManager.LiveBoardState liveBoard) {
                runOnUiThread(() -> renderLiveBoard(liveBoard));
            }

            @Override
            public void onTournamentClosed(String reason) {
                runOnUiThread(() -> {
                    Toast.makeText(P2PSetupActivity.this, reason, Toast.LENGTH_LONG).show();
                    dismissDialogSafely(activeTournamentSheet);
                    dismissDialogSafely(activeHostQrSheet);
                    tournamentManager = null;
                    GameConnection.clearAll();
                    if (hasNearbyPermissions()) {
                        startDiscovery();
                    }
                });
            }
        });
    }

    private void initSocketP2P(String localName) {
        socketP2PManager = GameConnection.getSocketInstance(localName, new SocketP2PManager.SocketP2PListener() {
            @Override
            public void onServerStarted(String qrPayload) {
                runOnUiThread(() -> {
                    latestQrPayload = qrPayload;
                    if (isTournamentFlow) {
                        if (joinStatusTxt != null) joinStatusTxt.setText("Tournament room open (QR & Nearby)");
                        if (activeTournamentSheet == null || !activeTournamentSheet.isShowing()) {
                            showTournamentBoardBottomSheet();
                        }
                    } else {
                        showHostQrBottomSheet(localName, qrPayload, false);
                        if (joinStatusTxt != null) joinStatusTxt.setText("Hosting 1v1 on Wi-Fi & Nearby...");
                    }
                });
            }

            @Override
            public void onQrUnavailable(String reason) {
                runOnUiThread(() -> {
                    latestQrPayload = null;
                    if (joinStatusTxt != null) joinStatusTxt.setText(reason);
                    Toast.makeText(P2PSetupActivity.this, reason, Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onTargetIdentified(String targetInfo, boolean isTournament) {
                runOnUiThread(() -> {
                    if (joinStatusTxt != null) joinStatusTxt.setText(targetInfo);
                });
            }

            @Override
            public void onConnected(String clientId, String peerName) {
                runOnUiThread(() -> {
                    if (isTournamentFlow && tournamentManager != null) {
                        TournamentManager.PeerTransport socketTransport =
                                (id, msg) -> {
                                    if (socketP2PManager != null) socketP2PManager.sendMessage(id, msg);
                                };
                        if (tournamentManager.isHostHub()) {
                            tournamentManager.registerRemoteClient(clientId, peerName, socketTransport);
                        } else {
                            if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                            tournamentManager.setHostTransport(clientId, socketTransport);
                            showTournamentBoardBottomSheet();
                        }
                        return;
                    }

                    // 1v1 Socket match connected: stop Nearby so it doesn't interfere.
                    if (nearbyManager != null) {
                        nearbyManager.stopAll();
                    }
                    launchedGameScreen = true;
                    dismissDialogSafely(activeHostQrSheet);
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    GameConnection.setActiveSession(GameConnection.ActiveTransport.SOCKET, clientId, peerName);

                    Intent intent = new Intent(P2PSetupActivity.this, Gamedisplay.class);
                    intent.putExtra("P2P_Mode", true);
                    intent.putExtra("Is_Host", isHostingSession);
                    intent.putExtra("Peer_Name", peerName);
                    TransitionManager.start(P2PSetupActivity.this, intent);
                    finish();
                });
            }

            @Override
            public void onDisconnected(String clientId) {
                runOnUiThread(() -> {
                    if (tournamentManager != null) {
                        tournamentManager.onTransportDisconnected(clientId);
                        return;
                    }
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    if (joinStatusTxt != null) joinStatusTxt.setText("Disconnected");
                });
            }

            @Override
            public void onMessageReceived(String clientId, String message) {
                if (tournamentManager != null) {
                    tournamentManager.onTransportMessage(clientId, message);
                }
            }

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    if (joinStatusTxt != null) joinStatusTxt.setText(error);
                    Toast.makeText(P2PSetupActivity.this, error, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void initNearby(String localName) {
        nearbyManager = GameConnection.getNearbyInstance(this, localName, new NearbyManager.NearbyListener() {
            @Override
            public void onConnected(String endpointId, String peerName) {
                runOnUiThread(() -> {
                    if (isTournamentFlow && tournamentManager != null) {
                        TournamentManager.PeerTransport nearbyTransport =
                                (id, msg) -> {
                                    if (nearbyManager != null) nearbyManager.sendMessage(id, msg);
                                };
                        if (tournamentManager.isHostHub()) {
                            tournamentManager.registerRemoteClient(endpointId, peerName, nearbyTransport);
                        } else {
                            if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                            tournamentManager.setHostTransport(endpointId, nearbyTransport);
                            showTournamentBoardBottomSheet();
                        }
                        return;
                    }

                    // 1v1 Nearby match connected: stop Socket server so port 8888 is freed.
                    if (socketP2PManager != null) {
                        socketP2PManager.stopAll();
                    }
                    launchedGameScreen = true;
                    dismissDialogSafely(activeHostQrSheet);
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    GameConnection.setActiveSession(GameConnection.ActiveTransport.NEARBY, endpointId, peerName);

                    Intent intent = new Intent(P2PSetupActivity.this, Gamedisplay.class);
                    intent.putExtra("P2P_Mode", true);
                    intent.putExtra("Is_Host", isHostingSession);
                    intent.putExtra("Peer_Name", peerName);
                    TransitionManager.start(P2PSetupActivity.this, intent);
                    finish();
                });
            }

            @Override
            public void onDisconnected(String endpointId) {
                runOnUiThread(() -> {
                    if (tournamentManager != null) {
                        tournamentManager.onTransportDisconnected(endpointId);
                        return;
                    }
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    if (joinStatusTxt != null) joinStatusTxt.setText("Disconnected");
                });
            }

            @Override
            public void onMessageReceived(String endpointId, String message) {
                if (tournamentManager != null) {
                    tournamentManager.onTransportMessage(endpointId, message);
                }
            }

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    if (joinStatusTxt != null) {
                        if (isHostingSession && latestQrPayload != null) {
                            joinStatusTxt.setText("QR Host active (Nearby unavailable)");
                        } else {
                            joinStatusTxt.setText(error);
                        }
                    }
                    if (!(isHostingSession && latestQrPayload != null)) {
                        Toast.makeText(P2PSetupActivity.this, error, Toast.LENGTH_SHORT).show();
                    }
                    Log.w(TAG, "Nearby error: " + error);
                });
            }

            @Override
            public void onEndpointFound(String endpointId, String rawEndpointName) {
                runOnUiThread(() -> {
                    boolean isTourn = NearbyManager.isTournamentEndpoint(rawEndpointName);
                    String cleanName = NearbyManager.stripEndpointPrefix(rawEndpointName);
                    for (int i = 0; i < discoveredPeers.size(); i++) {
                        if (discoveredPeers.get(i).endpointId.equals(endpointId)) {
                            discoveredPeers.set(i, new DiscoveredPeer(endpointId, cleanName, isTourn));
                            discoveredLabels.set(i, discoveredPeers.get(i).getLabel());
                            if (adapter != null) adapter.notifyDataSetChanged();
                            return;
                        }
                    }
                    DiscoveredPeer peer = new DiscoveredPeer(endpointId, cleanName, isTourn);
                    discoveredPeers.add(peer);
                    discoveredLabels.add(peer.getLabel());
                    if (adapter != null) adapter.notifyDataSetChanged();
                });
            }

            @Override
            public void onEndpointLost(String endpointId) {
                runOnUiThread(() -> {
                    for (int i = 0; i < discoveredPeers.size(); i++) {
                        if (discoveredPeers.get(i).endpointId.equals(endpointId)) {
                            discoveredPeers.remove(i);
                            discoveredLabels.remove(i);
                            if (adapter != null) adapter.notifyDataSetChanged();
                            break;
                        }
                    }
                });
            }
        });
    }

    private void dismissDialogSafely(BottomSheetDialog dialog) {
        if (dialog != null && dialog.isShowing() && !isFinishing() && !isDestroyed()) {
            try {
                dialog.dismiss();
            } catch (Exception ignored) {}
        }
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasLocalNetworkPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_LOCAL_NETWORK)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private String[] getScanQrPermissions() {
        ArrayList<String> permissionsList = new ArrayList<>();
        permissionsList.add(Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            permissionsList.add(Manifest.permission.ACCESS_LOCAL_NETWORK);
        }
        return permissionsList.toArray(new String[0]);
    }

    private boolean hasNearbyPermissions() {
        for (String p : getNearbyPermissions()) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private String[] getNearbyPermissions() {
        ArrayList<String> permissionsList = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            permissionsList.add(Manifest.permission.BLUETOOTH_SCAN);
            permissionsList.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            permissionsList.add(Manifest.permission.BLUETOOTH_CONNECT);
            permissionsList.add(Manifest.permission.NEARBY_WIFI_DEVICES);
            permissionsList.add(Manifest.permission.ACCESS_LOCAL_NETWORK);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsList.add(Manifest.permission.BLUETOOTH_SCAN);
            permissionsList.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            permissionsList.add(Manifest.permission.BLUETOOTH_CONNECT);
            permissionsList.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionsList.add(Manifest.permission.BLUETOOTH_SCAN);
            permissionsList.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            permissionsList.add(Manifest.permission.BLUETOOTH_CONNECT);
            permissionsList.add(Manifest.permission.ACCESS_FINE_LOCATION);
        } else {
            permissionsList.add(Manifest.permission.ACCESS_FINE_LOCATION);
            permissionsList.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        return permissionsList.toArray(new String[0]);
    }

    private void checkNearbyPermissionsAndExplain() {
        if (hasNearbyPermissions()) return;

        new AlertDialog.Builder(this)
                .setTitle("Nearby Permissions")
                .setMessage("Grant Bluetooth & Nearby Devices permissions to discover nearby players automatically, or skip to connect using Wi-Fi QR codes.")
                .setPositiveButton("Grant", (d, w) -> {
                    pendingAction = PendingAction.DISCOVERY;
                    requestPermissionLauncher.launch(getNearbyPermissions());
                })
                .setNegativeButton("Use Wi-Fi QR", null)
                .show();
    }
}
