package com.shadow.gamebyshadowamitendu;

import android.app.Activity;
import android.content.Intent;

public class TransitionManager {
    public static void start(Activity from, Intent intent) {
        from.startActivity(intent);
        from.overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
    }
    
    public static void finish(Activity activity) {
        activity.finish();
        activity.overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
    }
}