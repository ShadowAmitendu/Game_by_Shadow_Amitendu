package com.shadow.gamebyshadowamitendu;

import androidx.appcompat.app.AppCompatActivity;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_main);
        } catch (Exception e) {
            Log.e("MainActivity", "setContentView failed", e);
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
                            TransitionManager.start(this, new Intent(this, player_names.class));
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
}