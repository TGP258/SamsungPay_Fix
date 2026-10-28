package com.ealina.spayregionfix;

import android.net.Uri;

public final class ModuleSettings {
    public static final String PREFERENCES_NAME = "spay_region_fix_settings";
    public static final String KEY_FAKE_TRANSIT_SUPPORTED = "fake_transit_supported";
    public static final String KEY_FAKE_TRANSFER_ELIGIBILITY = "fake_transfer_eligibility";

    public static final String AUTHORITY = "com.ealina.spayregionfix.settings";
    public static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY);
    public static final String METHOD_GET_FAKE_TRANSIT_SUPPORTED =
            "get_fake_transit_supported";
    public static final String RESULT_FAKE_TRANSIT_SUPPORTED =
            "fake_transit_supported";
    public static final String METHOD_GET_FAKE_TRANSFER_ELIGIBILITY =
            "get_fake_transfer_eligibility";
    public static final String RESULT_FAKE_TRANSFER_ELIGIBILITY =
            "fake_transfer_eligibility";

    private ModuleSettings() {
    }
}
