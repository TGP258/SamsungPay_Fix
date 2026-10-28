package com.ealina.spayregionfix;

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
    private static final String COUNTRY_SELECTOR =
            "com.samsung.android.spay.common.util.CountryISOSelector";
    private static final String SERVICE_TYPE_TABLE =
            "com.samsung.android.spay.common.servicetype.ServiceTypeTable";

    private static final Map<String, String> PROPERTY_OVERRIDES;
    private static final Set<Class<?>> HOOKED_SELECTOR_CLASSES;

    static {
        Map<String, String> properties = new HashMap<>();
        properties.put("ro.csc.sales_code", "CHC");
        properties.put("ril.sales_code", "CHC");
        properties.put("ro.csc.omcnw_code", "CHC");
        properties.put("ro.csc.official_csc", "CHC");
        properties.put("ro.csc.csc_code", "CHC");
        properties.put("ro.csc.country_code", "CN");
        properties.put("ro.csc.countryiso_code", "CN");
        properties.put("gsm.sim.operator.iso-country", "cn");
        properties.put("gsm.operator.iso-country", "cn");
        PROPERTY_OVERRIDES = Collections.unmodifiableMap(properties);
        HOOKED_SELECTOR_CLASSES = Collections.synchronizedSet(new HashSet<Class<?>>());
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam loadPackageParam)
            throws Throwable {
        String packageName = loadPackageParam.packageName;
        if (!SPAY_PACKAGE.equals(packageName) && !SPAYFW_PACKAGE.equals(packageName)) {
            return;
        }

        log("loading package=" + packageName
                + " process=" + loadPackageParam.processName
                + " version=" + getProcessVersion());

        hookProperties("android.os.SystemProperties");
        hookProperties("android.os.SemSystemProperties");
        hookTelephonyCountryIso(loadPackageParam.classLoader);
        installDynamicClassLoaderHooks();

        tryHookCountrySelector(loadPackageParam.classLoader);
        if (SPAY_PACKAGE.equals(packageName)) {
            hookServiceTypeTable(loadPackageParam.classLoader);
        }
    }

    private static void hookProperties(String className) {
        try {
            Class<?> propertiesClass = XposedHelpers.findClassIfExists(className, null);
            if (propertiesClass == null) {
                log(className + " not found");
                return;
            }

            XposedBridge.hookAllMethods(propertiesClass, "get", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args.length == 0 || !(param.args[0] instanceof String)) {
                        return;
                    }

                    String key = (String) param.args[0];
                    String replacement = PROPERTY_OVERRIDES.get(key);
                    if (replacement != null) {
                        param.setResult(replacement);
                    }
                }
            });
            log("property hook installed: " + className);
        } catch (Throwable throwable) {
            log("property hook failed for " + className + ": " + throwable);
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
                if (COUNTRY_SELECTOR.equals(loadedClass.getName())) {
                    hookCountrySelector(loadedClass);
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
            XposedBridge.hookAllMethods(selectorClass, "d", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult("CN");
                }
            });
            log("CountryISOSelector.d -> CN hook installed");
        } catch (Throwable throwable) {
            log("CountryISOSelector.d hook failed: " + throwable);
        }

        try {
            Class<?> countryClass = XposedHelpers.findClass(
                    "com.samsung.android.spay.common.constant.Country", selectorClass.getClassLoader());
            final Object china = XposedHelpers.getStaticObjectField(countryClass, "CN");
            XposedBridge.hookAllMethods(selectorClass, "b", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult(china);
                }
            });
            log("CountryISOSelector.b -> Country.CN hook installed");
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

    private static String getProcessVersion() {
        try {
            Class<?> versionClass = XposedHelpers.findClass("android.os.Build$VERSION", null);
            Method method = versionClass.getMethod("getAllVersions");
            Object versions = method.invoke(null);
            return String.valueOf(versions);
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static void log(String message) {
        Log.i(TAG, message);
        XposedBridge.log(TAG + ": " + message);
    }
}
