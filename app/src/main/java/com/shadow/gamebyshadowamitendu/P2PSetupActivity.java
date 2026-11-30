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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class P2PSetupActivity extends AppCompatActivity {

    private TextView joinStatusTxt;
    private ListView discoveredList;
    private ProgressBar discoveryLoading;
    private TextInputEditText localNameEdit;
    private Button hostGameBtn, scanQrBtn, viewMatchBoardBtn;

    private NearbyManager nearbyManager;
    private SocketP2PManager socketP2PManager;
    private boolean isHosting = false;
    private BottomSheetDialog activeHostBottomSheet;

    private final ArrayList<String> deviceNames = new ArrayList<>();
    private final Map<String, String> endpointMap = new HashMap<>();
    private ArrayAdapter<String> adapter;

    public static class TournamentMatch {
        public String matchLabel;
        public String player1;
        public String player2;
        public String status;

        public TournamentMatch(String matchLabel, String player1, String player2, String status) {
            this.matchLabel = matchLabel;
            this.player1 = player1;
            this.player2 = player2;
            this.status = status;
        }
    }

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher = registerForActivityResult(new ScanContract(),
            result -> {
                if (result.getContents() != null) {
                    onTargetScanned(result.getContents());
                }
            });

    private final ActivityResultLauncher<String[]> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean allGranted = true;
                for (Boolean granted : result.values()) {
                    if (!granted) {
                        allGranted = false;
                        break;
                    }
                }
                if (!allGranted) {
                    Toast.makeText(this, "Camera & Network permissions are required", Toast.LENGTH_LONG).show();
                } else {
                    if (isHosting) {
                        startHosting();
                    } else {
                        showScanQrBottomSheet();
                    }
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
                public void onTextChanged(CharSequence s, int start, int before, int count) {}

                @Override
                public void afterTextChanged(Editable s) {
                    String newName = s.toString().trim();
                    if (!newName.isEmpty()) {
                        getSharedPreferences("GameSettings", MODE_PRIVATE).edit()
                                .putString("Player1_Name", newName)
                                .apply();
                    }
                }
            });
        }

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, deviceNames);
        if (discoveredList != null) {
            discoveredList.setAdapter(adapter);
            discoveredList.setOnItemClickListener((parent, view, position, id) -> {
                if (position < deviceNames.size()) {
                    String name = deviceNames.get(position);
                    String eid = endpointMap.get(name);
                    if (eid != null && nearbyManager != null) {
                        if (joinStatusTxt != null) joinStatusTxt.setText("Connecting to " + name + "...");
                        nearbyManager.requestConnection(eid);
                    }
                }
            });
        }

        if (hostGameBtn != null) {
            hostGameBtn.setOnClickListener(v -> {
                if (hasAllPermissions()) {
                    startHosting();
                } else {
                    isHosting = true;
                    requestPermissionLauncher.launch(getRequiredPermissions());
                }
            });
        }

        if (scanQrBtn != null) {
            scanQrBtn.setOnClickListener(v -> {
                if (hasAllPermissions()) {
                    showScanQrBottomSheet();
                } else {
                    isHosting = false;
                    requestPermissionLauncher.launch(getRequiredPermissions());
                }
            });
        }

        if (viewMatchBoardBtn != null) {
            viewMatchBoardBtn.setOnClickListener(v -> showTournamentBoardBottomSheet());
        }

        if (hasAllPermissions()) {
            startDiscovery();
        } else {
            checkPermissionsAndExplain();
        }
    }

    private String getLocalPlayerName() {
        String name = (localNameEdit != null && localNameEdit.getText() != null) ? localNameEdit.getText().toString().trim() : "";
        return name.isEmpty() ? "Player 1" : name;
    }

    private void startHosting() {
        if (!hasAllPermissions()) {
            requestPermissionLauncher.launch(getRequiredPermissions());
            return;
        }

        isHosting = true;
        String localName = getLocalPlayerName();
        initSocketP2P(localName);
        socketP2PManager.startHostServerAsync(this);
    }

    private void startDiscovery() {
        if (!hasAllPermissions()) {
            return;
        }

        isHosting = false;
        String localName = getLocalPlayerName();
        initNearby(localName);

        deviceNames.clear();
        endpointMap.clear();
        if (adapter != null) adapter.notifyDataSetChanged();

        if (nearbyManager != null) nearbyManager.startDiscovery();
        if (joinStatusTxt != null) joinStatusTxt.setText("Nearby Host Games");
        if (discoveryLoading != null) discoveryLoading.setVisibility(View.VISIBLE);
    }

    private void showHostQrBottomSheet(String localName, String qrPayload) {
        try {
            BottomSheetDialog dialog = new BottomSheetDialog(this);
            View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_qr, null);

            TextView statusTxt = sheetView.findViewById(R.id.qrHostStatusTxt);
            ImageView qrImg = sheetView.findViewById(R.id.qrCodeImgModal);
            Button closeBtn = sheetView.findViewById(R.id.qrCloseBtn);

            if (statusTxt != null) statusTxt.setText("Hosting as " + localName);

            if (qrImg != null) {
                try {
                    BarcodeEncoder barcodeEncoder = new BarcodeEncoder();
                    Bitmap bitmap = barcodeEncoder.encodeBitmap(qrPayload, BarcodeFormat.QR_CODE, 450, 450);
                    qrImg.setImageBitmap(bitmap);
                } catch (WriterException e) {
                    e.printStackTrace();
                }
            }

            if (closeBtn != null) closeBtn.setOnClickListener(v -> dialog.dismiss());

            activeHostBottomSheet = dialog;
            dialog.setContentView(sheetView);
            dialog.show();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void showScanQrBottomSheet() {
        try {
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
                                dialog.dismiss();
                                onTargetScanned(result.getText());
                            });
                        }
                    }

                    @Override
                    public void possibleResultPoints(List<ResultPoint> resultPoints) {}
                });
                scannerView.resume();
            }

            dialog.setOnDismissListener(d -> {
                if (scannerView != null) {
                    scannerView.pause();
                }
            });

            if (cancelBtn != null) {
                cancelBtn.setOnClickListener(v -> dialog.dismiss());
            }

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
        try {
            BottomSheetDialog dialog = new BottomSheetDialog(this);
            View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_tournament_board, null);

            ListView matchList = sheetView.findViewById(R.id.tournamentMatchList);
            Button closeBtn = sheetView.findViewById(R.id.tournamentCloseBtn);

            ArrayList<TournamentMatch> matches = new ArrayList<>();
            String myName = getLocalPlayerName();

            if (deviceNames.isEmpty()) {
                matches.add(new TournamentMatch("M1", myName, "Local Host (Waiting)", "READY"));
                matches.add(new TournamentMatch("M2", "Peer Alpha", "Peer Beta", "STANDBY"));
                matches.add(new TournamentMatch("FINALS", "Winner M1", "Winner M2", "LOCKED"));
            } else {
                for (int i = 0; i < deviceNames.size(); i++) {
                    String p1 = (i == 0) ? myName : deviceNames.get(i - 1);
                    String p2 = deviceNames.get(i);
                    matches.add(new TournamentMatch("M" + (i + 1), p1, p2, i == 0 ? "READY" : "STANDBY"));
                }
                matches.add(new TournamentMatch("FINALS", "Semi Winner 1", "Semi Winner 2", "LOCKED"));
            }

            if (matchList != null) {
                matchList.setAdapter(new TournamentAdapter(matches, dialog));
            }

            if (closeBtn != null) {
                closeBtn.setOnClickListener(v -> dialog.dismiss());
            }

            dialog.setContentView(sheetView);
            dialog.show();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private class TournamentAdapter extends BaseAdapter {
        private final ArrayList<TournamentMatch> list;
        private final BottomSheetDialog dialog;

        public TournamentAdapter(ArrayList<TournamentMatch> list, BottomSheetDialog dialog) {
            this.list = list;
            this.dialog = dialog;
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

            TournamentMatch match = list.get(position);

            TextView matchLabel = convertView.findViewById(R.id.matchNumberTxt);
            TextView p1Txt = convertView.findViewById(R.id.player1Txt);
            TextView p2Txt = convertView.findViewById(R.id.player2Txt);
            TextView statusBadge = convertView.findViewById(R.id.matchStatusBadge);

            if (matchLabel != null) matchLabel.setText(match.matchLabel);
            if (p1Txt != null) p1Txt.setText(match.player1);
            if (p2Txt != null) p2Txt.setText(match.player2);
            if (statusBadge != null) statusBadge.setText(match.status);

            convertView.setOnClickListener(v -> {
                if ("READY".equalsIgnoreCase(match.status)) {
                    dialog.dismiss();
                    if (!deviceNames.isEmpty()) {
                        String targetEid = endpointMap.get(deviceNames.get(0));
                        if (targetEid != null && nearbyManager != null) {
                            nearbyManager.requestConnection(targetEid);
                        }
                    } else {
                        startHosting();
                    }
                }
            });

            return convertView;
        }
    }

    private void onTargetScanned(String scannedPayload) {
        if (scannedPayload == null || scannedPayload.trim().isEmpty()) return;
        isHosting = false;
        String localName = getLocalPlayerName();

        initSocketP2P(localName);
        socketP2PManager.connectToHost(this, scannedPayload.trim());
    }

    private void initSocketP2P(String localName) {
        socketP2PManager = GameConnection.getSocketInstance(localName, new SocketP2PManager.SocketP2PListener() {
            @Override
            public void onServerStarted(String qrPayload) {
                runOnUiThread(() -> {
                    showHostQrBottomSheet(localName, qrPayload);
                    if (joinStatusTxt != null) joinStatusTxt.setText("Hosting room on local network...");
                });
            }

            @Override
            public void onTargetIdentified(String targetInfo) {
                runOnUiThread(() -> {
                    if (joinStatusTxt != null) {
                        joinStatusTxt.setText(targetInfo); // Displays "Target: [Host Name]"
                    }
                });
            }

            @Override
            public void onConnected(String peerName) {
                runOnUiThread(() -> {
                    if (activeHostBottomSheet != null && activeHostBottomSheet.isShowing()) {
                        activeHostBottomSheet.dismiss();
                    }
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    Intent intent = new Intent(P2PSetupActivity.this, Gamedisplay.class);
                    intent.putExtra("P2P_Mode", true);
                    intent.putExtra("Is_Host", isHosting);
                    TransitionManager.start(P2PSetupActivity.this, intent);
                    finish();
                });
            }

            @Override
            public void onDisconnected() {
                runOnUiThread(() -> {
                    if (joinStatusTxt != null) joinStatusTxt.setText("Disconnected");
                });
            }

            @Override
            public void onMessageReceived(String message) {}

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    Toast.makeText(P2PSetupActivity.this, error, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void initNearby(String localName) {
        if (nearbyManager != null) nearbyManager.stopAll();

        nearbyManager = GameConnection.getNearbyInstance(this, localName, new NearbyManager.NearbyListener() {
            @Override
            public void onConnected(String endpointId) {
                runOnUiThread(() -> {
                    if (activeHostBottomSheet != null && activeHostBottomSheet.isShowing()) {
                        activeHostBottomSheet.dismiss();
                    }
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    Intent intent = new Intent(P2PSetupActivity.this, Gamedisplay.class);
                    intent.putExtra("P2P_Mode", true);
                    intent.putExtra("Is_Host", isHosting);
                    TransitionManager.start(P2PSetupActivity.this, intent);
                    finish();
                });
            }

            @Override
            public void onDisconnected() {
                runOnUiThread(() -> {
                    if (joinStatusTxt != null) joinStatusTxt.setText("Disconnected");
                });
            }

            @Override
            public void onMessageReceived(String message) {}

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    if (discoveryLoading != null) discoveryLoading.setVisibility(View.GONE);
                    Log.w("P2PSetupActivity", "Nearby error: " + error);
                });
            }

            @Override
            public void onEndpointFound(String endpointId, String endpointName) {
                runOnUiThread(() -> {
                    if (!endpointMap.containsKey(endpointName)) {
                        endpointMap.put(endpointName, endpointId);
                        deviceNames.add(endpointName);
                        if (adapter != null) adapter.notifyDataSetChanged();
                        updateMatchBoardVisibility();
                    }
                });
            }
        });
    }

    private void updateMatchBoardVisibility() {
        if (viewMatchBoardBtn != null) {
            if (deviceNames.size() >= 2) {
                viewMatchBoardBtn.setVisibility(View.VISIBLE);
            } else {
                viewMatchBoardBtn.setVisibility(View.GONE);
            }
        }
    }

    private boolean hasAllPermissions() {
        for (String p : getRequiredPermissions()) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private String[] getRequiredPermissions() {
        ArrayList<String> permissionsList = new ArrayList<>();
        permissionsList.add(Manifest.permission.CAMERA);
        permissionsList.add(Manifest.permission.ACCESS_FINE_LOCATION);
        permissionsList.add(Manifest.permission.ACCESS_COARSE_LOCATION);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsList.add(Manifest.permission.BLUETOOTH_SCAN);
            permissionsList.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            permissionsList.add(Manifest.permission.BLUETOOTH_CONNECT);
            permissionsList.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionsList.add(Manifest.permission.BLUETOOTH_SCAN);
            permissionsList.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            permissionsList.add(Manifest.permission.BLUETOOTH_CONNECT);
        }

        return permissionsList.toArray(new String[0]);
    }

    private void checkPermissionsAndExplain() {
        if (hasAllPermissions()) return;

        new AlertDialog.Builder(this)
                .setTitle("Permissions Needed")
                .setMessage("Nearby Multiplayer requires Camera, Bluetooth, Location, and Nearby Devices permissions to find and connect to other devices without internet.")
                .setPositiveButton("Grant Permissions", (d, w) -> requestPermissionLauncher.launch(getRequiredPermissions()))
                .setNegativeButton("Cancel", (d, w) -> finish())
                .show();
    }
}
