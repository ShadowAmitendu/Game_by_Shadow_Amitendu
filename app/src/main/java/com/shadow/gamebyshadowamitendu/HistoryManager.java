package com.shadow.gamebyshadowamitendu;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Map;

public class HistoryManager {
    private static final String PREF_NAME = "PlayerHistory";
    private final SharedPreferences prefs;

    public HistoryManager(Context context) {
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void addWin(String playerName) {
        int currentWins = prefs.getInt(playerName, 0);
        prefs.edit().putInt(playerName, currentWins + 1).apply();
    }

    public ArrayList<String> getHistoryList() {
        ArrayList<String> list = new ArrayList<>();
        Map<String, ?> allEntries = prefs.getAll();
        for (Map.Entry<String, ?> entry : allEntries.entrySet()) {
            list.add(entry.getKey() + ": " + entry.getValue() + " Wins");
        }
        return list;
    }
}