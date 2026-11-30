package com.shadow.gamebyshadowamitendu;

import android.content.Context;
import android.content.SharedPreferences;

public class BotMlEngine {
    private static final String PREF_ML = "BotMlState";
    private static final String KEY_SKILL_RATING = "player_skill_rating"; // Range: 0.0 to 1.0
    private static final String KEY_WIN_STREAK = "win_streak";
    private static final String KEY_LOSS_STREAK = "loss_streak";
    private static final String KEY_GAMES_PLAYED = "games_played";

    private final SharedPreferences prefs;

    public BotMlEngine(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREF_ML, Context.MODE_PRIVATE);
    }

    public float getPlayerSkillRating() {
        return prefs.getFloat(KEY_SKILL_RATING, 0.5f);
    }

    public int getWinStreak() {
        return prefs.getInt(KEY_WIN_STREAK, 0);
    }

    public int getLossStreak() {
        return prefs.getInt(KEY_LOSS_STREAK, 0);
    }

    public int getGamesPlayed() {
        return prefs.getInt(KEY_GAMES_PLAYED, 0);
    }

    public void recordMatchResult(boolean playerWon, boolean isDraw) {
        float currentSkill = getPlayerSkillRating();
        int winStreak = getWinStreak();
        int lossStreak = getLossStreak();
        int games = getGamesPlayed() + 1;

        float reward;
        if (playerWon) {
            reward = 1.0f;
            winStreak++;
            lossStreak = 0;
        } else if (isDraw) {
            reward = 0.5f;
            lossStreak = 0;
        } else {
            reward = 0.0f;
            lossStreak++;
            winStreak = 0;
        }

        // Reinforcement Learning update step (learning rate alpha = 0.2)
        float newSkill = currentSkill + 0.2f * (reward - currentSkill);
        newSkill = Math.max(0.05f, Math.min(0.95f, newSkill));

        prefs.edit()
                .putFloat(KEY_SKILL_RATING, newSkill)
                .putInt(KEY_WIN_STREAK, winStreak)
                .putInt(KEY_LOSS_STREAK, lossStreak)
                .putInt(KEY_GAMES_PLAYED, games)
                .apply();
    }

    /**
     * Calculates optimal ML Bot intelligence probability (0.0 = casual/random, 1.0 = Minimax).
     * Adapts dynamically to keep players in the flow state for long play sessions.
     */
    public double getOptimalIntelligenceProbability() {
        float skill = getPlayerSkillRating();
        int lossStreak = getLossStreak();
        int winStreak = getWinStreak();

        // Base intelligence matched to player skill
        double baseProb = 0.30 + (skill * 0.60); // 0.30 to 0.90

        // Dynamic Retention Modifiers:
        if (lossStreak >= 2) {
            // Player lost multiple games -> ease difficulty to prevent frustration & encourage comeback win
            baseProb -= 0.25;
        } else if (winStreak >= 2) {
            // Player won multiple games -> increase challenge to maintain excitement
            baseProb += 0.20;
        }

        return Math.max(0.15, Math.min(0.95, baseProb));
    }
}
