package com.shadow.gamebyshadowamitendu;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.textfield.TextInputEditText;

public class SettingsActivity extends AppCompatActivity {

    private TextInputEditText player1NameEdit;
    private RadioGroup difficultyGroup;
    private SharedPreferences sharedPreferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_settings);

        View root = findViewById(R.id.settingsRoot);
        if (root != null) {
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return insets;
            });
        }

        player1NameEdit = findViewById(R.id.player1NameEdit);
        difficultyGroup = findViewById(R.id.difficultyGroup);
        Button saveBtn = findViewById(R.id.saveBtn);
        Button cancelBtn = findViewById(R.id.cancelBtn);

        com.google.android.material.appbar.MaterialToolbar topAppBar = findViewById(R.id.topAppBar);
        if (topAppBar != null) {
            topAppBar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        }

        sharedPreferences = getSharedPreferences("GameSettings", MODE_PRIVATE);

        String currentPlayer1Name = sharedPreferences.getString("Player1_Name", "YOU");
        player1NameEdit.setText(currentPlayer1Name);

        int savedDifficulty = sharedPreferences.getInt("Difficulty", 1); // Default Medium (1)
        if (savedDifficulty == 0) {
            ((RadioButton) findViewById(R.id.easyBtn)).setChecked(true);
        } else if (savedDifficulty == 2) {
            ((RadioButton) findViewById(R.id.hardBtn)).setChecked(true);
        } else {
            ((RadioButton) findViewById(R.id.mediumBtn)).setChecked(true);
        }

        saveBtn.setOnClickListener(v -> {
            String newName = player1NameEdit.getText().toString().trim();
            if (!newName.isEmpty()) {
                int selectedDifficulty = 1;
                int checkedId = difficultyGroup.getCheckedRadioButtonId();
                if (checkedId == R.id.easyBtn) {
                    selectedDifficulty = 0;
                } else if (checkedId == R.id.hardBtn) {
                    selectedDifficulty = 2;
                }

                sharedPreferences.edit()
                        .putString("Player1_Name", newName)
                        .putInt("Difficulty", selectedDifficulty)
                        .apply();

                Toast.makeText(this, "Settings Saved!", Toast.LENGTH_SHORT).show();
                TransitionManager.finish(this);
            }
        });

        if (cancelBtn != null) {
            cancelBtn.setOnClickListener(v -> TransitionManager.finish(this));
        }
    }
}
