package com.shadow.gamebyshadowamitendu;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public class PlayerNamesActivity extends AppCompatActivity {

    private EditText player1;
    private EditText player2;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_player_names);

        View mainView = findViewById(R.id.playerNamesRoot);
        if (mainView != null) {
            ViewCompat.setOnApplyWindowInsetsListener(mainView, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return insets;
            });
        }

        player1 = findViewById(R.id.player1EditTxt);
        player2 = findViewById(R.id.player2EditTxt);
    }

    public void startGameBtn(View view) {
        String player1Name = player1 != null ? player1.getText().toString().trim() : "";
        String player2Name = player2 != null ? player2.getText().toString().trim() : "";

        if (player1Name.isEmpty()) {
            player1Name = getString(R.string.player_1);
        }
        if (player2Name.isEmpty()) {
            player2Name = getString(R.string.player_2);
        }

        Intent intent = new Intent(this, Gamedisplay.class);
        intent.putExtra("Player_Names", new String[]{player1Name, player2Name});
        TransitionManager.start(this, intent);
    }
}
