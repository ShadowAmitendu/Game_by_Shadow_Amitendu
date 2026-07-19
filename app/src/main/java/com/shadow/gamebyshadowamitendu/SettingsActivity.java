package com.shadow.gamebyshadowamitendu;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;

public class SettingsActivity extends AppCompatActivity {

    private TextInputEditText player1NameEdit;
    private RadioGroup difficultyGroup;
    private SharedPreferences sharedPreferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        player1NameEdit = findViewById(R.id.player1NameEdit);
        difficultyGroup = findViewById(R.id.difficultyGroup);
        Button saveBtn = findViewById(R.id.saveBtn);

        sharedPreferences = getSharedPreferences("GameSettings", MODE_PRIVATE);

        String currentPlayer1Name = sharedPreferences.getString("Player1_Name", "YOU");
        player1NameEdit.setText(currentPlayer1Name);

        int savedDifficulty = sharedPreferences.getInt("Difficulty", 1);
        if (savedDifficulty == 0) ((RadioButton)findViewById(R.id.easyBtn)).setChecked(true);
        else if (savedDifficulty == 1) ((RadioButton)findViewById(R.id.mediumBtn)).setChecked(true);
        else if (savedDifficulty == 2) ((RadioButton)findViewById(R.id.hardBtn)).setChecked(true);

        saveBtn.setOnClickListener(v -> {
            String newName = player1NameEdit.getText().toString().trim();
            if (!newName.isEmpty()) {
                int selectedDifficulty = 1;
                int checkedId = difficultyGroup.getCheckedRadioButtonId();
                if (checkedId == R.id.easyBtn) selectedDifficulty = 0;
                else if (checkedId == R.id.hardBtn) selectedDifficulty = 2;

                sharedPreferences.edit()
                        .putString("Player1_Name", newName)
                        .putInt("Difficulty", selectedDifficulty)
                        .apply();
                
                Toast.makeText(this, "Settings Saved!", Toast.LENGTH_SHORT).show();
                TransitionManager.finish(this);
            }
        });

        findViewById(R.id.historyBtn).setOnClickListener(v -> {
            TransitionManager.start(this, new Intent(this, HistoryActivity.class));
        });
    }
}