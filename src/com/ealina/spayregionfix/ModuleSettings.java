package com.ealina.spayregionfix;

import android.net.Uri;

public final class ModuleSettings {
    public static final String PREFERENCES_NAME = "spay_region_fix_settings";

    public static final String KEY_FAKE_TRANSIT_SUPPORTED = "fake_transit_supported";
    public static final String KEY_FAKE_TRANSFER_ELIGIBILITY = "fake_transfer_eligibility";
    public static final String KEY_FAKE_RTSM_MODEL = "fake_transit_device_identity";
    public static final String KEY_FAKE_ESE = "fake_ese";
    public static final String KEY_VERBOSE_RTSM = "verbose_rtsm";
    public static final String KEY_PROBE_HTTP = "probe_http_body";
    public static final String KEY_RTSM_CPLC = "rtsm_cplc";
    public static final String KEY_RTSM_IMEI = "rtsm_imei";
    public static final String KEY_RTSM_INSTANCE_ID = "rtsm_instance_id";
    public static final String KEY_RTSM_AMSD_TYPE = "rtsm_amsd_type";
    /**
     * Smart door card (智能门卡) gate. Wallet hides the whole door-key module when
     * DummyKeyUtils.c() reports false, so this switch forces the support check to true.
     */
    public static final String KEY_FAKE_DOORKEY = "fake_doorkey";
    /**
     * Bypasses the caller filter inside SamsungSEAgent so the eSE APIs can be
     * enumerated from this module. Read only in effect, still needs probe_ese.
     */
    public static final String KEY_FAKE_SE_AGENT = "fake_se_agent";

    /**
     * Value returned for the RIL product code, which Wallet sends as
     * x-smps-model-detail-id. Leave empty to keep the real one.
     */
    public static final String KEY_PRODUCT_CODE = "product_code";

    /**
     * Value forced into android.os.Build.MODEL inside the Wallet process. This is
     * what CommonSdkUtils.d() caches for x-smps-model-id and what the
     * wallet-enabler URL sends as modelName. Empty keeps the real model.
     */
    public static final String KEY_BUILD_MODEL = "build_model";

    /**
     * Applies the same device identity spoof inside the SKMS agent process.
     * The SKMS backend decides whether to hand out the eSE access allow list
     * (encryptedAllowList) based on deviceModel; an unknown model makes the
     * agent fail its session with 90202009 even though the chip opens fine.
     */
    public static final String KEY_FAKE_SKMS_IDENTITY = "fake_skms_identity";

    /** Debug only: print the door-key support decision inputs to logcat. */
    public static final String KEY_PROBE_DOORKEY = "probe_doorkey";
    /**
     * SKMS side. Wallet never talks to the eSE directly: the SKMS agent opens the SE
     * through the Samsung SemService binder and pushes every APDU through
     * SemServiceManager.send(). These two switches instrument that channel.
     */
    public static final String KEY_PROBE_ESE = "probe_ese";
    public static final String KEY_FAKE_ESE_OPEN = "fake_ese_open";
    /**
     * One-shot experiment switch: after a failed transit download, the module calls
     * the RTSM SDK's own "deleteAMSD" script so the stale server-side SSD record is
     * removed. The next download then runs createSSD against a clean state.
     */
    public static final String KEY_DELETE_SSD = "delete_ssd_after_failure";
    public static final String KEY_PURGE_FAILED_CARDS = "purge_failed_cards";

    public static final String AUTHORITY = "com.ealina.spayregionfix.settings";
    public static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY);

    public static final String METHOD_GET_SETTINGS = "get_settings";
    public static final String RESULT_SETTINGS = "settings";

    public static final String METHOD_GET_FAKE_TRANSIT_SUPPORTED =
            "get_fake_transit_supported";
    public static final String RESULT_FAKE_TRANSIT_SUPPORTED =
            "fake_transit_supported";
    public static final String METHOD_GET_FAKE_TRANSFER_ELIGIBILITY =
            "get_fake_transfer_eligibility";
    public static final String RESULT_FAKE_TRANSFER_ELIGIBILITY =
            "fake_transfer_eligibility";
    public static final String METHOD_GET_FAKE_TRANSIT_DEVICE_IDENTITY =
            "get_fake_transit_device_identity";
    public static final String RESULT_FAKE_TRANSIT_DEVICE_IDENTITY =
            "fake_transit_device_identity";
    public static final String METHOD_GET_FAKE_ESE = "get_fake_ese";
    public static final String METHOD_SET_SWITCH = "set_switch";
    public static final String RESULT_FAKE_ESE = "fake_ese";

    public static final String[] ALL_BOOLEAN_KEYS = {
            KEY_FAKE_TRANSIT_SUPPORTED,
            KEY_FAKE_TRANSFER_ELIGIBILITY,
            KEY_FAKE_RTSM_MODEL,
            KEY_FAKE_ESE,
            KEY_VERBOSE_RTSM,
            KEY_PROBE_HTTP,
            KEY_DELETE_SSD,
            KEY_PURGE_FAILED_CARDS,
            KEY_FAKE_DOORKEY,
            KEY_PROBE_DOORKEY,
            KEY_PROBE_ESE,
            KEY_FAKE_ESE_OPEN,
            KEY_FAKE_SKMS_IDENTITY,
            KEY_FAKE_SE_AGENT,
    };

    public static final String[] ALL_STRING_KEYS = {
            KEY_RTSM_CPLC,
            KEY_RTSM_IMEI,
            KEY_RTSM_INSTANCE_ID,
            KEY_RTSM_AMSD_TYPE,
            KEY_PRODUCT_CODE,
            KEY_BUILD_MODEL,
    };

    /**
     * Configuration proven to produce successful card downloads (Qingdao
     * Qingdaotong / Beijing Yikatong on 2026-11-22), applied on first run so a
     * fresh install works without touching the settings UI.
     */
    public static final String[] DEFAULT_TRUE_KEYS = {
            KEY_FAKE_TRANSIT_SUPPORTED,
            KEY_FAKE_TRANSFER_ELIGIBILITY,
            KEY_FAKE_RTSM_MODEL,
            KEY_FAKE_DOORKEY,
            KEY_FAKE_ESE,
    };
    public static final String SEEDED_FLAG = "seeded_defaults_v3";

    private ModuleSettings() {
    }
}
