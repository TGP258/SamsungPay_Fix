package com.ealina.spayregionfix;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

public final class ModuleSettingsProvider extends ContentProvider {
    private static final String SPAY_PACKAGE = "com.samsung.android.spay";
    private static final String SPAYFW_PACKAGE = "com.samsung.android.spayfw";
    private static final String GEAR_PACKAGE = "com.samsung.android.samsungpay.gear";
    private static final String SKMS_PACKAGE = "com.skms.android.agent";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        enforceTrustedCaller();

        if (ModuleSettings.METHOD_GET_SETTINGS.equals(method)) {
            Bundle settings = readAllSettings();
            Bundle result = new Bundle();
            result.putBundle(ModuleSettings.RESULT_SETTINGS, settings);
            return result;
        }
        if (ModuleSettings.METHOD_GET_FAKE_TRANSIT_SUPPORTED.equals(method)) {
            return booleanResult(
                    ModuleSettings.RESULT_FAKE_TRANSIT_SUPPORTED,
                    ModuleSettings.KEY_FAKE_TRANSIT_SUPPORTED);
        }
        if (ModuleSettings.METHOD_GET_FAKE_TRANSFER_ELIGIBILITY.equals(method)) {
            return booleanResult(
                    ModuleSettings.RESULT_FAKE_TRANSFER_ELIGIBILITY,
                    ModuleSettings.KEY_FAKE_TRANSFER_ELIGIBILITY);
        }
        if (ModuleSettings.METHOD_GET_FAKE_TRANSIT_DEVICE_IDENTITY.equals(method)) {
            return booleanResult(
                    ModuleSettings.RESULT_FAKE_TRANSIT_DEVICE_IDENTITY,
                    ModuleSettings.KEY_FAKE_RTSM_MODEL);
        }
        if (ModuleSettings.METHOD_GET_FAKE_ESE.equals(method)) {
            return booleanResult(
                    ModuleSettings.RESULT_FAKE_ESE,
                    ModuleSettings.KEY_FAKE_ESE);
        }
        if (ModuleSettings.METHOD_SET_SWITCH.equals(method)) {
            return setSwitch(method, arg, extras);
        }

        throw new IllegalArgumentException("Unsupported method: " + method);
    }

    private Bundle readAllSettings() {
        SharedPreferences preferences = getContext().getSharedPreferences(
                ModuleSettings.PREFERENCES_NAME, 0);
        seedRecommendedDefaults(preferences);
        Bundle settings = new Bundle();
        for (String key : ModuleSettings.ALL_BOOLEAN_KEYS) {
            settings.putBoolean(key, preferences.getBoolean(key, false));
        }
        for (String key : ModuleSettings.ALL_STRING_KEYS) {
            String value = preferences.getString(key, "");
            settings.putString(key, value == null ? "" : value);
        }
        return settings;
    }

    /**
     * adb convenience: content call --method set_switch --arg <key>
     * --extra value:b:<bool>. Only accepts known boolean keys.
     */
    private Bundle setSwitch(String method, String key, Bundle extras) {
        boolean known = false;
        for (String candidate : ModuleSettings.ALL_BOOLEAN_KEYS) {
            if (candidate.equals(key)) {
                known = true;
                break;
            }
        }
        if (!known) {
            throw new IllegalArgumentException("Unknown boolean key: " + key);
        }
        boolean value = extras != null && extras.getBoolean("value");
        SharedPreferences preferences = getContext().getSharedPreferences(
                ModuleSettings.PREFERENCES_NAME, 0);
        seedRecommendedDefaults(preferences);
        preferences.edit().putBoolean(key, value).apply();
        Bundle result = new Bundle();
        result.putBoolean("ok", true);
        result.putBoolean("value", value);
        return result;
    }

    /** Applies the proven-good configuration exactly once, on first read. */
    private void seedRecommendedDefaults(SharedPreferences preferences) {
        if (preferences.getBoolean(ModuleSettings.SEEDED_FLAG, false)) {
            return;
        }
        SharedPreferences.Editor editor = preferences.edit();
        for (String key : ModuleSettings.DEFAULT_TRUE_KEYS) {
            editor.putBoolean(key, true);
        }
        editor.putBoolean(ModuleSettings.SEEDED_FLAG, true);
        editor.apply();
    }

    private Bundle booleanResult(String resultKey, String preferenceKey) {
        SharedPreferences preferences = getContext().getSharedPreferences(
                ModuleSettings.PREFERENCES_NAME, 0);
        Bundle result = new Bundle();
        result.putBoolean(resultKey, preferences.getBoolean(preferenceKey, false));
        return result;
    }

    private void enforceTrustedCaller() {
        int callingUid = Binder.getCallingUid();
        if (callingUid == Process.myUid()) {
            return;
        }

        String[] packages = getContext().getPackageManager().getPackagesForUid(callingUid);
        if (packages != null) {
            for (String packageName : packages) {
                if (SPAY_PACKAGE.equals(packageName) || SPAYFW_PACKAGE.equals(packageName)) {
                    return;
                }
                if (GEAR_PACKAGE.equals(packageName) || SKMS_PACKAGE.equals(packageName)) {
                    return;
                }
            }
        }
        /*
         * The SKMS agent runs under the system uid (android.uid.system), where
         * getPackagesForUid() does not necessarily report its own package name.
         * Without this branch its settings query is denied and the SKMS identity
         * spoof silently reads as off - the exact failure observed as recurring
         * encryptedAllowList / 90202009 errors.
         */
        if (callingUid == Process.SYSTEM_UID || callingUid == Process.SHELL_UID) {
            return;
        }
        throw new SecurityException("Settings query denied for uid " + callingUid);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
            String[] selectionArgs, String sortOrder) {
        enforceTrustedCaller();
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        enforceTrustedCaller();
        throw new UnsupportedOperationException("Settings are read-only through this provider");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        enforceTrustedCaller();
        throw new UnsupportedOperationException("Settings are read-only through this provider");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        enforceTrustedCaller();
        throw new UnsupportedOperationException("Settings are read-only through this provider");
    }
}
