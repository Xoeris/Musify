package com.xoeris.android.app.musify.security;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Android security & background-reliability helper:
 * - PIN authentication (salted SHA-256) + biometric toggle state
 * - Battery optimization exemption check & request intent (Doze protection)
 */
public final class AppLockManager {
    private static final String PREFS = "musify_security_prefs";
    private static final String KEY_PIN_HASH = "pin_sha256";
    private static final String KEY_BIOMETRIC = "biometric_enabled";
    private static final String SALT = "musify-v2-pin-salt:";

    private AppLockManager() {}

    public static void setPin(Context ctx, String pin) {
        SharedPreferences p = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (pin == null || pin.isEmpty()) {
            p.edit().remove(KEY_PIN_HASH).apply();
        } else {
            p.edit().putString(KEY_PIN_HASH, sha256(SALT + pin)).apply();
        }
    }

    public static boolean isPinEnabled(Context ctx) {
        SharedPreferences p = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.contains(KEY_PIN_HASH);
    }

    public static boolean verifyPin(Context ctx, String pin) {
        if (pin == null) return false;
        SharedPreferences p = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String expected = p.getString(KEY_PIN_HASH, null);
        return expected != null && expected.equals(sha256(SALT + pin));
    }

    public static void setBiometricEnabled(Context ctx, boolean enabled) {
        ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_BIOMETRIC, enabled).apply();
    }

    public static boolean isBiometricEnabled(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_BIOMETRIC, false);
    }

    public static boolean isIgnoringBatteryOptimizations(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
    }

    public static Intent buildIgnoreBatteryOptimizationIntent(Context ctx) {
        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        intent.setData(Uri.parse("package:" + ctx.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
