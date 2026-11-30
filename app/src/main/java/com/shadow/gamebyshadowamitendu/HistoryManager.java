package com.shadow.gamebyshadowamitendu;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public class HistoryManager {
    private static final String TAG = "HistoryManager";
    private static final String PREF_NAME = "PlayerHistory";
    private static final String KEY_MATCH_RECORDS = "match_records_v3";
    private final SharedPreferences prefs;

    public static class MatchRecord {
        public final String id;
        public final boolean isSinglePlayer;
        public final String player1;
        public final String player2;
        public final String winner;
        public final String result; // "VICTORY", "DEFEAT", "TIE"
        public final long timestamp;
        public final int[][] boardState;
        public final int[] winType;

        public MatchRecord(String id, boolean isSinglePlayer, String player1, String player2, String winner, String result,
                           long timestamp, int[][] boardState, int[] winType) {
            this.id = id;
            this.isSinglePlayer = isSinglePlayer;
            this.player1 = player1;
            this.player2 = player2;
            this.winner = winner;
            this.result = result;
            this.timestamp = timestamp;
            this.boardState = boardState;
            this.winType = winType;
        }

        public String getFormattedDateTime() {
            SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy • hh:mm a", Locale.getDefault());
            return sdf.format(new Date(timestamp));
        }

        public String getMonthCategory() {
            SimpleDateFormat sdf = new SimpleDateFormat("MMMM yyyy", Locale.getDefault());
            return sdf.format(new Date(timestamp));
        }
    }

    public HistoryManager(Context context) {
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void addMatchRecord(boolean isSinglePlayer, String p1, String p2, String winner, String result,
                               long timestamp, int[][] board, int[] winType) {
        try {
            ArrayList<MatchRecord> records = getMatchRecords();
            int[][] boardCopy = new int[3][3];
            if (board != null) {
                for (int r = 0; r < 3; r++) {
                    System.arraycopy(board[r], 0, boardCopy[r], 0, 3);
                }
            }
            int[] winTypeCopy = new int[]{-1, -1, -1};
            if (winType != null && winType.length >= 3) {
                winTypeCopy[0] = winType[0];
                winTypeCopy[1] = winType[1];
                winTypeCopy[2] = winType[2];
            }

            MatchRecord record = new MatchRecord(
                    String.valueOf(System.currentTimeMillis()),
                    isSinglePlayer, p1, p2, winner, result, timestamp, boardCopy, winTypeCopy
            );

            records.add(0, record);
            saveMatchRecords(records);
        } catch (Exception e) {
            Log.e(TAG, "Failed to add match record", e);
        }
    }

    public ArrayList<MatchRecord> getMatchRecords() {
        ArrayList<MatchRecord> list = new ArrayList<>();
        String jsonStr = prefs.getString(KEY_MATCH_RECORDS, null);
        if (jsonStr != null) {
            try {
                JSONArray array = new JSONArray(jsonStr);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject obj = array.getJSONObject(i);
                    String id = obj.optString("id");
                    boolean isSingle = obj.optBoolean("isSinglePlayer", true);
                    String p1 = obj.optString("p1");
                    String p2 = obj.optString("p2");
                    String winner = obj.optString("winner");
                    String result = obj.optString("result");
                    long timestamp = obj.optLong("timestamp");

                    int[][] board = new int[3][3];
                    String bStr = obj.optString("board");
                    if (!bStr.isEmpty()) {
                        String[] parts = bStr.split(",");
                        if (parts.length == 9) {
                            for (int idx = 0; idx < 9; idx++) {
                                board[idx / 3][idx % 3] = Integer.parseInt(parts[idx]);
                            }
                        }
                    }

                    int[] winType = new int[]{-1, -1, -1};
                    String wtStr = obj.optString("winType");
                    if (!wtStr.isEmpty()) {
                        String[] parts = wtStr.split(",");
                        if (parts.length == 3) {
                            winType[0] = Integer.parseInt(parts[0]);
                            winType[1] = Integer.parseInt(parts[1]);
                            winType[2] = Integer.parseInt(parts[2]);
                        }
                    }

                    list.add(new MatchRecord(id, isSingle, p1, p2, winner, result, timestamp, board, winType));
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to parse match records", e);
            }
        }
        return list;
    }

    private void saveMatchRecords(ArrayList<MatchRecord> records) {
        try {
            JSONArray array = new JSONArray();
            for (MatchRecord r : records) {
                JSONObject obj = new JSONObject();
                obj.put("id", r.id);
                obj.put("isSinglePlayer", r.isSinglePlayer);
                obj.put("p1", r.player1);
                obj.put("p2", r.player2);
                obj.put("winner", r.winner);
                obj.put("result", r.result);
                obj.put("timestamp", r.timestamp);

                StringBuilder bSb = new StringBuilder();
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        bSb.append(r.boardState[i][j]).append(",");
                    }
                }
                obj.put("board", bSb.toString());

                String wtStr = r.winType[0] + "," + r.winType[1] + "," + r.winType[2];
                obj.put("winType", wtStr);

                array.put(obj);
            }
            prefs.edit().putString(KEY_MATCH_RECORDS, array.toString()).apply();
        } catch (Exception e) {
            Log.e(TAG, "Failed to save match records", e);
        }
    }

    public void addWin(String playerName) {
        int currentWins = prefs.getInt(playerName, 0);
        prefs.edit().putInt(playerName, currentWins + 1).apply();
    }

    public void clearHistory() {
        prefs.edit().clear().apply();
    }
}
