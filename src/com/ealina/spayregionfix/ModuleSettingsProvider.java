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

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        enforceTrustedCaller();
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

        throw new IllegalArgumentException("Unsupported method: " + method);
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
            }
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
