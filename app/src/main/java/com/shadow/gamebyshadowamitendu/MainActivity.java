package com.shadow.gamebyshadowamitendu;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        try {
            setContentView(R.layout.activity_main);
            View mainRoot = findViewById(R.id.mainRoot);
            if (mainRoot != null) {
                ViewCompat.setOnApplyWindowInsetsListener(mainRoot, (v, insets) -> {
                    Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                    v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                    return insets;
                });
            }

            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    showExitConfirmationDialog();
                }
            });

            checkFirstLaunchAndShowOnboarding();
        } catch (Exception e) {
            Log.e("MainActivity", "setContentView failed", e);
        }
    }

    private void checkFirstLaunchAndShowOnboarding() {
        SharedPreferences prefs = getSharedPreferences("GameSettings", MODE_PRIVATE);
        boolean isFirstLaunch = prefs.getBoolean("Is_First_Launch", true);

        if (isFirstLaunch) {
            try {
                BottomSheetDialog dialog = new BottomSheetDialog(this);
                dialog.setCancelable(false);
                View sheetView = getLayoutInflater().inflate(R.layout.bottom_sheet_onboarding, null);

                TextInputEditText nameEdit = sheetView.findViewById(R.id.onboardingNameEdit);
                Button startBtn = sheetView.findViewById(R.id.onboardingStartBtn);

                if (nameEdit != null) {
                    nameEdit.setText("Player 1");
                }

                if (startBtn != null) {
                    startBtn.setOnClickListener(v -> {
                        String name = (nameEdit != null && nameEdit.getText() != null)
                                ? nameEdit.getText().toString().trim() : "";
                        if (name.isEmpty()) name = "Player 1";

                        prefs.edit()
                                .putString("Player1_Name", name)
                                .putBoolean("Is_First_Launch", false)
                                .apply();

                        dialog.dismiss();
                        Toast.makeText(this, "Welcome, " + name + "!", Toast.LENGTH_SHORT).show();
                    });
                }

                dialog.setContentView(sheetView);
                dialog.show();
            } catch (Exception e) {
                Log.e("MainActivity", "Failed to show onboarding", e);
            }
        }
    }

    public void singlePlayerBtn(View view) {
        try {
            Intent intent = new Intent(this, Gamedisplay.class);
            intent.putExtra("Single_Player", true);
            TransitionManager.start(this, intent);
        } catch (Exception e) {
            Log.e("MainActivity", "singlePlayerBtn click failed", e);
        }
    }

    public void multiPlayerBtn(View view) {
        try {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Multiplayer Mode")
                    .setItems(new String[]{"Local (Offline)", "P2P (Nearby/WiFi)"}, (dialog, which) -> {
                        if (which == 0) {
                            TransitionManager.start(this, new Intent(this, PlayerNamesActivity.class));
                        } else {
                            TransitionManager.start(this, new Intent(this, P2PSetupActivity.class));
                        }
                    }).show();
        } catch (Exception e) {
            Log.e("MainActivity", "multiPlayerBtn click failed", e);
        }
    }

    public void speedRunBtnClick(View view) {
        try {
            Intent intent = new Intent(this, Gamedisplay.class);
            intent.putExtra("Single_Player", true);
            intent.putExtra("Speed_Run", true);
            TransitionManager.start(this, intent);
        } catch (Exception e) {
            Log.e("MainActivity", "speedRunBtnClick failed", e);
        }
    }

    public void settingsClick(View view) {
        try {
            TransitionManager.start(this, new Intent(this, SettingsActivity.class));
        } catch (Exception e) {
            Log.e("MainActivity", "settingsClick failed", e);
        }
    }

    public void historyClick(View view) {
        try {
            TransitionManager.start(this, new Intent(this, HistoryActivity.class));
        } catch (Exception e) {
            Log.e("MainActivity", "historyClick failed", e);
        }
    }

    public void exitClick(View view) {
        showExitConfirmationDialog();
    }

    private void showExitConfirmationDialog() {
        try {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Exit Game")
                    .setMessage("Are you sure you want to exit the game?")
                    .setPositiveButton("Exit", (dialog, which) -> finishAffinity())
                    .setNegativeButton("Cancel", null)
                    .show();
        } catch (Exception e) {
            Log.e("MainActivity", "showExitConfirmationDialog failed", e);
            finishAffinity();
        }
    }
}
