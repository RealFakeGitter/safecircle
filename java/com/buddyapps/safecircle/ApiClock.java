package com.buddyapps.safecircle;

import android.content.Context;
import android.content.SharedPreferences;

/** A small shared gate so the app and the background monitor stay polite to the official NSOPW service. */
final class ApiClock {
    private static final String PREF = "safecircle_clock";
    private static final String KEY_LAST = "last_api_call_ms";

    private ApiClock() {}

    static synchronized long remainingMs(Context c, long minIntervalMs) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        long last = p.getLong(KEY_LAST, 0L);
        long now = System.currentTimeMillis();
        if (last <= 0 || now < last) return 0L;
        return Math.max(0L, minIntervalMs - (now - last));
    }

    static synchronized boolean tryAcquire(Context c, long minIntervalMs) {
        if (remainingMs(c, minIntervalMs) > 0) return false;
        c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putLong(KEY_LAST, System.currentTimeMillis()).apply();
        return true;
    }
}
