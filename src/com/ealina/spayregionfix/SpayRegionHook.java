package com.ealina.spayregionfix;

import android.app.AndroidAppHelper;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class SpayRegionHook implements IXposedHookLoadPackage {
    private static final String TAG = "SpayRegionFix";
    private static final String SPAY_PACKAGE = "com.samsung.android.spay";
    private static final String SPAYFW_PACKAGE = "com.samsung.android.spayfw";
    /** Wallet copies this into the x-smps-model-detail-id header on every request. */
    private static final String PROPERTY_PRODUCT_CODE = "ril.product_code";
    private static final String DEFAULT_PRODUCT_CODE = "SM-S9110ZKDCHC";
    private static final String GEAR_PACKAGE = "com.samsung.android.samsungpay.gear";
    /**
     * SE key management agent. Wallet does not touch the eSE itself: it asks SKMS to
     * run a job, and SKMS reaches the chip through the Samsung SemService binder.
     */
    private static final String SKMS_PACKAGE = "com.skms.android.agent";
    /** SamsungSEAgent: exported eSE service (com.samsung.android.ese). */
    private static final String SE_AGENT_PACKAGE = "com.samsung.android.ese";
    private static final String SE_AGENT_FILTER = "x0.b";
    private static final String SE_AGENT_SECURITY =
            "com.samsung.android.ese.base.security.e";
    private static final Set<Class<?>> HOOKED_SE_AGENT_CLASSES =
            Collections.synchronizedSet(new HashSet<Class<?>>());
    private static final String SEM_SERVICE_MANAGER =
            "com.samsung.android.service.SemService.SemServiceManager";
    private static final String COUNTRY_SELECTOR =
            "com.samsung.android.spay.common.util.CountryISOSelector";
    private static final String COUNTRY_CLASS =
            "com.samsung.android.spay.common.constant.Country";
    private static final String SERVICE_TYPE_TABLE =
            "com.samsung.android.spay.common.servicetype.ServiceTypeTable";
    private static final String TRANSIT_UTILS =
            "com.samsung.android.spay.vas.transportcard.utils.TransitUtils";
    private static final String RTSM_IFACE_MANAGER =
            "com.samsung.rtsm.iface.RTsmIfaceManager";
    private static final String RTSM_IFACE_MANAGER_BASE =
            "com.samsung.rtsm.iface.RTsmIfaceManagerBase";
    private static final String RTSM_HTTP_UTIL = "com.samsung.rtsm.net.HttpUtil";
    private static final String RTSM_HTTP_CLIENT = "j.c";
    /**
     * Transit card API layer (used by the "transfer an existing card to this phone"
     * flow, which does not go through RTSM). Only instrumented for probes.
     */
    private static final String COMMON_REQUESTER =
            "com.samsung.android.spay.vas.transportcard.utils.network.CommonRequester";
    private static final String API_REQUESTER_SH =
            "com.samsung.android.spay.vas.transportcard.utils.network.ApiRequesterSH";
    private static final String NETWORK_HELPER = "wl1";
    /** UnionPay real-name check TSM request (lives in the CUP plugin loader). */
    private static final String CUP_REAL_NAME_CHECK =
            "com.samsung.android.spayfw.chn.core.bankcard.cup.tsmrequest.RealNameCheckRequest";
    private static final String CUP_TSM_HANDLER =
            "com.samsung.android.spayfw.chn.core.bankcard.cup.CUPTsmHandler";
    private static final String CIF_REQUEST =
            "com.samsung.android.spay.common.volleyhelper.CommonCIFRequest";
    private static final String VOLLEY_NETWORK = "com.android.volley.toolbox.BasicNetwork";
    private static final String OKHTTP_CHAIN = "okhttp3.internal.http.RealInterceptorChain";
    private static final String VOLLEY_QUEUE = "com.android.volley.RequestQueue";
    /** CIF body containers: a(String,String) appends one key/value pair. */
    private static final String[] CIF_BODY_CLASSES = {
            "com.samsung.android.spay.common.volleyhelper.CommonBodyParams",
            "com.samsung.android.spay.common.volleyhelper.BodyJsonString",
            "com.samsung.android.spay.common.volleyhelper.BodyEncryptionContentJsonString",
            "com.samsung.android.spay.common.volleyhelper.CommonBodyRawString",
    };
    private static final String REQUESTER_HANDLER =
            "com.samsung.android.spay.vas.transportcard.utils.network.CommonRequester$1";
    private static final String SKMS_AGENT_PROXY =
            "com.skms.android.agent.SKMSAgent$Stub$Proxy";
    /**
     * Smart door card (智能门卡, "dummy key") module. The whole feature is hidden
     * behind DummyKeyInterfaceImpl.isDummyKeySupportedCHN(), which logs
     * "isSupportDummyKey:false" on this device, so Wallet never renders the door key
     * dashboard entry, never offers the add-card flow and never exposes the
     * quick-access card.
     */
    private static final String DUMMY_KEY_INTERFACE_IMPL =
            "com.samsung.android.spay.vas.dummykey.controller.DummyKeyInterfaceImpl";
    private static final String DUMMY_KEY_SUPPORT_METHOD = "isDummyKeySupportedCHN";
    private static final String CN_COMMON_PREF =
            "com.samsung.android.spay.common.util.pref.CNCommonPref";
    /**
     * CNCommonPref.F() reads one boolean preference with default false. That flag is
     * what the door key support check ends up returning, so it is the real gate.
     */
    private static final String CN_DOORKEY_FLAG_METHOD = "F";
    /**
     * NFC mode gate in front of the door card reader. ReadFragment.onResume() shows
     * "set NFC to read/write mode" whenever NfcController.i() is false, and on this
     * Android 17 build the mode probe it relies on never reports the read/write value,
     * so the wizard can never continue.
     */
    private static final String NFC_CONTROLLER =
            "com.samsung.android.spay.common.util.NfcController";
    private static final String NFC_READY_METHOD = "i";
    private static final String NFC_MODE_METHOD = "f";
    private static final String NFC_ENABLED_METHOD = "h";
    private static final String XSHIELD_DECRYPT = "com.xshield.dc";
    /**
     * Shared log helper used by the wallet for "[tag] message:boolean" lines. The
     * door key support decision is printed through it, so hooking it and walking the
     * stack pinpoints the method that really computes isSupportDummyKey.
     */
    private static final String DEBUG_LOG_HELPER = "ze1";
    private static final String DEBUG_LOG_METHOD = "y";
    /**
     * Encrypted-string ids that matter for the door key gate. They are passed to
     * com.xshield.dc for lazy decryption, so hooking the decryptor and filtering on
     * these ids recovers the preference name and the log texts without touching any
     * business logic.
     */
    private static final int DC_ID_DOORKEY_PREF = 0x2e52d303;
    private static final int DC_ID_LOG_TAG = 0xa7a73d41;
    private static final String SKMS_JOB_METHOD = "jobExecutorManager";
    private static final String SKMS_ERROR_ESE = "90202009";
    private static final String SKMS_FAKE_SUCCESS = "00000001";
    private static final String TARGET_MODEL = "SM-S9110";
    private static final String HEADER_MODEL = "x-sptsm-model";
    private static final String HEADER_CPLC = "x-sptsm-cplc";
    private static final String HEADER_INSTANCE_ID = "x-sptsm-instance-id";
    private static final String HEADER_IMEI = "x-sptsm-imei";
    private static final int TRANSFER_MASK_4 = 0x4;
    private static final int TRANSFER_MASK_40 = 0x40;
    private static final long SETTINGS_CACHE_TTL_MS = 10000L;
    /**
     * Legal step name inside an RTSM startScript script. The SDK splits the script
     * on '-' and dispatches every token, so "createAMSD-putKeyARACIns-init" becomes
     * three operations. Sending "deleteAMSD" alone runs the SDK's own delete path,
     * which is the only supported way to drop the stale server-side SSD record.
     */
    private static final String RTSM_STEP_DELETE_AMSD = "deleteAMSD";
    private static final long DELETE_SSD_DELAY_MS = 3000L;
    private static final Set<String> PURGED_INSTANCE_KEYS =
            Collections.synchronizedSet(new HashSet<String>());
    private static final String TRANSIT_API_REQUESTER =
            "com.samsung.android.spay.vas.transportcard.utils.network.ApiRequester";
    private static final String TRANSIT_ORDER_URL_FRAGMENT = "getunfinishedorder";
    private static final Set<String> CANCELLED_ORDER_NOS =
            Collections.synchronizedSet(new HashSet<String>());
    private static final java.util.concurrent.BlockingQueue<String[]> PENDING_CANCEL_ORDERS =
            new java.util.concurrent.LinkedBlockingQueue<String[]>();
    private static volatile Object transitApiRequesterRef;
    private static volatile Object commonRequesterRef;
    private static volatile String lastUnfinishedQueryTsmId = "";
    private static final int TRANSIT_CANCEL_ORDER_API_CODE = 4021;
    private static final String TRANSIT_CANCEL_ORDER_PATH =
            "payment/v1.0/pmt/transit/cancelorder";
    private static volatile boolean cancelWorkerStarted;

    private static final Map<String, String> REGION_PROPERTY_OVERRIDES;
    private static final Map<String, String> MODEL_PROPERTY_OVERRIDES;
    private static final Set<Class<?>> HOOKED_SELECTOR_CLASSES;
    private static final Set<Class<?>> HOOKED_TRANSIT_CLASSES;
    private static final Set<Class<?>> HOOKED_RTSM_MANAGER_CLASSES;
    private static final Set<Class<?>> HOOKED_RTSM_BASE_CLASSES;
    private static final Set<Class<?>> HOOKED_RTSM_HTTP_CLASSES;
    private static final Set<Class<?>> HOOKED_HTTP_CLIENT_CLASSES;
    private static final Set<Class<?>> HOOKED_SKMS_PROXY_CLASSES;
    private static final Set<Class<?>> HOOKED_DOORKEY_CLASSES;
    private static final Set<Class<?>> HOOKED_DOORKEY_PREF_CLASSES;
    private static final Set<Class<?>> HOOKED_NFC_CLASSES;
    private static final Set<Class<?>> HOOKED_SEM_SERVICE_CLASSES;
    private static final Set<Class<?>> HOOKED_COMMON_REQUESTER_CLASSES;
    private static final Set<Class<?>> INSTRUMENTED_CALLBACK_CLASSES;
    private static final Set<Class<?>> HOOKED_API_REQUESTER_CLASSES;
    private static final Set<Class<?>> HOOKED_NETWORK_HELPER_CLASSES;
    private static final Set<Class<?>> HOOKED_REQUESTER_HANDLER_CLASSES;
    private static final Set<Class<?>> HOOKED_CIF_REQUEST_CLASSES;
    private static final Set<Class<?>> HOOKED_CIF_BODY_CLASSES;
    private static final Set<Class<?>> HOOKED_VOLLEY_CLASSES;
    private static final Set<Class<?>> HOOKED_OKHTTP_CLASSES;
    private static final Set<Class<?>> HOOKED_VOLLEY_QUEUE_CLASSES;

    private static volatile Context fallbackContext;
    private static volatile Settings cachedSettings;
    private static volatile long cachedSettingsTimestamp;
    private static volatile boolean buildModelSpoofed;
    private static volatile boolean settingsFailureLogged;
    private static volatile boolean transitOverrideAnnounced;
    private static volatile boolean transferOverrideAnnounced;
    private static volatile boolean rtsmInitOverrideAnnounced;
    private static volatile boolean rtsmHeaderOverrideAnnounced;
    private static volatile boolean skmsRawLogged;
    private static volatile boolean skmsFakeAnnounced;
    private static volatile boolean amsdTypeAnnounced;
    private static volatile boolean httpProbeAnnounced;
    private static volatile boolean deleteSsdTriggered;
    private static volatile boolean purgeFailedCards;
    private static volatile boolean doorkeyOverrideAnnounced;
    private static volatile boolean doorkeyDecisionLogged;
    private static volatile boolean doorkeyFlagLogged;
    private static volatile boolean nfcModeOverrideAnnounced;
    private static volatile int nfcModeLogCount;
    private static volatile int requesterLogCount;
    private static volatile int cifParamLogCount;
    private static volatile int volleyLogCount;
    private static volatile int cifModelLogCount;
    private static volatile int okhttpLogCount;
    private static volatile boolean seAgentFilterAnnounced;
    private static final Set<Class<?>> HOOKED_SKMS_HTTP_CLASSES =
            Collections.synchronizedSet(new HashSet<Class<?>>());
    private static final Set<Class<?>> HOOKED_TOKENV2_CLASSES =
            Collections.synchronizedSet(new HashSet<Class<?>>());
    private static volatile int skmsHttpLogCount;
    private static volatile boolean seAgentSecurityAnnounced;
    private static volatile boolean eseOpenAnnounced;
    private static volatile int eseApduCount;
    private static volatile int dcLogCount;
    private static volatile int callerLogCount;
    private static volatile Object capturedManager;
    private static volatile Object[] capturedStartArgs;

    static {
        Map<String, String> region = new HashMap<>();
        region.put("ro.csc.sales_code", "CHC");
        region.put("ril.sales_code", "CHC");
        region.put("ro.csc.omcnw_code", "CHC");
        region.put("ro.csc.official_csc", "CHC");
        region.put("ro.csc.csc_code", "CHC");
        region.put("ro.csc.country_code", "CN");
        region.put("ro.csc.countryiso_code", "CN");
        region.put("gsm.sim.operator.iso-country", "cn");
        region.put("gsm.operator.iso-country", "cn");
        REGION_PROPERTY_OVERRIDES = Collections.unmodifiableMap(region);

        Map<String, String> model = new HashMap<>();
        model.put("ro.product.model", TARGET_MODEL);
        model.put("ro.product.model_for_attestation", TARGET_MODEL);
        model.put("ro.product.odm.model", TARGET_MODEL);
        model.put("ro.product.vendor.model", TARGET_MODEL);
        model.put("ro.product.vendor_dlkm.model", TARGET_MODEL);
        model.put("ro.product.system.model", TARGET_MODEL);
        model.put("ro.product.system_dlkm.model", TARGET_MODEL);
        model.put("ro.product.system_ext.model", TARGET_MODEL);
        model.put("ro.product.product.model", TARGET_MODEL);
        model.put("ro.product.bootimage.model", TARGET_MODEL);
        model.put("ro.boot.sales_code", "CHC");
        model.put("persist.audio.sales_code", "CHC");
        MODEL_PROPERTY_OVERRIDES = Collections.unmodifiableMap(model);

        HOOKED_SELECTOR_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_TRANSIT_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_RTSM_MANAGER_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_RTSM_BASE_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_RTSM_HTTP_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_HTTP_CLIENT_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_SKMS_PROXY_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_DOORKEY_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_DOORKEY_PREF_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_NFC_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_SEM_SERVICE_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_COMMON_REQUESTER_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        INSTRUMENTED_CALLBACK_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_API_REQUESTER_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_NETWORK_HELPER_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_REQUESTER_HANDLER_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_CIF_REQUEST_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_CIF_BODY_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_VOLLEY_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_OKHTTP_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
        HOOKED_VOLLEY_QUEUE_CLASSES =
                Collections.synchronizedSet(new HashSet<Class<?>>());
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam loadPackageParam)
            throws Throwable {
        String packageName = loadPackageParam.packageName;
        if (SKMS_PACKAGE.equals(packageName)) {
            /*
             * Deliberately limited to the SE channel: SKMS decides nothing about
             * region or model, and rewriting its view of the device could change what
             * it reports to the key server, which is exactly the signal we want to
             * observe untouched.
             */
            log("loading SKMS process=" + loadPackageParam.processName);
            /*
             * SKMS was deliberately left unhooked to observe its real reports;
             * that observation pinned the 90202009 root cause on the SKMS
             * backend withholding encryptedAllowList for unknown deviceModel
             * values. The identity spoof is now available behind a switch.
             */
            installEarlyBuildModelHook(loadPackageParam.classLoader, false);
            hookSemService(loadPackageParam.classLoader);
            tryHookSkmsHttpProbe(loadPackageParam.classLoader);
            return;
        }

        if (SE_AGENT_PACKAGE.equals(packageName)) {
            log("loading SamsungSEAgent process=" + loadPackageParam.processName);
            tryHookSeAgentFilter(loadPackageParam.classLoader);
            return;
        }

        boolean isSpay = SPAY_PACKAGE.equals(packageName);
        boolean isSpayFw = SPAYFW_PACKAGE.equals(packageName);
        boolean isGear = GEAR_PACKAGE.equals(packageName);
        if (!isSpay && !isSpayFw && !isGear) {
            return;
        }

        log("loading package=" + packageName + " process=" + loadPackageParam.processName);

        installEarlyBuildModelHook(loadPackageParam.classLoader, true);
        hookProperties("android.os.SystemProperties");
        hookProperties("android.os.SemSystemProperties");
        hookTelephonyCountryIso(loadPackageParam.classLoader);
        installDynamicClassLoaderHooks();
        tryHookTokenV2Toast(loadPackageParam.classLoader);

        tryHookCountrySelector(loadPackageParam.classLoader);
        tryHookRtsmClasses(loadPackageParam.classLoader);
        tryHookSkmsProxy(loadPackageParam.classLoader);
        if (isSpay) {
            hookServiceTypeTable(loadPackageParam.classLoader);
            tryHookTransitUtils(loadPackageParam.classLoader);
            tryHookDummyKey(loadPackageParam.classLoader);
            tryHookCommonRequester(loadPackageParam.classLoader);
            tryHookApiRequesterSh(loadPackageParam.classLoader);
            tryHookNetworkHelper(loadPackageParam.classLoader);
        }
    }

    /**
     * Logs the SKMS agent's HTTP layer (class h0.a) so the raw backend request
     * and response for the encryptedAllowList flow become visible. The agent
     * itself only logs "No value for encryptedAllowList", which hides whether
     * the backend answered with an error code or an empty payload.
     */
    private static void tryHookSkmsHttpProbe(ClassLoader classLoader) {
        try {
            Class<?> httpClass = XposedHelpers.findClassIfExists("h0.a", classLoader);
            if (httpClass == null) {
                log("SKMS http class h0.a not found");
                return;
            }
            if (!HOOKED_SKMS_HTTP_CLASSES.add(httpClass)) {
                return;
            }
            int installed = 0;
            for (Method method : httpClass.getDeclaredMethods()) {
                boolean interesting = method.getReturnType() == String.class;
                for (Class<?> type : method.getParameterTypes()) {
                    if (type == String.class || type.getName().endsWith("SKMSData")) {
                        interesting = true;
                        break;
                    }
                }
                if (!interesting || method.isSynthetic()) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!getSettings().probeHttp || skmsHttpLogCount >= 40) {
                            return;
                        }
                        skmsHttpLogCount++;
                        StringBuilder args = new StringBuilder();
                        for (Object arg : param.args) {
                            if (arg instanceof String || arg instanceof Integer) {
                                args.append(String.valueOf(arg)).append(' ');
                            }
                        }
                        log("skms-http " + method.getName() + "("
                                + abbreviate(args.toString().trim(), 160) + ") -> "
                                + abbreviate(String.valueOf(param.getResult()), 420));
                    }
                });
                installed++;
            }
            log("SKMS http probe installed on " + installed + " methods");
        } catch (Throwable throwable) {
            log("SKMS http probe failed: " + throwable);
        }
    }

    /**
     * The UnionPay real-name face verification never launches its UI; the flow
     * short-circuits into a Toast via TokenV2Utils.s(String). Logging the
     * message plus the caller stack identifies the gate that suppresses the
     * face SDK.
     */
    private static void tryHookTokenV2Toast(ClassLoader classLoader) {
        try {
            Class<?> utils = XposedHelpers.findClassIfExists(
                    "com.samsung.android.spay.tokenV2.utils.TokenV2Utils", classLoader);
            if (utils != null && HOOKED_TOKENV2_CLASSES.add(utils)) {
                hookTokenV2Methods(utils);
            }
            /*
             * VerifyManager.f is the gate that shows 实名认证失败 before the
             * UnionPay face SDK launches; its class definition is missing from
             * the local dumps, so hook it blind at runtime.
             */
            /*
             * VerifyManager is intentionally NOT hooked here: resolving it in
             * the CUP plugin classloader (Vector fires XC_LoadPackage per
             * classloader) aborts with NoClassDefFoundError on
             * RealNameCheckRequest$RealNameCheckCallback and crashes the app.
             * The plugin classes themselves are covered by the dynamic-load
             * hook for CUP_REAL_NAME_CHECK / CUP_TSM_HANDLER instead.
             */
            if (utils == null) {
                log("TokenV2 probe: no target classes found");
            }
        } catch (Throwable throwable) {
            log("TokenV2 probe failed: " + throwable);
        }
    }

    /** Logs every declared method of a small controller/callback class. */
    private static void hookAllLogged(Class<?> owner) {
        /*
         * Per-method guard: some VerifyManager signatures reference
         * RealNameCheckRequest$RealNameCheckCallback, which only resolves in the
         * spayfw plugin classloader. Resolving such a parameter type throws
         * NoClassDefFoundError - hooking those methods crashes the app, so skip
         * them individually instead of failing the whole probe. Even
         * getDeclaredMethods() can trigger class verification, hence the
         * outer guard as well.
         */
        try {
        int installed = 0;
        int skipped = 0;
        for (Method method : owner.getDeclaredMethods()) {
            try {
                if (method.isSynthetic() || "<init>".equals(method.getName())) {
                    continue;
                }
                method.getParameterTypes();
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        StringBuilder args = new StringBuilder();
                        for (Object arg : param.args) {
                            args.append(abbreviate(String.valueOf(arg), 120)).append(' ');
                        }
                        log("tokenV2 " + owner.getSimpleName() + "."
                                + method.getName() + "(" + args.toString().trim() + ")");
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.getResult() != null) {
                            log("tokenV2 " + owner.getSimpleName() + "."
                                    + method.getName() + " -> "
                                    + abbreviate(String.valueOf(param.getResult()), 160));
                        }
                    }
                });
                installed++;
            } catch (Throwable unresolvable) {
                skipped++;
            }
        }
        log("tokenV2 all-method probe on " + owner.getSimpleName()
                + ": " + installed + " hooked, " + skipped + " skipped");
        } catch (Throwable verificationFailure) {
            log("tokenV2 all-method probe aborted on " + owner.getSimpleName()
                    + ": " + verificationFailure);
        }
    }

    private static void hookTokenV2Methods(Class<?> owner) {
        int installed = 0;
        for (Method method : owner.getDeclaredMethods()) {
          try {
            Class<?>[] parameterTypes = method.getParameterTypes();
                boolean interesting = "s".equals(method.getName())
                        && parameterTypes.length == 1
                        && parameterTypes[0] == String.class;
                interesting |= "r".equals(method.getName())
                        && parameterTypes.length == 1
                        && parameterTypes[0] == Integer.TYPE;
                interesting |= "q".equals(method.getName())
                        && parameterTypes.length == 3
                        && parameterTypes[0] == String.class
                        && android.app.Activity.class.isAssignableFrom(parameterTypes[1]);
                if (!interesting) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        StringBuilder args = new StringBuilder();
                        for (Object arg : param.args) {
                            args.append(String.valueOf(arg)).append(' ');
                        }
                        log("tokenV2 " + owner.getSimpleName() + "."
                                + method.getName() + "(" + args.toString().trim()
                                + ") caller=\n"
                                + android.util.Log.getStackTraceString(new Throwable()));
                    }
                });
                installed++;
          } catch (Throwable unresolvable) {
            // skip methods whose parameter types do not resolve in this loader
          }
        }
        log("TokenV2 probe installed on " + owner.getSimpleName()
                + ": " + installed + " methods");
    }

    /**
     * SamsungSEAgent only serves callers whose package name and signature pass
     * x0.b.d(int, String, ese.e); this module is not on that list, so every call
     * comes back as ERROR_PERMISSION (=10000013). Forcing the filter to accept lets
     * us enumerate what the eSE agent can actually do.
     */
    private static void tryHookSeAgentFilter(ClassLoader classLoader) {
        try {
            Class<?> filterClass = XposedHelpers.findClassIfExists(
                    SE_AGENT_FILTER, classLoader);
            if (filterClass == null) {
                log("SamsungSEAgent filter class not found: " + SE_AGENT_FILTER);
                return;
            }
            if (!HOOKED_SE_AGENT_CLASSES.add(filterClass)) {
                return;
            }
            int installed = 0;
            for (Method method : filterClass.getDeclaredMethods()) {
                if (!"d".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 3 || parameterTypes[0] != Integer.TYPE) {
                    continue;
                }
                if (method.getReturnType() != Boolean.TYPE) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().fakeSeAgent) {
                            return;
                        }
                        param.setResult(Boolean.TRUE);
                        if (!seAgentFilterAnnounced) {
                            seAgentFilterAnnounced = true;
                            log("SamsungSEAgent caller filter bypassed");
                        }
                    }
                });
                installed++;
            }
            log("SamsungSEAgent filter hook installed (" + installed + " methods)");

            Class<?> securityClass = XposedHelpers.findClassIfExists(
                    SE_AGENT_SECURITY, classLoader);
            if (securityClass != null) {
                int secured = 0;
                for (Method method : securityClass.getDeclaredMethods()) {
                    if (!"e".equals(method.getName())) {
                        continue;
                    }
                    Class<?>[] parameterTypes = method.getParameterTypes();
                    if (parameterTypes.length != 4
                            || parameterTypes[0] != String.class
                            || method.getReturnType() != Boolean.TYPE) {
                        continue;
                    }
                    method.setAccessible(true);
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (!getSettings().fakeSeAgent) {
                                return;
                            }
                            param.setResult(Boolean.TRUE);
                            if (!seAgentSecurityAnnounced) {
                                seAgentSecurityAnnounced = true;
                                log("SamsungSEAgent access check "
                                        + param.args[1] + "." + param.args[3] + " -> allowed");
                            }
                        }
                    });
                    secured++;
                }
                log("SamsungSEAgent security hook installed (" + secured + " methods)");
            }
        } catch (Throwable throwable) {
            log("SamsungSEAgent filter hook failed: " + throwable);
        }
    }

    private static void tryHookNetworkHelper(ClassLoader classLoader) {
        try {
            Class<?> helperClass = XposedHelpers.findClassIfExists(NETWORK_HELPER, classLoader);
            if (helperClass == null) {
                log("network helper " + NETWORK_HELPER + " not found");
                return;
            }
            hookNetworkHelper(helperClass);
        } catch (Throwable throwable) {
            log("network helper hook failed: " + throwable);
        }
    }

    private static void tryHookApiRequesterSh(ClassLoader classLoader) {
        try {
            Class<?> requesterClass = XposedHelpers.findClassIfExists(
                    API_REQUESTER_SH, classLoader);
            if (requesterClass == null) {
                log("ApiRequesterSH not found, transit request probe skipped");
                return;
            }
            hookApiRequesterSh(requesterClass);
        } catch (Throwable throwable) {
            log("ApiRequesterSH hook failed: " + throwable);
        }
    }

    private static void tryHookCommonRequester(ClassLoader classLoader) {
        try {
            Class<?> requesterClass = XposedHelpers.findClassIfExists(
                    COMMON_REQUESTER, classLoader);
            if (requesterClass == null) {
                log("CommonRequester not found, transit api probe skipped");
                return;
            }
            hookCommonRequester(requesterClass);
            Class<?> cifClass = XposedHelpers.findClassIfExists(CIF_REQUEST, classLoader);
            if (cifClass != null) {
                hookCifRequest(cifClass);
            }
            for (String bodyClassName : CIF_BODY_CLASSES) {
                Class<?> bodyClass = XposedHelpers.findClassIfExists(
                        bodyClassName, classLoader);
                if (bodyClass != null) {
                    hookCifBodyClass(bodyClass);
                } else {
                    log("CIF body class not found: " + bodyClassName);
                }
            }
            Class<?> queueClass = XposedHelpers.findClassIfExists(
                    VOLLEY_QUEUE, classLoader);
            if (queueClass != null) {
                hookVolleyQueue(queueClass);
            }
            Class<?> okhttpChain = XposedHelpers.findClassIfExists(
                    OKHTTP_CHAIN, classLoader);
            if (okhttpChain != null) {
                hookOkHttpChain(okhttpChain);
            }
            Class<?> networkClass = XposedHelpers.findClassIfExists(
                    VOLLEY_NETWORK, classLoader);
            if (networkClass != null) {
                hookVolleyNetwork(networkClass);
            } else {
                log("volley network class not found");
            }
            Class<?> handlerClass = XposedHelpers.findClassIfExists(
                    REQUESTER_HANDLER, classLoader);
            if (handlerClass != null) {
                hookRequesterHandler(handlerClass);
            } else {
                log("requester handler class not found");
            }
        } catch (Throwable throwable) {
            log("CommonRequester hook failed: " + throwable);
        }
    }

    private static void hookProperties(String className) {
        try {
            Class<?> propertiesClass = XposedHelpers.findClassIfExists(className, null);
            if (propertiesClass == null) {
                log(className + " not found");
                return;
            }

            int installed = 0;
            for (Method method : propertiesClass.getDeclaredMethods()) {
                if (!"get".equals(method.getName())) {
                    continue;
                }
                if (method.getReturnType() != String.class) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length == 0 || parameterTypes[0] != String.class) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args.length == 0 || !(param.args[0] instanceof String)) {
                            return;
                        }

                        String key = (String) param.args[0];
                        Settings settings = getSettings();
                        String replacement = REGION_PROPERTY_OVERRIDES.get(key);
                        if (replacement == null && settings.fakeRtsmModel
                                && MODEL_PROPERTY_OVERRIDES.containsKey(key)) {
                            replacement = effectiveModel(settings);
                        }
                        if (replacement == null && settings.fakeRtsmModel
                                && PROPERTY_PRODUCT_CODE.equals(key)) {
                            replacement = effectiveProductCode(settings);
                        }
                        if (replacement != null) {
                            param.setResult(replacement);
                        }
                    }
                });
                installed++;
            }

            if (installed == 0) {
                log("no String get(String...) found on " + className);
            } else {
                log("property hook installed: " + className + " (" + installed + " overloads)");
            }
        } catch (Throwable throwable) {
            log("property hook failed for " + className + ": " + throwable);
        }
    }

    /**
     * Applies the Build.MODEL override. Safe to call repeatedly: a no-op unless
     * the gate switch is on and the override has not landed yet. The retry
     * points exist because the module settings provider may not be reachable
     * at callApplicationOnCreate time (observed in the SKMS :remote process),
     * which used to leave the whole process un-spoofed for its lifetime.
     */
    private static void spoofBuildModel(String gate) {
        if (buildModelSpoofed) {
            return;
        }
        Settings settings = getSettings();
        boolean allowed = "skms".equals(gate)
                ? settings.fakeSkmsIdentity : settings.fakeRtsmModel;
        if (!allowed) {
            return;
        }
        String model = (settings.buildModel == null || settings.buildModel.length() == 0)
                ? TARGET_MODEL : settings.buildModel;
        try {
            XposedHelpers.setStaticObjectField(Build.class, "MODEL", model);
            buildModelSpoofed = true;
            log("Build.MODEL -> " + model + " (gate=" + gate + ")");
        } catch (Throwable throwable) {
            log("Build.MODEL override failed: " + throwable);
        }
    }

    /**
     * Applies the Build.MODEL override at the earliest point where the module
     * settings are reachable (Application context exists, providers installed,
     * but no Wallet business code has run yet). CommonSdkUtils caches
     * Build.MODEL into a static field on first use, so this must happen before
     * the first CommonSdkUtils.d() call - the RTSM-init hook fires too late.
     */
    private static void installEarlyBuildModelHook(
            ClassLoader classLoader, final boolean requireTransitGate) {
        try {
            Class<?> instrumentation = XposedHelpers.findClass(
                    "android.app.Instrumentation", classLoader);
            XposedBridge.hookAllMethods(instrumentation,
                    "callApplicationOnCreate", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args.length > 0 && param.args[0] instanceof Context) {
                        fallbackContext = (Context) param.args[0];
                    }
                    spoofBuildModel(requireTransitGate ? "wallet" : "skms");
                }
            });
            log("early Build.MODEL hook installed");
        } catch (Throwable throwable) {
            log("early Build.MODEL hook failed: " + throwable);
        }
    }

    private static void hookTelephonyCountryIso(ClassLoader classLoader) {
        try {
            Class<?> telephonyManager = XposedHelpers.findClassIfExists(
                    "android.telephony.TelephonyManager", classLoader);
            if (telephonyManager == null) {
                log("TelephonyManager not found");
                return;
            }

            XC_MethodHook countryIsoHook = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult("cn");
                }
            };
            XposedBridge.hookAllMethods(telephonyManager, "getSimCountryIso", countryIsoHook);
            XposedBridge.hookAllMethods(telephonyManager, "getNetworkCountryIso", countryIsoHook);
            log("telephony country ISO hook installed");
        } catch (Throwable throwable) {
            log("telephony hook failed: " + throwable);
        }
    }

    private static void installDynamicClassLoaderHooks() {
        XC_MethodHook loaderHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object result = param.getResult();
                if (!(result instanceof Class)) {
                    return;
                }

                Class<?> loadedClass = (Class<?>) result;
                String name = loadedClass.getName();
                if (COUNTRY_SELECTOR.equals(name)) {
                    hookCountrySelector(loadedClass);
                } else if (TRANSIT_UTILS.equals(name)) {
                    hookTransitUtils(loadedClass);
                } else if (RTSM_IFACE_MANAGER.equals(name)) {
                    hookRtsmManager(loadedClass);
                } else if (RTSM_IFACE_MANAGER_BASE.equals(name)) {
                    hookRtsmManagerBase(loadedClass);
                } else if (RTSM_HTTP_UTIL.equals(name)) {
                    hookRtsmHttpUtil(loadedClass);
                } else if (RTSM_HTTP_CLIENT.equals(name)) {
                    hookHttpClient(loadedClass);
                } else if (SKMS_AGENT_PROXY.equals(name)) {
                    hookSkmsProxy(loadedClass);
                } else if (DUMMY_KEY_INTERFACE_IMPL.equals(name)) {
                    hookDummyKeySupport(loadedClass);
                } else if (CN_COMMON_PREF.equals(name)) {
                    hookDoorkeyPrefFlag(loadedClass);
                } else if (COMMON_REQUESTER.equals(name)) {
                    hookCommonRequester(loadedClass);
                } else if (API_REQUESTER_SH.equals(name)) {
                    hookApiRequesterSh(loadedClass);
                } else if (NETWORK_HELPER.equals(name)) {
                    hookNetworkHelper(loadedClass);
                } else if (REQUESTER_HANDLER.equals(name)) {
                    hookRequesterHandler(loadedClass);
                } else if (CUP_REAL_NAME_CHECK.equals(name)) {
                    hookAllLogged(loadedClass);
                } else if (TRANSIT_API_REQUESTER.equals(name)) {
                    hookTransitApiRequester(loadedClass);
                } else if (CUP_TSM_HANDLER.equals(name)) {
                    hookAllLogged(loadedClass);
                } else if (CIF_REQUEST.equals(name)) {
                    hookCifRequest(loadedClass);
                } else if (isCifBodyClass(name)) {
                    hookCifBodyClass(loadedClass);
                } else if (VOLLEY_NETWORK.equals(name)) {
                    hookVolleyNetwork(loadedClass);
                } else if (OKHTTP_CHAIN.equals(name)) {
                    hookOkHttpChain(loadedClass);
                } else if (VOLLEY_QUEUE.equals(name)) {
                    hookVolleyQueue(loadedClass);
                }
            }
        };

        XposedBridge.hookAllMethods(ClassLoader.class, "loadClass", loaderHook);
        Class<?> baseDexClassLoader = XposedHelpers.findClassIfExists(
                "dalvik.system.BaseDexClassLoader", null);
        if (baseDexClassLoader != null) {
            XposedBridge.hookAllMethods(baseDexClassLoader, "findClass", loaderHook);
        }
        log("dynamic class loader hooks installed");
    }

    private static void tryHookRtsmClasses(ClassLoader classLoader) {
        try {
            Class<?> manager = XposedHelpers.findClassIfExists(
                    RTSM_IFACE_MANAGER, classLoader);
            if (manager != null) {
                hookRtsmManager(manager);
            }

            Class<?> managerBase = XposedHelpers.findClassIfExists(
                    RTSM_IFACE_MANAGER_BASE, classLoader);
            if (managerBase != null) {
                hookRtsmManagerBase(managerBase);
            }

            Class<?> httpUtil = XposedHelpers.findClassIfExists(
                    RTSM_HTTP_UTIL, classLoader);
            if (httpUtil != null) {
                hookRtsmHttpUtil(httpUtil);
            }

            Class<?> httpClient = XposedHelpers.findClassIfExists(
                    RTSM_HTTP_CLIENT, classLoader);
            if (httpClient != null) {
                hookHttpClient(httpClient);
            }
        } catch (Throwable throwable) {
            log("initial RTSM lookup skipped: " + throwable);
        }
    }

    private static void tryHookSkmsProxy(ClassLoader classLoader) {
        try {
            Class<?> proxy = XposedHelpers.findClassIfExists(SKMS_AGENT_PROXY, classLoader);
            if (proxy != null) {
                hookSkmsProxy(proxy);
            }
        } catch (Throwable throwable) {
            log("initial SKMS lookup skipped: " + throwable);
        }
    }

    private static void hookSkmsProxy(Class<?> proxyClass) {
        if (!HOOKED_SKMS_PROXY_CLASSES.add(proxyClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : proxyClass.getDeclaredMethods()) {
                if (!SKMS_JOB_METHOD.equals(method.getName())
                        || method.getReturnType() != String.class) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!getSettings().fakeEse) {
                            return;
                        }
                        Object result = param.getResult();
                        if (!(result instanceof String)) {
                            return;
                        }

                        String value = (String) result;
                        if (!skmsRawLogged) {
                            skmsRawLogged = true;
                            log("SKMS " + SKMS_JOB_METHOD + " raw result: " + value);
                        }
                        if (!value.contains(SKMS_ERROR_ESE)) {
                            return;
                        }

                        String rewritten = value.replace(SKMS_ERROR_ESE, SKMS_FAKE_SUCCESS);
                        param.setResult(rewritten);
                        if (!skmsFakeAnnounced) {
                            skmsFakeAnnounced = true;
                            log("SKMS eSE " + SKMS_ERROR_ESE + " -> " + SKMS_FAKE_SUCCESS
                                    + " (" + value + " => " + rewritten + ")");
                        }
                    }
                });
                installed++;
            }

            if (installed == 0) {
                log("SKMS proxy hook NOT installed: no " + SKMS_JOB_METHOD
                        + "() returning String");
            } else {
                log("SKMS proxy hook installed (" + installed + " methods)");
            }
        } catch (Throwable throwable) {
            HOOKED_SKMS_PROXY_CLASSES.remove(proxyClass);
            log("SKMS proxy hook failed: " + throwable);
        }
    }

    private static void hookRtsmManager(Class<?> managerClass) {
        if (!HOOKED_RTSM_MANAGER_CLASSES.add(managerClass)) {
            return;
        }

        try {
            int installed = 0;
            for (Method method : managerClass.getDeclaredMethods()) {
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (!"init".equals(method.getName())
                        || parameterTypes.length != 5
                        || !Context.class.isAssignableFrom(parameterTypes[0])
                        || parameterTypes[1] != String.class) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args.length > 0 && param.args[0] instanceof Context) {
                            fallbackContext = (Context) param.args[0];
                        }
                        if (param.args.length < 2 || !(param.args[1] instanceof String)) {
                            return;
                        }
                        if (!getSettings().fakeRtsmModel) {
                            return;
                        }
                        spoofBuildModel("wallet");

                        String originalModel = (String) param.args[1];
                        if (TARGET_MODEL.equals(originalModel)) {
                            return;
                        }

                        param.args[1] = TARGET_MODEL;
                        if (!rtsmInitOverrideAnnounced) {
                            rtsmInitOverrideAnnounced = true;
                            log("RTSM init model " + originalModel + " -> " + TARGET_MODEL);
                        }
                    }
                });
                installed++;
            }
            if (installed == 0) {
                log("RTSM init signature not found");
            } else {
                log("RTSM init hook installed (disabled by default)");
            }
        } catch (Throwable throwable) {
            HOOKED_RTSM_MANAGER_CLASSES.remove(managerClass);
            log("RTSM init hook failed: " + throwable);
        }
    }

    /**
     * startScript(String mainInstanceId, String subInstanceId, String commands,
     *             int channelType, String amsdType, int featureSetType, String uid)
     *
     * amsdType selects the AMSD AID / ARAC AID table inside the RTSM SDK
     * (SAMSUNG / FUDAN / JJJ / CUP / SNB). Overriding it lets us test whether the
     * server rejects the request because of the AMSD channel type rather than
     * because of the eSE CPLC.
     */
    private static void hookRtsmManagerBase(Class<?> baseClass) {
        if (!HOOKED_RTSM_BASE_CLASSES.add(baseClass)) {
            return;
        }

        try {
            int installed = 0;
            for (Method method : baseClass.getDeclaredMethods()) {
                if (!"startScript".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 7
                        || parameterTypes[0] != String.class
                        || parameterTypes[1] != String.class
                        || parameterTypes[2] != String.class
                        || parameterTypes[3] != Integer.TYPE
                        || parameterTypes[4] != String.class
                        || parameterTypes[5] != Integer.TYPE
                        || parameterTypes[6] != String.class) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        Settings settings = getSettings();
                        Object original = param.args[4];
                        log("startScript: main=" + param.args[0]
                                + " sub=" + param.args[1]
                                + " commands=" + param.args[2]
                                + " channelType=" + param.args[3]
                                + " amsdType=" + original
                                + " featureSetType=" + param.args[5]
                                + " uid=" + param.args[6]);

                        if (!deleteSsdTriggered) {
                            capturedManager = param.thisObject;
                            capturedStartArgs = new Object[]{
                                    param.args[0], param.args[1], param.args[3],
                                    param.args[4], param.args[5], param.args[6],
                            };
                        }
                        if (purgeFailedCards
                                && String.valueOf(param.args[2]).contains("createAMSD")) {
                            capturedPurgeManager = param.thisObject;
                            capturedPurgeArgs = new Object[]{
                                    param.args[0], param.args[1], param.args[3],
                                    param.args[4], param.args[5], param.args[6],
                            };
                        }

                        String override = settings.rtsmAmsdType;
                        if (override == null || override.length() == 0) {
                            return;
                        }
                        if (override.equalsIgnoreCase(String.valueOf(original))) {
                            return;
                        }

                        param.args[4] = override.toUpperCase();
                        if (!amsdTypeAnnounced) {
                            amsdTypeAnnounced = true;
                            log("amsdType " + original + " -> " + param.args[4]);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        maybePurgeFailedCard(param.getResult());
                        if (!getSettings().deleteSsd || deleteSsdTriggered) {
                            return;
                        }
                        deleteSsdTriggered = true;

                        Object manager = capturedManager;
                        Object[] args = capturedStartArgs;
                        if (manager == null || args == null) {
                            log("deleteSSD skipped: no captured startScript context");
                            return;
                        }
                        log("deleteSSD: previous run " + describeResult(param.getResult())
                                + ", scheduling " + RTSM_STEP_DELETE_AMSD
                                + " in " + DELETE_SSD_DELAY_MS + "ms");
                        scheduleDeleteAmsd(manager, args);
                    }
                });
                installed++;
            }

            if (installed == 0) {
                log("RTSM startScript hook NOT installed: 7-arg signature not found");
            } else {
                log("RTSM startScript hook installed (" + installed + " methods)");
            }
        } catch (Throwable throwable) {
            HOOKED_RTSM_BASE_CLASSES.remove(baseClass);
            log("RTSM startScript hook failed: " + throwable);
        }
    }

    /**
     * 清除不可下载卡片：when the purge switch is on, every FAILED download
     * attempt (createAMSD script, non-zero result code) is followed by the
     * SDK's own deleteAMSD for the same instance, deduplicated per instance id
     * per process. This cleans the eSE and the TSM server-side SSD left behind
     * by cards that can never finish downloading on this device.
     */
    private static volatile Object capturedPurgeManager;
    private static volatile Object[] capturedPurgeArgs;

    private static void maybePurgeFailedCard(Object result) {
        if (!purgeFailedCards || capturedPurgeArgs == null) {
            return;
        }
        String described = describeResult(result);
        if (described.startsWith("code=0 ")) {
            return; // download still progressing / succeeded - keep the card
        }
        final Object manager = capturedPurgeManager;
        final Object[] captured = capturedPurgeArgs;
        capturedPurgeArgs = null;
        String dedupKey = String.valueOf(captured[0]);
        if (!PURGED_INSTANCE_KEYS.add(dedupKey)) {
            return;
        }
        log("purge: failed download for " + dedupKey
                + " (" + abbreviate(described, 120) + "), scheduling deleteAMSD");
        scheduleDeleteAmsd(manager, captured);
    }

    /** Recursively pulls {order_no, tsm_id, instance_id} triples out of the
     * getunfinishedorder response and queues them for cancellation. */
    private static void collectUnfinishedOrders(String body) {
        try {
            log("unfinished-order raw " + abbreviate(body, 1500));
            org.json.JSONObject json;
            try {
                json = new org.json.JSONObject(body);
            } catch (org.json.JSONException arrayRoot) {
                json = new org.json.JSONObject();
                json.put("root", new org.json.JSONArray(body));
            }
            collectOrdersFrom(json);
        } catch (Throwable throwable) {
            log("unfinished-order parse failed: " + throwable);
        }
    }

    private static void collectOrdersFrom(Object node) {
        if (node instanceof org.json.JSONObject) {
            org.json.JSONObject object = (org.json.JSONObject) node;
            if (object.has("order_no")) {
                String orderNo = object.optString("order_no", "");
                String tsmId = object.optString("tsm_id", "");
                if (tsmId.length() == 0) {
                    tsmId = object.optString("tsmId", "");
                }
                if (tsmId.length() == 0) {
                    tsmId = object.optString("tid", "");
                }
                if (tsmId.length() == 0) {
                    tsmId = lastUnfinishedQueryTsmId;
                }
                String instanceId = object.optString("instance_id", "");
                if (orderNo.length() > 0
                        && CANCELLED_ORDER_NOS.add(orderNo)) {
                    log("purge: queueing cancelorder order_no=" + orderNo
                            + " tsm_id=" + tsmId + " instance_id=" + instanceId);
                    PENDING_CANCEL_ORDERS.add(new String[]{orderNo, tsmId, instanceId});
                    if (!cancelWorkerStarted) {
                        cancelWorkerStarted = true;
                        startCancelWorker();
                    }
                }
                return;
            }
            java.util.Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                collectOrdersFrom(object.opt(keys.next()));
            }
        } else if (node instanceof org.json.JSONArray) {
            org.json.JSONArray array = (org.json.JSONArray) node;
            for (int i = 0; i < array.length(); i++) {
                collectOrdersFrom(array.opt(i));
            }
        }
    }

    /** Captures the live transit ApiRequester instance for reflective calls. */
    private static void hookTransitApiRequester(Class<?> requesterClass) {
        try {
            int installed = 0;
            for (Method method : requesterClass.getDeclaredMethods()) {
                if (method.isSynthetic()) {
                    continue;
                }
                try {
                    method.getParameterTypes();
                } catch (Throwable unresolvable) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.thisObject != null) {
                            transitApiRequesterRef = param.thisObject;
                        }
                    }
                });
                installed++;
            }
            log("transit ApiRequester capture installed (" + installed + " methods)");
        } catch (Throwable throwable) {
            log("transit ApiRequester capture failed: " + throwable);
        }
    }

    /** Cancels queued unfinished orders through the wallet's own transit
     * dispatch: wl1.x(CommonRequester, body, 4021, callback,
     * "payment/v1.0/pmt/transit/cancelorder"). */
    private static void startCancelWorker() {
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                int waited = 0;
                while (commonRequesterRef == null && waited < 15000) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException ignored) {
                        cancelWorkerStarted = false;
                        return;
                    }
                    waited += 500;
                }
                if (commonRequesterRef == null) {
                    log("purge: no CommonRequester instance captured, cancel skipped");
                    cancelWorkerStarted = false;
                    return;
                }
                log("purge: cancel worker started, requester=" + commonRequesterRef.getClass().getName());
                final Object requester = commonRequesterRef;
                ClassLoader loader = requester.getClass().getClassLoader();
                Class<?> helperClass;
                Class<?> callbackClass;
                try {
                    helperClass = loader.loadClass(NETWORK_HELPER);
                    callbackClass = loader.loadClass(
                            "com.samsung.android.spay.vas.transportcard"
                                    + ".utils.network.ApiRequesterCallback");
                } catch (Throwable throwable) {
                    log("purge: dispatch classes not found: " + throwable);
                    cancelWorkerStarted = false;
                    return;
                }
                Object proxy = java.lang.reflect.Proxy.newProxyInstance(loader,
                        new Class<?>[]{callbackClass},
                        new java.lang.reflect.InvocationHandler() {
                            @Override
                            public Object invoke(Object proxy, java.lang.reflect.Method
                                    method, Object[] args) {
                                log("purge cancelorder callback " + method.getName()
                                        + " args=" + (args == null ? "null"
                                        : java.util.Arrays.toString(args)));
                                return null;
                            }
                        });
                java.lang.reflect.Method dispatch = null;
                for (java.lang.reflect.Method candidate : helperClass.getDeclaredMethods()) {
                    if ("x".equals(candidate.getName())
                            && candidate.getParameterTypes().length == 5) {
                        dispatch = candidate;
                        dispatch.setAccessible(true);
                        break;
                    }
                }
                if (dispatch == null) {
                    log("purge: wl1.x dispatch not found");
                    cancelWorkerStarted = false;
                    return;
                }
                log("purge: wl1.x dispatch found, sending cancelorder");
                try {
                    while (true) {
                        String[] order;
                        try {
                            order = PENDING_CANCEL_ORDERS.poll(
                                    5, java.util.concurrent.TimeUnit.SECONDS);
                        } catch (InterruptedException ignored) {
                            return;
                        }
                        if (order == null) {
                            if (PENDING_CANCEL_ORDERS.isEmpty()) {
                                log("purge: cancel queue drained");
                                return;
                            }
                            continue;
                        }
                        try {
                            // let any in-flight TSM session unwind before cancelling
                            Thread.sleep(3000);
                        } catch (InterruptedException ignored) {
                            return;
                        }
                        // Channel 1: PMT transit cancelorder (api 4021, snake_case body)
                        // This is the channel the Jinan/Qiancheng card uses, primary path.
                        try {
                            org.json.JSONObject body = new org.json.JSONObject();
                            body.put("instance_id", order[2]);
                            body.put("tsm_id", order[1]);
                            body.put("order_no", order[0]);
                            log("purge: PMT cancelorder api=4021 body=" + body);
                            dispatch.invoke(null, requester, body,
                                    Integer.valueOf(TRANSIT_CANCEL_ORDER_API_CODE),
                                    proxy, TRANSIT_CANCEL_ORDER_PATH);
                        } catch (Throwable throwable) {
                            Throwable cause = throwable.getCause() == null
                                    ? throwable : throwable.getCause();
                            log("purge: PMT cancelorder invoke failed: " + cause);
                        }
                        // Channel 2: NFCOS cancelorder (api 4503, camelCase body) - fallback
                        try {
                            org.json.JSONObject body = new org.json.JSONObject();
                            body.put("orderNo", order[0]);
                            body.put("tsmId", order[1]);
                            body.put("instanceId", order[2]);
                            log("purge: NFCOS cancelorder api=4503 body=" + body);
                            dispatch.invoke(null, requester, body,
                                    Integer.valueOf(4503), proxy,
                                    "shpmt/v1/nfcos/biz/cancelorder");
                        } catch (Throwable throwable) {
                            Throwable cause = throwable.getCause() == null
                                    ? throwable : throwable.getCause();
                            log("purge: NFCOS cancelorder invoke failed: " + cause);
                        }
                        // Channel 3: C2S order cancel (api 5017, camelCase body) - fallback
                        try {
                            org.json.JSONObject body = new org.json.JSONObject();
                            body.put("orderNo", order[0]);
                            body.put("tsmId", order[1]);
                            body.put("instanceId", order[2]);
                            log("purge: C2S cancelorder api=5017 body=" + body);
                            dispatch.invoke(null, requester, body,
                                    Integer.valueOf(5017), proxy,
                                    "transcardcmn/v1/c2s/order/cancel");
                        } catch (Throwable throwable) {
                            Throwable cause = throwable.getCause() == null
                                    ? throwable : throwable.getCause();
                            log("purge: C2S cancelorder invoke failed: " + cause);
                        }
                    }
                } finally {
                    // allow a future order to spawn a fresh worker
                    cancelWorkerStarted = false;
                    log("purge: cancel worker exiting, flag reset");
                }
            }
        }, "SpayRegionFix-cancelOrder");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * Runs the SDK's own delete path on a background thread after the failed attempt
     * has fully unwound, so it does not race the create/putKey script that is still
     * unwinding on the calling thread. The record layout of the captured arguments is
     * {mainInstanceId, subInstanceId, channelType, amsdType, featureSetType, uid}.
     */
    private static void scheduleDeleteAmsd(final Object manager, final Object[] captured) {
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Thread.sleep(DELETE_SSD_DELAY_MS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                    return;
                }
                try {
                    Method target = manager.getClass().getMethod(
                            "startScript",
                            String.class,
                            String.class,
                            String.class,
                            Integer.TYPE,
                            String.class,
                            Integer.TYPE,
                            String.class);
                    target.setAccessible(true);
                    Object result = target.invoke(
                            manager,
                            captured[0],
                            captured[1],
                            RTSM_STEP_DELETE_AMSD,
                            captured[2],
                            captured[3],
                            captured[4],
                            captured[5]);
                    log("deleteSSD " + RTSM_STEP_DELETE_AMSD + " -> " + describeResult(result));
                } catch (Throwable throwable) {
                    Throwable cause = throwable.getCause() == null ? throwable : throwable.getCause();
                    log("deleteSSD " + RTSM_STEP_DELETE_AMSD + " failed: " + cause);
                }
            }
        }, "SpayRegionFix-deleteSSD");
        worker.setDaemon(true);
        worker.start();
    }

    private static String describeResult(Object result) {
        if (result == null) {
            return "null";
        }
        try {
            Object code = XposedHelpers.callMethod(result, "getResultCode");
            Object message = XposedHelpers.callMethod(result, "getResultMessage");
            Object endFlag = XposedHelpers.callMethod(result, "isEndFlag");
            return "code=" + code + " endFlag=" + endFlag + " message=" + message;
        } catch (Throwable throwable) {
            return String.valueOf(result);
        }
    }

    /**
     * Probe only (never rewrites anything). The "transfer an existing card to this
     * phone" flow bypasses RTSM completely: it calls Wallet's own transit API and
     * then crashes with onFail:999 before any startScript. Dumping the request and
     * the parsed response is the only way to tell a server rejection from a local
     * parse failure.
     */
    private static void hookCommonRequester(Class<?> requesterClass) {
        if (!HOOKED_COMMON_REQUESTER_CLASSES.add(requesterClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : requesterClass.getDeclaredMethods()) {
                Class<?>[] parameterTypes = method.getParameterTypes();
                boolean shortForm = "a".equals(method.getName())
                        && parameterTypes.length == 3
                        && parameterTypes[0] == Integer.TYPE
                        && parameterTypes[2] == String.class;
                boolean longForm = "b".equals(method.getName())
                        && parameterTypes.length == 4
                        && parameterTypes[0] == Integer.TYPE
                        && parameterTypes[2] == String.class
                        && parameterTypes[3] == String.class;
                if (!shortForm && !longForm) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        instrumentCallback(param.args[1]);
                        int apiCode = ((Integer) param.args[0]).intValue();
                        if (!getSettings().probeHttp || apiCode < 4500 || apiCode > 4600
                                || requesterLogCount >= 40) {
                            return;
                        }
                        requesterLogCount++;
                        StringBuilder builder = new StringBuilder("transit req api=")
                                .append(param.args[0])
                                .append(" p2=").append(abbreviate(String.valueOf(param.args[2]), 400));
                        if (param.args.length > 3) {
                            builder.append(" p3=")
                                    .append(abbreviate(String.valueOf(param.args[3]), 900));
                        }
                        log(builder.toString());
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!param.hasThrowable() || !getSettings().probeHttp) {
                            return;
                        }
                        log("transit req threw api=" + param.args[0] + " -> "
                                + describeThrowable(param.getThrowable()));
                    }
                });
                installed++;
            }
            log("transit api probe installed (" + installed + " methods)");
        } catch (Throwable throwable) {
            HOOKED_COMMON_REQUESTER_CLASSES.remove(requesterClass);
            log("transit api probe failed: " + throwable);
        }
    }

    /**
     * The transit API answers through ApiRequesterCallback.onSuccess(int, ResultVO) /
     * onFail(int, int). The concrete callback class is anonymous, so it can only be
     * instrumented once an instance shows up.
     */
    private static void instrumentCallback(Object callback) {
        if (callback == null || !getSettings().probeHttp) {
            return;
        }
        Class<?> callbackClass = callback.getClass();
        if (!INSTRUMENTED_CALLBACK_CLASSES.add(callbackClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : callbackClass.getDeclaredMethods()) {
                Class<?>[] parameterTypes = method.getParameterTypes();
                if ("onFail".equals(method.getName()) && parameterTypes.length == 2) {
                    method.setAccessible(true);
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            StringBuilder builder = new StringBuilder("transit callback onFail ")
                                    .append(param.args[0]).append('/').append(param.args[1])
                                    .append(" from:");
                            int shown = 0;
                            for (StackTraceElement element : new Throwable().getStackTrace()) {
                                String className = element.getClassName();
                                if (!className.startsWith("com.samsung")
                                        || className.contains("SpayRegionFix")) {
                                    continue;
                                }
                                builder.append("\n    at ").append(element);
                                if (++shown >= 4) {
                                    break;
                                }
                            }
                            log(builder.toString());
                        }
                    });
                    installed++;
                } else if ("onSuccess".equals(method.getName())
                        && parameterTypes.length == 2
                        && parameterTypes[0] == Integer.TYPE) {
                    method.setAccessible(true);
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (((Integer) param.args[0]).intValue() < 4500) {
                                return;
                            }
                            log("transit callback onSuccess " + param.args[0]
                                    + " result=" + describeResultVo(param.args[1]));
                        }
                    });
                    installed++;
                }
            }
            if (installed > 0) {
                log("transit callback instrumented: " + callbackClass.getName());
            }
        } catch (Throwable throwable) {
            log("transit callback instrumentation failed: " + throwable);
        }
    }

    private static String describeResultVo(Object resultVo) {
        if (resultVo == null) {
            return "null";
        }
        StringBuilder builder = new StringBuilder();
        for (String fieldName : new String[]{"a", "b", "c"}) {
            try {
                Object value = XposedHelpers.getObjectField(resultVo, fieldName);
                builder.append(' ').append(fieldName).append('=').append(abbreviate(String.valueOf(value), 900));
            } catch (Throwable ignored) {
                // field name does not exist on this build
            }
        }
        if (builder.length() == 0) {
            builder.append(' ').append(abbreviate(resultVo.toString(), 900));
        }
        return builder.toString().trim();
    }

    /**
     * ApiRequesterSH is where the transit card order request is assembled. The
     * transfer flow dies with onFail(4501, 999) without ever reaching RTSM, so the
     * arguments of these entry points tell us whether the body was even buildable.
     */
    private static void hookApiRequesterSh(Class<?> requesterClass) {
        if (!HOOKED_API_REQUESTER_CLASSES.add(requesterClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : requesterClass.getDeclaredMethods()) {
                Class<?>[] parameterTypes = method.getParameterTypes();
                boolean transferCall = "v".equals(method.getName())
                        && parameterTypes.length == 7
                        && parameterTypes[2] == Integer.TYPE;
                boolean simpleCall = "g".equals(method.getName())
                        && parameterTypes.length == 4
                        && parameterTypes[0] == Integer.TYPE;
                if (!transferCall && !simpleCall) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        instrumentCallback(param.args[0]);
                        int apiCode = transferCall
                                ? ((Integer) param.args[2]).intValue()
                                : ((Integer) param.args[1]).intValue();
                        if (!getSettings().probeHttp || apiCode < 4500 || apiCode > 4600
                                || requesterLogCount >= 40) {
                            return;
                        }
                        requesterLogCount++;
                        StringBuilder builder = new StringBuilder("transit call ")
                                .append(method.getName()).append(" args=");
                        for (int i = 1; i < param.args.length; i++) {
                            builder.append('[').append(i).append(']')
                                    .append(abbreviate(String.valueOf(param.args[i]), 220))
                                    .append(' ');
                        }
                        log(builder.toString());
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!param.hasThrowable() || !getSettings().probeHttp) {
                            return;
                        }
                        log("transit call " + method.getName() + " threw -> "
                                + describeThrowable(param.getThrowable()));
                    }
                });
                installed++;
            }
            log("ApiRequesterSH probe installed (" + installed + " methods)");
        } catch (Throwable throwable) {
            HOOKED_API_REQUESTER_CLASSES.remove(requesterClass);
            log("ApiRequesterSH probe failed: " + throwable);
        }
    }

    private static void hookNetworkHelper(Class<?> helperClass) {
        if (!HOOKED_NETWORK_HELPER_CLASSES.add(helperClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : helperClass.getDeclaredMethods()) {
                if (!"x".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 5 || parameterTypes[2] != Integer.TYPE) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        instrumentCallback(param.args[3]);
                        if (param.args[0] != null) {
                            commonRequesterRef = param.args[0];
                        }
                        if (param.args.length > 4 && param.args[4] != null
                                && String.valueOf(param.args[4])
                                        .contains(TRANSIT_ORDER_URL_FRAGMENT)
                                && param.args[1] instanceof org.json.JSONObject) {
                            try {
                                lastUnfinishedQueryTsmId =
                                        ((org.json.JSONObject) param.args[1])
                                                .optString("tsm_id", "");
                            } catch (Throwable ignored) {
                            }
                        }
                        if (!getSettings().probeHttp) {
                            return;
                        }
                        int apiCode = ((Integer) param.args[2]).intValue();
                        log("transit send api=" + apiCode
                                + " path=" + param.args[4]
                                + " body=" + abbreviate(String.valueOf(param.args[1]), 700));
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!param.hasThrowable() || !getSettings().probeHttp) {
                            return;
                        }
                        log("transit send threw -> " + describeThrowable(param.getThrowable()));
                    }
                });
                installed++;
            }
            log("network helper probe installed (" + installed + " methods)");
        } catch (Throwable throwable) {
            HOOKED_NETWORK_HELPER_CLASSES.remove(helperClass);
            log("network helper probe failed: " + throwable);
        }
    }

    /**
     * CommonRequester$1.handleMessage maps the CIF result to the transit error code:
     * what==0 means success, what==200 passes through, everything else is an error,
     * and an empty detail string turns into ERROR_UNKNOWN (=999). Dumping the raw
     * Message is the only way to see what the server actually answered.
     */
    private static void hookRequesterHandler(Class<?> handlerClass) {
        if (!HOOKED_REQUESTER_HANDLER_CLASSES.add(handlerClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : handlerClass.getDeclaredMethods()) {
                if (!"handleMessage".equals(method.getName())
                        || method.getParameterTypes().length != 1
                        || !"android.os.Message".equals(method.getParameterTypes()[0].getName())) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().probeHttp) {
                            return;
                        }
                        Object message = param.args[0];
                        if (message == null) {
                            return;
                        }
                        try {
                            Object what = XposedHelpers.getObjectField(message, "what");
                            Object arg1 = XposedHelpers.getObjectField(message, "arg1");
                            Object obj = XposedHelpers.getObjectField(message, "obj");
                            StringBuilder builder = new StringBuilder("CIF msg what=")
                                    .append(what).append(" arg1=").append(arg1)
                                    .append(" obj=").append(abbreviate(String.valueOf(obj), 600));
                            Object data = XposedHelpers.callMethod(message, "getData");
                            if (data != null) {
                                Object keys = XposedHelpers.callMethod(data, "keySet");
                                if (keys instanceof java.util.Set) {
                                    for (Object key : (java.util.Set<?>) keys) {
                                        Object value = XposedHelpers.callMethod(
                                                data, "get", new Class<?>[]{String.class},
                                                String.valueOf(key));
                                        builder.append(" | ").append(key).append('=')
                                                .append(abbreviate(String.valueOf(value), 300));
                                    }
                                }
                            }
                            log(builder.toString());
                            if (getSettings().purgeFailedCards && obj != null) {
                                collectUnfinishedOrders(String.valueOf(obj));
                            }
                        } catch (Throwable throwable) {
                            log("CIF msg dump failed: " + throwable);
                        }
                    }
                });
                installed++;
            }
            log("requester handler probe installed (" + installed + " methods)");
        } catch (Throwable throwable) {
            HOOKED_REQUESTER_HANDLER_CLASSES.remove(handlerClass);
            log("requester handler probe failed: " + throwable);
        }
    }

    /**
     * Probe for the CIF request builder. setBody(...) receives four strings after the
     * body object; dumping them tells us whether the device model that the TSM
     * rejects ("Can't find useable device type with extral device model") is sent
     * from the client at all.
     */
    private static void hookCifRequest(Class<?> requestClass) {
        if (!HOOKED_CIF_REQUEST_CLASSES.add(requestClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : requestClass.getDeclaredMethods()) {
                if ("<init>".equals(method.getName())
                        && method.getParameterTypes().length == 4
                        && method.getParameterTypes()[0] == Integer.TYPE
                        && method.getParameterTypes()[1] == String.class) {
                    method.setAccessible(true);
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (!getSettings().probeHttp) {
                                return;
                            }
                            log("CIF url api=" + param.args[0] + " url="
                                    + abbreviate(String.valueOf(param.args[1]), 300));
                        }
                    });
                    installed++;
                    continue;
                }
                if (!"setBody".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 5) {
                    continue;
                }
                /*
                 * deliverResponse is inherited from the volley request hierarchy,
                 * so walk the superclasses to hook it - the parsed JSON of every
                 * CIF response passes through it here.
                 */
                Class<?> responseClass = requestClass;
                while (responseClass != null) {
                    boolean hooked = false;
                    for (Method candidate : responseClass.getDeclaredMethods()) {
                        if ("deliverResponse".equals(candidate.getName())
                                && candidate.getParameterTypes().length == 1) {
                            candidate.setAccessible(true);
                            XposedBridge.hookMethod(candidate, new XC_MethodHook() {
                                @Override
                                protected void beforeHookedMethod(MethodHookParam param) {
                                    if (!getSettings().purgeFailedCards
                                            || param.args[0] == null) {
                                        return;
                                    }
                                    collectUnfinishedOrders(
                                            String.valueOf(param.args[0]));
                                }
                            });
                            hooked = true;
                            log("CIF deliverResponse hook installed on "
                                    + responseClass.getName());
                            break;
                        }
                    }
                    if (hooked) {
                        break;
                    }
                    responseClass = responseClass.getSuperclass();
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().probeHttp) {
                            return;
                        }
                        StringBuilder builder = new StringBuilder("CIF setBody:");
                        for (int i = 1; i < param.args.length; i++) {
                            Object value = param.args[i];
                            if (!(value instanceof String)) {
                                continue;
                            }
                            builder.append(" [").append(i).append("]=")
                                    .append(abbreviate((String) value, 300));
                        }
                        log(builder.toString());
                    }
                });
                installed++;
            }
            log("CIF request probe installed (" + installed + " methods)");
        } catch (Throwable throwable) {
            HOOKED_CIF_REQUEST_CLASSES.remove(requestClass);
            log("CIF request probe failed: " + throwable);
        }
    }

    private static boolean isCifBodyClass(String name) {
        for (String candidate : CIF_BODY_CLASSES) {
            if (candidate.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Dumps the key/value pairs the CIF body builders append, filtered to the ones
     * that can carry a device model, so we can see exactly which field the TSM reads
     * when it answers "Can't find useable device type with extral device model".
     */
    private static void hookCifBodyClass(Class<?> bodyClass) {
        if (!HOOKED_CIF_BODY_CLASSES.add(bodyClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : bodyClass.getDeclaredMethods()) {
                if (!"a".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 2
                        || parameterTypes[0] != String.class
                        || parameterTypes[1] != String.class) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().probeHttp) {
                            return;
                        }
                        String key = String.valueOf(param.args[0]);
                        String value = String.valueOf(param.args[1]);
                        String lowerKey = key.toLowerCase();
                        if (lowerKey.contains("model") && value.startsWith("SM-")
                                && getSettings().fakeRtsmModel) {
                            String model = effectiveModel(getSettings());
                            if (!model.equals(value)) {
                                param.args[1] = model;
                                if (cifModelLogCount < 20) {
                                    cifModelLogCount++;
                                    log("CIF model(" + bodyClass.getSimpleName() + ") "
                                            + key + ": " + value + " -> " + model);
                                }
                            }
                            return;
                        }

                        if (cifParamLogCount >= 80) {
                            return;
                        }
                        cifParamLogCount++;
                        log("CIF param " + bodyClass.getSimpleName() + ": "
                                + key + "=" + abbreviate(value, 160));
                    }
                });
                installed++;
            }
            log("CIF body probe on " + bodyClass.getSimpleName()
                    + ": " + installed + " methods, fields=" 
                    + bodyClass.getDeclaredFields().length);
        } catch (Throwable throwable) {
            HOOKED_CIF_BODY_CLASSES.remove(bodyClass);
            log("CIF body probe failed: " + throwable);
        }
    }

    /**
     * Last visible layer before TLS: dumps the final URL and the header map of every
     * nfcos request, which is where a device model could still be smuggled in.
     */
    private static void hookVolleyNetwork(Class<?> networkClass) {
        if (!HOOKED_VOLLEY_CLASSES.add(networkClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : networkClass.getDeclaredMethods()) {
                if (!"performRequest".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 1
                        || !"com.android.volley.Request".equals(parameterTypes[0].getName())) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().probeHttp || volleyLogCount >= 12) {
                            return;
                        }
                        try {
                            Object request = param.args[0];
                            Object url = XposedHelpers.callMethod(request, "getUrl");
                            String urlText = String.valueOf(url);
                            if (urlText == null || !urlText.contains("nfcos")) {
                                return;
                            }
                            volleyLogCount++;
                            Object headers = XposedHelpers.callMethod(request, "getHeaders");
                            log("volley url=" + abbreviate(urlText, 260)
                                    + " headers=" + abbreviate(String.valueOf(headers), 900));
                        } catch (Throwable throwable) {
                            log("volley probe failed: " + throwable);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (!getSettings().purgeFailedCards) {
                                return;
                            }
                            Object request = param.args[0];
                            Object url = XposedHelpers.callMethod(request, "getUrl");
                            if (url == null
                                    || !String.valueOf(url)
                                            .contains(TRANSIT_ORDER_URL_FRAGMENT)) {
                                return;
                            }
                            Object response = param.getResult();
                            if (response == null) {
                                return;
                            }
                            Object entity = XposedHelpers.callMethod(response, "getEntity");
                            Object content = XposedHelpers.callMethod(entity, "getContent");
                            java.io.ByteArrayOutputStream buffer =
                                    new java.io.ByteArrayOutputStream();
                            byte[] chunk = new byte[4096];
                            int read;
                            java.io.InputStream stream = (java.io.InputStream) content;
                            while ((read = stream.read(chunk)) > 0) {
                                buffer.write(chunk, 0, read);
                            }
                            stream.close();
                            String body = buffer.toString("UTF-8");
                            log("unfinished-order body " + abbreviate(body, 600));
                            collectUnfinishedOrders(body);
                        } catch (Throwable throwable) {
                            log("unfinished-order capture failed: " + throwable);
                        }
                    }
                });
                installed++;
            }
            log("volley network probe installed (" + installed + " methods)");
        } catch (Throwable throwable) {
            HOOKED_VOLLEY_CLASSES.remove(networkClass);
            log("volley network probe failed: " + throwable);
        }
    }

    /**
     * OkHttp is the engine under the CIF client, so its interceptor chain is the last
     * place where a device model header would still be visible.
     */
    private static void hookOkHttpChain(Class<?> chainClass) {
        if (!HOOKED_OKHTTP_CLASSES.add(chainClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : chainClass.getDeclaredMethods()) {
                if (!"proceed".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 1) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().probeHttp || okhttpLogCount >= 10) {
                            return;
                        }
                        try {
                            Object request = param.args[0];
                            Object url = XposedHelpers.callMethod(request, "url");
                            String urlText = String.valueOf(url);
                            if (!urlText.contains("nfcos")) {
                                return;
                            }
                            okhttpLogCount++;
                            Object headers = XposedHelpers.callMethod(request, "headers");
                            log("okhttp url=" + abbreviate(urlText, 220)
                                    + " headers=" + abbreviate(String.valueOf(headers), 700));
                        } catch (Throwable ignored) {
                            // keep silent, this is a best-effort probe
                        }
                    }
                });
                installed++;
            }
            log("okhttp chain probe on " + chainClass.getSimpleName()
                    + ": " + installed + " methods");
        } catch (Throwable throwable) {
            HOOKED_OKHTTP_CLASSES.remove(chainClass);
            log("okhttp chain probe failed: " + throwable);
        }
    }

    /**
     * RequestQueue.add() sees every Volley request through virtual dispatch, so the
     * URL and headers here are what actually goes on the wire (the earlier
     * BasicNetwork hook never fired, meaning the queue uses its own network impl).
     */
    private static void hookVolleyQueue(Class<?> queueClass) {
        if (!HOOKED_VOLLEY_QUEUE_CLASSES.add(queueClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : queueClass.getDeclaredMethods()) {
                if (!"add".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length < 1
                        || !"com.android.volley.Request".equals(parameterTypes[0].getName())) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().probeHttp || volleyLogCount >= 40) {
                            return;
                        }
                        try {
                            Object request = param.args[0];
                            Object url = XposedHelpers.callMethod(request, "getUrl");
                            String urlText = String.valueOf(url);
                            volleyLogCount++;
                            Object headers = XposedHelpers.callMethod(request, "getHeaders");
                            log("queue url=" + abbreviate(urlText, 320)
                                    + " headers=" + abbreviate(String.valueOf(headers), 600));
                        } catch (Throwable throwable) {
                            log("queue probe failed: " + throwable);
                        }
                    }
                });
                installed++;
            }
            log("volley queue probe on " + queueClass.getSimpleName()
                    + ": " + installed + " methods");
        } catch (Throwable throwable) {
            HOOKED_VOLLEY_QUEUE_CLASSES.remove(queueClass);
            log("volley queue probe failed: " + throwable);
        }
    }

    private static String describeThrowable(Throwable throwable) {
        if (throwable == null) {
            return "null";
        }
        StringBuilder builder = new StringBuilder(throwable.toString());
        StackTraceElement[] stack = throwable.getStackTrace();
        int appended = 0;
        for (StackTraceElement element : stack) {
            if (!element.getClassName().startsWith("com.samsung")
                    && !element.getClassName().startsWith("org.json")) {
                continue;
            }
            builder.append("\n    at ").append(element);
            if (++appended >= 6) {
                break;
            }
        }
        return builder.toString();
    }

    private static String abbreviate(String text, int limit) {
        if (text == null) {
            return "null";
        }
        return text.length() > limit ? text.substring(0, limit) + "..." : text;
    }

    private static void hookRtsmHttpUtil(Class<?> httpUtilClass) {        if (!HOOKED_RTSM_HTTP_CLASSES.add(httpUtilClass)) {
            return;
        }

        try {
            Method target = null;
            for (Method method : httpUtilClass.getDeclaredMethods()) {
                if (!"a".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 4 || parameterTypes[0] != String.class) {
                    continue;
                }
                if (!Map.class.isAssignableFrom(method.getReturnType())) {
                    continue;
                }
                target = method;
                break;
            }
            if (target == null) {
                log("RTSM header hook NOT installed: HttpUtil.a(String,String,String,String)"
                        + " returning Map not found");
                return;
            }

            target.setAccessible(true);
            XposedBridge.hookMethod(target, new XC_MethodHook() {
                @Override
                @SuppressWarnings("unchecked")
                protected void beforeHookedMethod(MethodHookParam param) {
                    Settings settings = getSettings();
                    if (!settings.verboseRtsm) {
                        return;
                    }
                    StringBuilder builder = new StringBuilder("RTSM HttpUtil.a args:");
                    for (int i = 0; i < param.args.length; i++) {
                        builder.append(" [").append(i).append("]=");
                        Object value = param.args[i];
                        if (value instanceof String) {
                            String text = (String) value;
                            builder.append(text.length() > 24
                                    ? text.substring(0, 24) + "..." : text);
                        } else {
                            builder.append(value);
                        }
                    }
                    log(builder.toString());
                }

                @Override
                @SuppressWarnings("unchecked")
                protected void afterHookedMethod(MethodHookParam param) {
                    Object result = param.getResult();
                    if (!(result instanceof Map)) {
                        return;
                    }

                    Settings settings = getSettings();
                    Map<Object, Object> headers = (Map<Object, Object>) result;
                    if (settings.verboseRtsm) {
                        log("RTSM headers: " + describeHeaders(headers));
                    }
                    if (!settings.fakeRtsmModel) {
                        return;
                    }

                    try {
                        String model = effectiveModel(getSettings());
                        if (!model.equals(headers.get(HEADER_MODEL))) {
                            headers.put(HEADER_MODEL, model);
                            if (!rtsmHeaderOverrideAnnounced) {
                                rtsmHeaderOverrideAnnounced = true;
                                log("RTSM header " + HEADER_MODEL + " -> " + model);
                            }
                        }
                        applyHeaderOverride(headers, HEADER_CPLC, settings.rtsmCplc);
                        applyHeaderOverride(headers, HEADER_INSTANCE_ID, settings.rtsmInstanceId);
                        applyHeaderOverride(headers, HEADER_IMEI, settings.rtsmImei);
                    } catch (Throwable throwable) {
                        log("RTSM header override failed: " + throwable);
                    }
                }
            });
            log("RTSM header hook installed (disabled by default)");
        } catch (Throwable throwable) {
            HOOKED_RTSM_HTTP_CLASSES.remove(httpUtilClass);
            log("RTSM header hook failed: " + throwable);
        }

        hookHttpBodyProbe(httpUtilClass);
    }

    /**
     * Probes HttpUtil.a(Context, String, Map) to reveal whether the String is the
     * request URL or the JSON body, and dumps the long string in full so we can see
     * which endpoint the RTSM SDK actually calls.
     */
    private static void hookHttpBodyProbe(Class<?> httpUtilClass) {
        try {
            int installed = 0;
            for (Method method : httpUtilClass.getDeclaredMethods()) {
                if (!"a".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 3
                        || !Context.class.isAssignableFrom(parameterTypes[0])
                        || parameterTypes[1] != String.class
                        || !Map.class.isAssignableFrom(parameterTypes[2])) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().probeHttp) {
                            return;
                        }
                        Object payload = param.args[1];
                        if (!(payload instanceof String)) {
                            return;
                        }
                        String text = (String) payload;
                        if (!httpProbeAnnounced) {
                            httpProbeAnnounced = true;
                            log("HTTP probe: arg[1] length=" + text.length()
                                    + " head=" + (text.length() > 200
                                            ? text.substring(0, 200) : text));
                        }
                        log("HTTP probe body: " + text);
                    }
                });
                installed++;
            }
            if (installed == 0) {
                log("HTTP probe NOT installed: a(Context,String,Map) not found");
            } else {
                log("HTTP probe installed (" + installed + " methods)");
            }
        } catch (Throwable throwable) {
            log("HTTP probe failed: " + throwable);
        }
    }

    /**
     * The RTSM HTTP client posts the JSON body as
     *   b(String url, Map header, String body)
     * This is the only place where the CPLC (= JSON field "seId") leaves the
     * process. Hooking it lets us rewrite seId / instanceId inside the body,
     * which the header-only hook could never reach.
     */
    private static void hookHttpClient(Class<?> clientClass) {
        if (!HOOKED_HTTP_CLIENT_CLASSES.add(clientClass)) {
            return;
        }
        try {
            int installed = 0;
            for (Method method : clientClass.getDeclaredMethods()) {
                if (!"b".equals(method.getName())) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 3
                        || parameterTypes[0] != String.class
                        || !Map.class.isAssignableFrom(parameterTypes[1])
                        || parameterTypes[2] != String.class) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        Settings settings = getSettings();
                        Object bodyArg = param.args[2];
                        if (!(bodyArg instanceof String)) {
                            return;
                        }
                        String body = (String) bodyArg;

                        if (settings.probeHttp) {
                            log("POST url=" + param.args[0]);
                            log("POST body in=" + body);
                        }

                        String rewritten = body;
                        if (settings.rtsmCplc.length() > 0) {
                            rewritten = replaceJsonField(rewritten, "seId", settings.rtsmCplc);
                        }
                        if (settings.rtsmInstanceId.length() > 0) {
                            rewritten = replaceJsonField(
                                    rewritten, "instanceId", settings.rtsmInstanceId);
                        }
                        if (!rewritten.equals(body)) {
                            param.args[2] = rewritten;
                            log("POST body out=" + rewritten);
                        }
                    }
                });
                installed++;
            }
            if (installed == 0) {
                log("HTTP client hook NOT installed: b(String,Map,String) not found");
            } else {
                log("HTTP client hook installed (" + installed + " methods)");
            }
        } catch (Throwable throwable) {
            HOOKED_HTTP_CLIENT_CLASSES.remove(clientClass);
            log("HTTP client hook failed: " + throwable);
        }
    }

    private static String replaceJsonField(String json, String key, String value) {
        String needle = "\"" + key + "\":\"";
        int start = json.indexOf(needle);
        if (start < 0) {
            return json;
        }
        int valueStart = start + needle.length();
        int end = json.indexOf('"', valueStart);
        if (end < 0) {
            return json;
        }
        return json.substring(0, valueStart) + value + json.substring(end);
    }

    private static void applyHeaderOverride(Map<Object, Object> headers,
            String header, String value) {
        if (value == null || value.length() == 0) {
            return;
        }
        Object current = headers.get(header);
        if (value.equals(current)) {
            return;
        }
        headers.put(header, value);
        log("RTSM header " + header + " -> " + value);
    }

    private static String describeHeaders(Map<Object, Object> headers) {
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<Object, Object> entry : headers.entrySet()) {
            Object key = entry.getKey();
            if (!(key instanceof String) || !((String) key).startsWith("x-sptsm")) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(key).append("=").append(entry.getValue());
        }
        return builder.length() == 0 ? "(no x-sptsm-* header)" : builder.toString();
    }

    private static void tryHookCountrySelector(ClassLoader classLoader) {
        try {
            Class<?> selector = XposedHelpers.findClassIfExists(COUNTRY_SELECTOR, classLoader);
            if (selector != null) {
                hookCountrySelector(selector);
            }
        } catch (Throwable throwable) {
            log("initial CountryISOSelector lookup skipped: " + throwable);
        }
    }

    private static void hookCountrySelector(Class<?> selectorClass) {
        if (!HOOKED_SELECTOR_CLASSES.add(selectorClass)) {
            return;
        }

        try {
            int installed = 0;
            for (Method method : selectorClass.getDeclaredMethods()) {
                if (!"d".equals(method.getName()) || method.getReturnType() != String.class) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        param.setResult("CN");
                    }
                });
                installed++;
            }
            if (installed == 0) {
                log("CountryISOSelector.d hook NOT installed: no String d() found");
            } else {
                log("CountryISOSelector.d -> CN hook installed (" + installed + " methods)");
            }
        } catch (Throwable throwable) {
            log("CountryISOSelector.d hook failed: " + throwable);
        }

        try {
            Class<?> countryClass = XposedHelpers.findClassIfExists(
                    COUNTRY_CLASS, selectorClass.getClassLoader());
            if (countryClass == null) {
                log("CountryISOSelector.b hook NOT installed: Country class not found");
                return;
            }
            final Object china = XposedHelpers.getStaticObjectField(countryClass, "CN");

            int installed = 0;
            for (Method method : selectorClass.getDeclaredMethods()) {
                if (!"b".equals(method.getName())
                        || method.getReturnType() != countryClass) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        param.setResult(china);
                    }
                });
                installed++;
            }
            if (installed == 0) {
                log("CountryISOSelector.b hook NOT installed: no Country b() found");
            } else {
                log("CountryISOSelector.b -> Country.CN hook installed ("
                        + installed + " methods)");
            }
        } catch (Throwable throwable) {
            log("CountryISOSelector.b hook failed: " + throwable);
        }
    }

    private static void hookServiceTypeTable(ClassLoader classLoader) {
        try {
            Class<?> tableClass = XposedHelpers.findClass(SERVICE_TYPE_TABLE, classLoader);
            XposedHelpers.findAndHookMethod(tableClass, "b", String.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Object input = param.args[0];
                    if (input instanceof String) {
                        String countryIso = ((String) input).toUpperCase();
                        if ("EG".equals(countryIso) || "EGY".equals(countryIso)) {
                            param.setResult("CN");
                        }
                    }
                }
            });
            log("ServiceTypeTable.b EG/EGY -> CN fallback installed");
        } catch (Throwable throwable) {
            log("ServiceTypeTable fallback failed: " + throwable);
        }
    }

    private static void tryHookTransitUtils(ClassLoader classLoader) {
        try {
            Class<?> transitUtils = XposedHelpers.findClassIfExists(TRANSIT_UTILS, classLoader);
            if (transitUtils != null) {
                hookTransitUtils(transitUtils);
            }
        } catch (Throwable throwable) {
            log("initial TransitUtils lookup skipped: " + throwable);
        }
    }

    private static void hookTransitUtils(Class<?> transitUtilsClass) {
        if (!HOOKED_TRANSIT_CLASSES.add(transitUtilsClass)) {
            return;
        }

        try {
            Method method = transitUtilsClass.getDeclaredMethod("L");
            if (method.getReturnType() != Boolean.TYPE) {
                throw new IllegalArgumentException("TransitUtils.L has unexpected return type: "
                        + method.getReturnType());
            }
            method.setAccessible(true);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!getSettings().fakeTransitSupported) {
                        return;
                    }

                    param.setResult(true);
                    if (!transitOverrideAnnounced) {
                        transitOverrideAnnounced = true;
                        log("TransitUtils.L -> true (experimental setting)");
                    }
                }
            });
            log("TransitUtils.L hook installed (disabled by default)");
        } catch (Throwable throwable) {
            log("TransitUtils.L hook failed: " + throwable);
        }

        try {
            Method transferMethod = transitUtilsClass.getDeclaredMethod(
                    "K", Integer.TYPE, String.class);
            if (transferMethod.getReturnType() != Boolean.TYPE) {
                log("TransitUtils.K has unexpected return type: "
                        + transferMethod.getReturnType());
                return;
            }
            transferMethod.setAccessible(true);
            XposedBridge.hookMethod(transferMethod, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Object maskArg = param.args.length > 0 ? param.args[0] : null;
                    if (!(maskArg instanceof Integer)) {
                        return;
                    }

                    int mask = (Integer) maskArg;
                    if (mask != TRANSFER_MASK_4 && mask != TRANSFER_MASK_40) {
                        return;
                    }
                    if (!getSettings().fakeTransferEligibility) {
                        return;
                    }

                    param.setResult(true);
                    if (!transferOverrideAnnounced) {
                        transferOverrideAnnounced = true;
                        log("TransitUtils.K mask=0x" + Integer.toHexString(mask)
                                + " -> true (experimental setting)");
                    }
                }
            });
            log("TransitUtils.K(int, String) hook installed (disabled by default)");
        } catch (Throwable throwable) {
            log("TransitUtils.K hook failed: " + throwable);
        }
    }

    private static void tryHookDummyKey(ClassLoader classLoader) {
        hookNfcController(classLoader);

        try {
            Class<?> implementation = XposedHelpers.findClassIfExists(
                    DUMMY_KEY_INTERFACE_IMPL, classLoader);
            if (implementation != null) {
                hookDummyKeySupport(implementation);
            } else {
                log("DummyKeyInterfaceImpl not found, door key gate not hooked");
            }
        } catch (Throwable throwable) {
            log("door key interface hook failed: " + throwable);
        }

        try {
            Class<?> prefClass = XposedHelpers.findClassIfExists(
                    CN_COMMON_PREF, classLoader);
            if (prefClass != null) {
                hookDoorkeyPrefFlag(prefClass);
            } else {
                log("CNCommonPref not found, door key flag not hooked");
            }
        } catch (Throwable throwable) {
            log("door key flag hook failed: " + throwable);
        }

        installDoorkeyProbe(classLoader);
    }

    /**
     * Skips the "enable NFC read/write mode" prompt that blocks the door card reader.
     * The check ends up as NfcController.i(): NFC enabled and the reported NFC mode
     * equal to 3. On this build the media side of that probe never reports 3, so the
     * wizard stops on the dialog before it ever starts polling for the card.
     */
    private static void hookNfcController(ClassLoader classLoader) {
        try {
            Class<?> controller = XposedHelpers.findClassIfExists(
                    NFC_CONTROLLER, classLoader);
            if (controller == null) {
                log("NfcController not found, NFC mode gate not hooked");
                return;
            }
            if (!HOOKED_NFC_CLASSES.add(controller)) {
                return;
            }

            for (Method method : controller.getDeclaredMethods()) {
                if (!NFC_READY_METHOD.equals(method.getName())
                        || method.getReturnType() != Boolean.TYPE
                        || method.getParameterTypes().length != 0) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!getSettings().fakeDoorkey) {
                            return;
                        }
                        param.setResult(true);
                        if (!nfcModeOverrideAnnounced) {
                            nfcModeOverrideAnnounced = true;
                            log(NFC_READY_METHOD + "() -> true (NFC read/write mode gate)");
                        }
                    }
                });
                log("NFC mode gate hook installed");
            }

            for (Method method : controller.getDeclaredMethods()) {
                String name = method.getName();
                boolean modeMethod = NFC_MODE_METHOD.equals(name)
                        && method.getReturnType() == Integer.TYPE;
                boolean enabledMethod = NFC_ENABLED_METHOD.equals(name)
                        && method.getReturnType() == Boolean.TYPE;
                if (!modeMethod && !enabledMethod) {
                    continue;
                }
                if (method.getParameterTypes().length != 0) {
                    continue;
                }
                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (nfcModeLogCount >= 4 || !getSettings().probeDoorkey) {
                            return;
                        }
                        nfcModeLogCount++;
                        log("NFC state: " + param.method.getName() + "() = "
                                + param.getResult());
                    }
                });
            }
            log("NFC state probe installed");
        } catch (Throwable throwable) {
            log("NFC mode hook failed: " + throwable);
        }
    }

    /**
     * Top level gate. Returning true here is enough for Wallet to treat the device as
     * door-key capable: it revives the dashboard menu item, the quick access card, the
     * add suggestion and the registration activity.
     */
    private static void hookDummyKeySupport(Class<?> implementationClass) {        if (!HOOKED_DOORKEY_CLASSES.add(implementationClass)) {
            return;
        }

        int installed = 0;
        for (Method method : implementationClass.getDeclaredMethods()) {
            if (!DUMMY_KEY_SUPPORT_METHOD.equals(method.getName())) {
                continue;
            }
            if (method.getReturnType() != Boolean.TYPE) {
                continue;
            }
            if (method.getParameterTypes().length != 0) {
                continue;
            }

            method.setAccessible(true);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!getSettings().fakeDoorkey) {
                        return;
                    }

                    param.setResult(true);
                    if (!doorkeyOverrideAnnounced) {
                        doorkeyOverrideAnnounced = true;
                        log(DUMMY_KEY_SUPPORT_METHOD + "() -> true (door key support gate)");
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!getSettings().probeDoorkey || doorkeyDecisionLogged) {
                        return;
                    }
                    doorkeyDecisionLogged = true;
                    log(DUMMY_KEY_SUPPORT_METHOD + "() = " + param.getResult()
                            + " (isSupportDummyKey)");
                }
            });
            installed++;
        }

        if (installed == 0) {
            log("door key support method not found in " + implementationClass.getName());
        } else {
            log("door key support hook installed (" + installed + " methods)");
        }
    }

    /**
     * CNCommonPref.F() is the boolean the gate reads. Other call sites consult it
     * directly, so it is overridden as well instead of relying on the higher level
     * check only.
     */
    private static void hookDoorkeyPrefFlag(Class<?> prefClass) {
        if (!HOOKED_DOORKEY_PREF_CLASSES.add(prefClass)) {
            return;
        }

        int installed = 0;
        for (Method method : prefClass.getDeclaredMethods()) {
            if (!CN_DOORKEY_FLAG_METHOD.equals(method.getName())) {
                continue;
            }
            if (method.getReturnType() != Boolean.TYPE
                    || method.getParameterTypes().length != 0) {
                continue;
            }

            method.setAccessible(true);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (getSettings().fakeDoorkey) {
                        param.setResult(true);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!getSettings().probeDoorkey || doorkeyFlagLogged) {
                        return;
                    }
                    doorkeyFlagLogged = true;
                    log("CNCommonPref." + CN_DOORKEY_FLAG_METHOD + "() = "
                            + param.getResult() + " (door key feature flag)");
                }
            });
            installed++;
        }

        log("door key pref flag hook installed (" + installed + " methods)");
    }

    /**
     * Debug probe. Two things are worth printing when the door key entry does not
     * show up:
     *
     * 1. the plaintext of the encrypted preference name behind CNCommonPref.F(), which
     *    com.xshield.dc decrypts lazily, so the value can be recovered by hooking the
     *    decryptor and filtering on the id already known from the bytecode;
     * 2. the caller stack of every "isSupportDummyKey" style log line, which shows
     *    which class actually decides.
     *
     * Both only describe what happened, they never change behaviour.
     */
    private static void installDoorkeyProbe(ClassLoader classLoader) {
        try {
            Class<?> decryptClass = XposedHelpers.findClassIfExists(
                    XSHIELD_DECRYPT, classLoader);
            if (decryptClass == null) {
                return;
            }

            int hooked = 0;
            for (Method method : decryptClass.getDeclaredMethods()) {
                if (!java.lang.reflect.Modifier.isStatic(method.getModifiers())) {
                    continue;
                }
                if (method.getReturnType() != String.class) {
                    continue;
                }
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length != 1 || parameterTypes[0] != Integer.TYPE) {
                    continue;
                }

                method.setAccessible(true);
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (dcLogCount >= 16 || !getSettings().probeDoorkey) {
                            return;
                        }
                        Object argument = param.args.length > 0 ? param.args[0] : null;
                        if (!(argument instanceof Integer)) {
                            return;
                        }
                        int id = (Integer) argument;
                        String label = doorkeyProbeLabel(id);
                        if (label == null) {
                            return;
                        }
                        dcLogCount++;
                        log("door key string " + label + " = \"" + param.getResult() + "\"");
                    }
                });
                hooked++;
            }
            log("xshield decrypt probe installed (" + hooked + " methods)");
        } catch (Throwable throwable) {
            log("xshield probe failed: " + throwable);
        }

        installDoorKeyCallerProbe(classLoader);
    }

    private static void installDoorKeyCallerProbe(ClassLoader classLoader) {
        try {
            /*
             * Resolve the exact overload instead of walking getDeclaredMethods():
             * the helper class references cn.com.fmsh.util.log.FMLog, which is not
             * always loadable, and enumerating every signature triggers a
             * NoClassDefFoundError before the hook is installed.
             */
            Method method = XposedHelpers.findMethodExact(
                    DEBUG_LOG_HELPER,
                    classLoader,
                    DEBUG_LOG_METHOD,
                    String.class,
                    String.class,
                    Boolean.TYPE);

            method.setAccessible(true);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (callerLogCount >= 6 || !getSettings().probeDoorkey) {
                        return;
                    }
                    Object messageArg = param.args[1];
                    if (!(messageArg instanceof String)) {
                        return;
                    }
                    String message = (String) messageArg;
                    String lower = message.toLowerCase();
                    if (!lower.contains("dummy") && !lower.contains("door")) {
                        return;
                    }

                    callerLogCount++;
                    StringBuilder builder = new StringBuilder();
                    builder.append("door key log: [").append(param.args[0]).append("] ")
                            .append(message);
                    StackTraceElement[] stack = new Throwable().getStackTrace();
                    int appended = 0;
                    for (StackTraceElement element : stack) {
                        String className = element.getClassName();
                        if (!className.startsWith("com.samsung")
                                && !className.startsWith("com.skms")) {
                            continue;
                        }
                        builder.append("\n    at ").append(element);
                        if (++appended >= 5) {
                            break;
                        }
                    }
                    log(builder.toString());
                }
            });
            log("door key caller probe installed");
        } catch (Throwable throwable) {
            log("door key caller probe failed: " + throwable);
        }
    }

    private static String doorkeyProbeLabel(int id) {
        switch (id) {
            case DC_ID_DOORKEY_PREF:
                return "prefName";
            case DC_ID_LOG_TAG:
                return "logTag";
            default:
                return null;
        }
    }

    /**
     * The only software point where eSE traffic is visible in clear text.
     *
     * SKMS wraps its APDUs in SCP03 itself, then hands the finished byte[] to
     * SemServiceManager.send(), which crosses a binder into the Samsung SemService
     * daemon and from there to the NFC controller and the chip. open() is a session
     * level permission check on that daemon, and it is what returns the code Wallet
     * surfaces as 90202009.
     *
     * This hook therefore does two separate things: it observes the real APDU
     * exchange, and it can pretend the session check passed. Pretending is safe to
     * try precisely because every later step is still performed by the chip for real,
     * so the outcome stays honest.
     */
    private static void hookSemService(ClassLoader classLoader) {
        try {
            Class<?> manager = XposedHelpers.findClassIfExists(
                    SEM_SERVICE_MANAGER, classLoader);
            if (manager == null) {
                manager = XposedHelpers.findClassIfExists(SEM_SERVICE_MANAGER, null);
            }
            if (manager == null) {
                log("SemServiceManager not found, eSE channel not instrumented");
                return;
            }
            if (!HOOKED_SEM_SERVICE_CLASSES.add(manager)) {
                return;
            }

            for (Method method : manager.getDeclaredMethods()) {
                String name = method.getName();
                Class<?>[] parameterTypes = method.getParameterTypes();

                if ("open".equals(name)
                        && method.getReturnType() == Integer.TYPE
                        && parameterTypes.length == 0) {
                    method.setAccessible(true);
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            /*
                             * Retry point: if the early spoof was skipped because
                             * settings were not reachable at process start, every
                             * real SE operation gets one more chance to apply it.
                             */
                            spoofBuildModel("skms");
                            if (!getSettings().fakeEseOpen) {
                                return;
                            }
                            param.setResult(0);
                            if (!eseOpenAnnounced) {
                                eseOpenAnnounced = true;
                                log("SemService open() -> 0 (forced, experimental)");
                            }
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            log("SemService open() = " + param.getResult());
                        }
                    });
                    log("SemService open() hook installed");
                    continue;
                }

                if ("send".equals(name)
                        && method.getReturnType() == byte[].class
                        && parameterTypes.length == 1
                        && parameterTypes[0] == byte[].class) {
                    method.setAccessible(true);
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (!getSettings().probeEse || eseApduCount >= 40) {
                                return;
                            }
                            eseApduCount++;
                            log("ESE TX " + toHex(param.args[0]));
                            log("ESE RX " + toHex(param.getResult()));
                        }
                    });
                    log("SemService send() hook installed");
                    continue;
                }

                if ("getAtr".equals(name) && method.getReturnType() == Integer.TYPE) {
                    method.setAccessible(true);
                    XposedBridge.hookMethod(method, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            log("SemService getAtr() = " + param.getResult());
                        }
                    });
                }
            }

            log("eSE channel instrumented on " + manager.getName());
        } catch (Throwable throwable) {
            log("SemService hook failed: " + throwable);
        }
    }

    private static String toHex(Object value) {
        if (value == null) {
            return "null";
        }
        if (!(value instanceof byte[])) {
            return String.valueOf(value);
        }
        byte[] data = (byte[]) value;
        if (data.length == 0) {
            return "(empty)";
        }
        StringBuilder builder = new StringBuilder(data.length * 2);
        for (byte item : data) {
            builder.append(String.format("%02X", item));
        }
        return builder.toString();
    }

    private static Settings getSettings() {
        long now = System.currentTimeMillis();
        Settings snapshot = cachedSettings;
        if (snapshot != null && now - cachedSettingsTimestamp < SETTINGS_CACHE_TTL_MS) {
            return snapshot;
        }
        Settings loaded = loadSettings();
        if (loaded == null) {
            return new Settings();
        }
        cachedSettings = loaded;
        cachedSettingsTimestamp = now;
        return loaded;
    }

    private static Settings loadSettings() {
        try {
            Context context = AndroidAppHelper.currentApplication();
            if (context == null) {
                context = fallbackContext;
            }
            if (context == null) {
                logSettingsFailure("application context is not ready");
                return null;
            }

            Bundle result = context.getContentResolver().call(
                    ModuleSettings.CONTENT_URI,
                    ModuleSettings.METHOD_GET_SETTINGS,
                    null,
                    null);
            if (result == null) {
                logSettingsFailure("provider returned null");
                return null;
            }
            Bundle values = result.getBundle(ModuleSettings.RESULT_SETTINGS);
            if (values == null) {
                values = result;
            }
            return Settings.fromBundle(values);
        } catch (Throwable throwable) {
            logSettingsFailure(String.valueOf(throwable));
            return null;
        }
    }

    private static void logSettingsFailure(String detail) {
        if (!settingsFailureLogged) {
            settingsFailureLogged = true;
            log("settings unavailable yet, overrides temporarily off: " + detail);
        }
    }

    private static void log(String message) {
        Log.i(TAG, message);
        XposedBridge.log(TAG + ": " + message);
    }

    private static final class Settings {
        final boolean fakeTransitSupported;
        final boolean fakeTransferEligibility;
        final boolean fakeRtsmModel;
        final boolean fakeEse;
        final boolean verboseRtsm;
        final boolean probeHttp;
        final boolean deleteSsd;
        final boolean purgeFailedCards;
        final boolean fakeDoorkey;
        final boolean probeDoorkey;
        final boolean probeEse;
        final boolean fakeEseOpen;
        final String productCode;
        final String buildModel;
        final boolean fakeSkmsIdentity;
        final boolean fakeSeAgent;
        final String rtsmCplc;
        final String rtsmImei;
        final String rtsmInstanceId;
        final String rtsmAmsdType;

        Settings() {
            this(new Bundle());
        }

        Settings(Bundle bundle) {
            fakeTransitSupported = bundle.getBoolean(
                    ModuleSettings.KEY_FAKE_TRANSIT_SUPPORTED, false);
            fakeTransferEligibility = bundle.getBoolean(
                    ModuleSettings.KEY_FAKE_TRANSFER_ELIGIBILITY, false);
            fakeRtsmModel = bundle.getBoolean(
                    ModuleSettings.KEY_FAKE_RTSM_MODEL, false);
            fakeEse = bundle.getBoolean(ModuleSettings.KEY_FAKE_ESE, false);
            verboseRtsm = bundle.getBoolean(ModuleSettings.KEY_VERBOSE_RTSM, false);
            probeHttp = bundle.getBoolean(ModuleSettings.KEY_PROBE_HTTP, false);
            deleteSsd = bundle.getBoolean(ModuleSettings.KEY_DELETE_SSD, false);
            purgeFailedCards = bundle.getBoolean(
                    ModuleSettings.KEY_PURGE_FAILED_CARDS, false);
            fakeDoorkey = bundle.getBoolean(ModuleSettings.KEY_FAKE_DOORKEY, false);
            probeDoorkey = bundle.getBoolean(ModuleSettings.KEY_PROBE_DOORKEY, false);
            probeEse = bundle.getBoolean(ModuleSettings.KEY_PROBE_ESE, false);
            fakeEseOpen = bundle.getBoolean(ModuleSettings.KEY_FAKE_ESE_OPEN, false);
            String code = bundle.getString(ModuleSettings.KEY_PRODUCT_CODE);
            String bm = bundle.getString(ModuleSettings.KEY_BUILD_MODEL);
            buildModel = (bm == null) ? "" : bm;
            productCode = (code == null || code.length() == 0)
                    ? (buildModel.length() == 0
                            ? DEFAULT_PRODUCT_CODE : buildModel + "ZKDCHC")
                    : code;
            fakeSkmsIdentity = bundle.getBoolean(ModuleSettings.KEY_FAKE_SKMS_IDENTITY, false);
            fakeSeAgent = bundle.getBoolean(ModuleSettings.KEY_FAKE_SE_AGENT, false);
            rtsmCplc = trim(bundle.getString(ModuleSettings.KEY_RTSM_CPLC));
            rtsmImei = trim(bundle.getString(ModuleSettings.KEY_RTSM_IMEI));
            rtsmInstanceId = trim(bundle.getString(ModuleSettings.KEY_RTSM_INSTANCE_ID));
            rtsmAmsdType = trim(bundle.getString(ModuleSettings.KEY_RTSM_AMSD_TYPE));
        }

        static Settings fromBundle(Bundle bundle) {
            return new Settings(bundle);
        }

        private static String trim(String value) {
            return value == null ? "" : value.trim();
        }
    }

    /** The model to present: user-configured, falling back to SM-S9110. */
    private static String effectiveModel(Settings settings) {
        if (settings.buildModel != null && settings.buildModel.length() > 0) {
            return settings.buildModel;
        }
        return TARGET_MODEL;
    }

    /** Product code follows the spoofed model unless overridden explicitly. */
    private static String effectiveProductCode(Settings settings) {
        if (settings.productCode != null && settings.productCode.length() > 0) {
            return settings.productCode;
        }
        return effectiveModel(settings) + "ZKDCHC";
    }
}
