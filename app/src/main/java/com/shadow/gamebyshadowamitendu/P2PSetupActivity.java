package com.shadow.gamebyshadowamitendu;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.textfield.TextInputEditText;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.journeyapps.barcodescanner.BarcodeEncoder;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class P2PSetupActivity extends AppCompatActivity {

    private TextView statusTxt;
    private ListView discoveredList;
    private ProgressBar discoveryLoading;
    private TextInputEditText localNameEdit;
    private NearbyManager nearbyManager;
    private boolean isHosting = false;
    
    private final ArrayList<String> deviceNames = new ArrayList<>();
    private final Map<String, String> endpointMap = new HashMap<>();
    private ArrayAdapter<String> adapter;

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher = registerForActivityResult(new ScanContract(),
            result -> {
                if (result.getContents() != null) {
                    statusTxt.setText("Status: Verifying peer...");
                    nearbyManager.startDiscovery();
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
                    Toast.makeText(this, "Permissions required for P2P play", Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_p2p_setup);

        statusTxt = findViewById(R.id.statusTxt);
        discoveredList = findViewById(R.id.discoveredList);
        discoveryLoading = findViewById(R.id.discoveryLoading);
        localNameEdit = findViewById(R.id.localNameEdit);
        Button hostBtn = findViewById(R.id.hostBtn);
        Button joinBtn = findViewById(R.id.joinBtn);

        String savedName = getSharedPreferences("GameSettings", MODE_PRIVATE).getString("Player1_Name", "YOU");
        localNameEdit.setText(savedName);

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, deviceNames);
        discoveredList.setAdapter(adapter);

        checkPermissionsAndExplain();

        hostBtn.setOnClickListener(v -> {
            String name = localNameEdit.getText().toString().trim();
            if (name.isEmpty()) name = "Player 1";
            initNearby(name);
            showQRModal(name);
        });

        joinBtn.setOnClickListener(v -> {
            String name = localNameEdit.getText().toString().trim();
            if (name.isEmpty()) name = "Player 2";
            initNearby(name);
            startDiscoveryProcess();
        });

        findViewById(R.id.scanQrBtn).setOnClickListener(v -> {
            String name = localNameEdit.getText().toString().trim();
            if (name.isEmpty()) name = "Player 2";
            initNearby(name);
            startScanning();
        });
        
        discoveredList.setOnItemClickListener((parent, view, position, id) -> {
            String name = deviceNames.get(position);
            String eid = endpointMap.get(name);
            if (eid != null) {
                statusTxt.setText("Connecting to " + name + "...");
                nearbyManager.requestConnection(eid);
            }
        });
    }

    private void initNearby(String localName) {
        if (nearbyManager != null) nearbyManager.stopAll();
        
        nearbyManager = GameConnection.getNearbyInstance(this, localName, new NearbyManager.NearbyListener() {
            @Override
            public void onConnected(String endpointId) {
                runOnUiThread(() -> {
                    statusTxt.setText("Status: Connected!");
                    discoveryLoading.setVisibility(View.GONE);
                    Intent intent = new Intent(P2PSetupActivity.this, Gamedisplay.class);
                    intent.putExtra("P2P_Mode", true);
                    intent.putExtra("Is_Host", isHosting);
                    TransitionManager.start(P2PSetupActivity.this, intent);
                    finish();
                });
            }

            @Override
            public void onDisconnected() {
                runOnUiThread(() -> statusTxt.setText("Status: Disconnected"));
            }

            @Override
            public void onMessageReceived(String message) {}

            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    statusTxt.setText("Status: Error");
                    discoveryLoading.setVisibility(View.GONE);
                    Toast.makeText(P2PSetupActivity.this, error, Toast.LENGTH_SHORT).show();
                });
            }

            @Override
            public void onEndpointFound(String endpointId, String endpointName) {
                runOnUiThread(() -> {
                    if (!endpointMap.containsKey(endpointName)) {
                        endpointMap.put(endpointName, endpointId);
                        deviceNames.add(endpointName);
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        });
    }

    private void showQRModal(String name) {
        isHosting = true;
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_qr, null);
        ImageView qrImg = view.findViewById(R.id.qrCodeImgModal);
        
        try {
            BarcodeEncoder barcodeEncoder = new BarcodeEncoder();
            Bitmap bitmap = barcodeEncoder.encodeBitmap(name, BarcodeFormat.QR_CODE, 400, 400);
            qrImg.setImageBitmap(bitmap);
            nearbyManager.startAdvertising();
            statusTxt.setText("Status: Hosting (Visible to others)");
            discoveryLoading.setVisibility(View.VISIBLE);
        } catch (WriterException e) {
            e.printStackTrace();
        }
        
        dialog.setContentView(view);
        dialog.show();
    }

    private void startDiscoveryProcess() {
        isHosting = false;
        nearbyManager.startDiscovery();
        statusTxt.setText("Status: Searching for players...");
        discoveryLoading.setVisibility(View.VISIBLE);
        
        // Simple pulsing animation for discovery
        discoveryLoading.animate().scaleX(1.5f).scaleY(1.5f).setDuration(500)
                .setListener(new android.animation.AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(android.animation.Animator animation) {
                        discoveryLoading.animate().scaleX(1f).scaleY(1f).setDuration(500).setListener(this).start();
                    }
                }).start();
    }

    private void startScanning() {
        isHosting = false;
        ScanOptions options = new ScanOptions();
        options.setPrompt("Scan QR to verify Peer");
        options.setBeepEnabled(true);
        options.setOrientationLocked(false);
        barcodeLauncher.launch(options);
        
        nearbyManager.startDiscovery();
        statusTxt.setText("Status: Searching for players...");
        discoveryLoading.setVisibility(View.VISIBLE);
        
        // Simple pulsing animation for discovery
        discoveryLoading.animate().scaleX(1.5f).scaleY(1.5f).setDuration(500)
                .setListener(new android.animation.AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(android.animation.Animator animation) {
                        discoveryLoading.animate().scaleX(1f).scaleY(1f).setDuration(500).setListener(this).start();
                    }
                }).start();
    }

    private void checkPermissionsAndExplain() {
        ArrayList<String> permissionsList = new ArrayList<>();
        permissionsList.add(Manifest.permission.CAMERA);
        permissionsList.add(Manifest.permission.ACCESS_FINE_LOCATION);
        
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

        String[] permissions = permissionsList.toArray(new String[0]);
        boolean allGranted = true;
        for (String p : permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                allGranted = false;
                break;
            }
        }

        if (!allGranted) {
            new AlertDialog.Builder(this)
                    .setTitle("Permissions Needed")
                    .setMessage("Nearby Multiplayer requires Camera, Bluetooth, and Location permissions to find and connect to other devices without internet.")
                    .setPositiveButton("Grant", (d, w) -> requestPermissionLauncher.launch(permissions))
                    .setNegativeButton("Cancel", (d, w) -> finish())
                    .show();
        }
    }
}