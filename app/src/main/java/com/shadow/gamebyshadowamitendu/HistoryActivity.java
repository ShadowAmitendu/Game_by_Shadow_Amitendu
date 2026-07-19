package com.shadow.gamebyshadowamitendu;

import android.os.Bundle;
import android.util.Log;
import android.widget.ArrayAdapter;
import android.widget.ListView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;

public class HistoryActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_history);

            ListView historyList = findViewById(R.id.historyList);
            if (historyList != null) {
                HistoryManager manager = new HistoryManager(this);
                ArrayList<String> data = manager.getHistoryList();
                
                if (data.isEmpty()) {
                    data.add("No match history found yet!");
                }
                
                ArrayAdapter<String> adapter = new ArrayAdapter<>(this, 
                        android.R.layout.simple_list_item_1, data);
                historyList.setAdapter(adapter);
            }
        } catch (Exception e) {
            Log.e("HistoryActivity", "Crash in onCreate", e);
            finish();
        }
    }
}