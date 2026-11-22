package com.ealina.spayregionfix;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    private static final String TAG = "SpayRegionFix";
    private SharedPreferences preferences;
    private int sectionGap;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Spay CN Region Fix");

        preferences = getSharedPreferences(ModuleSettings.PREFERENCES_NAME, MODE_PRIVATE);

        int pagePadding = dp(24);
        sectionGap = dp(20);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pagePadding, pagePadding, pagePadding, pagePadding);

        TextView title = new TextView(this);
        title.setText("Spay CN Region Fix 1.9.0");
        title.setTextSize(20);
        title.setPadding(0, 0, 0, sectionGap);
        content.addView(title, matchWidthWrapHeight());

        TextView summary = new TextView(this);
        summary.setText("Disguise SM-S911B as the China variant SM-S9110 for Samsung Wallet. "
                + "Restart Wallet after changing a switch.");
        summary.setTextSize(16);
        summary.setPadding(0, 0, 0, sectionGap);
        content.addView(summary, matchWidthWrapHeight());

        addSwitch(content,
                "Restore China transit entry (TransitUtils.L)",
                "Rebuilds the transit card menu, deep link and activity entry.",
                ModuleSettings.KEY_FAKE_TRANSIT_SUPPORTED);

        addSwitch(content,
                "Fake transfer eligibility (K masks)",
                "Bypasses only TransitUtils.K(4, ...) and K(0x40, ...) in the "
                        + "old-card migration list.",
                ModuleSettings.KEY_FAKE_TRANSFER_ELIGIBILITY);

        addSectionHeading(content, "eSE channel (SKMS process)");

        addSwitch(content,
                "Log eSE APDU traffic",
                "Prints every APDU the SKMS agent pushes to the chip through "
                        + "SemServiceManager.send(), plus the raw response. This is the "
                        + "only place the SE conversation is visible in clear text.",
                ModuleSettings.KEY_PROBE_ESE);

        addSwitch(content,
                "Skip eSE session check",
                "Forces SemServiceManager.open() to report success. The session check "
                        + "is what Wallet surfaces as 90202009. Everything after it still "
                        + "runs on the real chip, so a failure moves one layer down "
                        + "instead of being hidden.",
                ModuleSettings.KEY_FAKE_ESE_OPEN);

        addSectionHeading(content, "Smart door card (智能门卡)");

        addSwitch(content,
                "Enable smart door card support",
                "Forces DummyKeyUtils.c() (isSupportDummyKey) to true so Wallet rebuilds "
                        + "the door key module, its dashboard entry and the add-card flow. "
                        + "The check compares one stored preference against a fixed prefix; "
                        + "this device fails it, which is why 智能门卡 never shows up.",
                ModuleSettings.KEY_FAKE_DOORKEY);

        addSwitch(content,
                "Log door card support decision",
                "Prints the preference value the door key check reads, the string it "
                        + "expects, and the final decision. Diagnostic only.",
                ModuleSettings.KEY_PROBE_DOORKEY);

        addSectionHeading(content, "Device identity (SM-S911B -> SM-S9110)");

        addSwitch(content,
                "Spoof device model as SM-S9110",
                "Overrides Build.MODEL, ro.product.* model properties, the RTSM init model "
                        + "and the x-sptsm-model request header.",
                ModuleSettings.KEY_FAKE_RTSM_MODEL);

        addSwitch(content,
                "Spoof eSE result code (SKMS 90202009 -> 00000001)",
                "Rewrites SKMSAgent jobExecutorManager() results that contain the eSE error "
                        + "code 90202009. This changes only the value Wallet sees; the real "
                        + "eSE is not modified. Caution: Wallet will then report a successful "
                        + "SSD creation to the server even though the SE did nothing, which is "
                        + "what makes the later putKey step fail. Prefer leaving this off while "
                        + "diagnosing.",
                ModuleSettings.KEY_FAKE_ESE);

        addSwitch(content,
                "Spoof device identity in SKMS process",
                "The SKMS agent sends the real deviceModel to its backend, which "
                        + "then withholds the eSE access allow list (encryptedAllowList) "
                        + "for unknown models - that failure surfaces as 90202009 even "
                        + "though the chip itself opens fine. Requires restarting Wallet.",
                ModuleSettings.KEY_FAKE_SKMS_IDENTITY);

        addSwitch(content,
                "Probe HTTP requests (URL + headers)",
                "Logs the first 8 Volley requests with final URL and headers, so we can "
                        + "verify modelName, x-smps-model-id and x-smps-model-detail-id "
                        + "actually leave the device spoofed.",
                ModuleSettings.KEY_PROBE_HTTP);

        addSwitch(content,
                "Log RTSM request details",
                "Prints x-sptsm-* headers and HttpUtil.a() arguments to logcat. Use this to "
                        + "see exactly what the server receives.",
                ModuleSettings.KEY_VERBOSE_RTSM);

        addSwitch(content,
                "Delete stale server-side SSD after a failed download",
                "After a failed transit download the module runs the RTSM SDK's own "
                        + "deleteAMSD script, so the next attempt's createSSD is not short "
                        + "circuited by a leftover record. One shot per Wallet process.",
                ModuleSettings.KEY_DELETE_SSD);

        addSectionHeading(content, "Optional header overrides (leave empty to keep real values)");

        addTextField(content,
                "x-sptsm-cplc",
                "eSE CPLC value. Only set this if you know the value you want to present.",
                ModuleSettings.KEY_RTSM_CPLC);

        addTextField(content,
                "x-sptsm-instance-id",
                "RTSM instance id presented to the server.",
                ModuleSettings.KEY_RTSM_INSTANCE_ID);

        addTextField(content,
                "x-sptsm-imei",
                "IMEI presented to Samsung Wallet only. This does not change the device IMEI.",
                ModuleSettings.KEY_RTSM_IMEI);

        addTextField(content,
                "ril.product_code (x-smps-model-detail-id)",
                "Full product code Wallet sends on every request, e.g. SM-S9110ZKDCHC. "
                        + "Empty keeps the real one (SM-S911BLIEEGY).",
                ModuleSettings.KEY_PRODUCT_CODE);

        addTextField(content,
                "Build.MODEL (x-smps-model-id / wallet-enabler modelName)",
                "Value forced into android.os.Build.MODEL before Wallet code runs. "
                        + "CommonSdkUtils caches it for x-smps-model-id. Empty = SM-S9110.",
                ModuleSettings.KEY_BUILD_MODEL);

        addSectionHeading(content, "SamsungSEAgent (com.samsung.android.ese)");

        addSwitch(content,
                "Bypass SamsungSEAgent caller filter",
                "SamsungSEAgent only answers callers on its own allow list; everything "
                        + "else comes back as ERROR_PERMISSION. This forces the filter to "
                        + "accept so the eSE APIs can be enumerated. Requires "
                        + "com.samsung.android.ese in the LSPosed scope.",
                ModuleSettings.KEY_FAKE_SE_AGENT);


        android.widget.Button seAgentButton = new android.widget.Button(this);
        seAgentButton.setText("Probe SamsungSEAgent (results go to logcat)");
        seAgentButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                probeSamsungSeAgent();
            }
        });
        content.addView(seAgentButton, matchWidthWrapHeight());

        TextView seAgentHint = new TextView(this);
        seAgentHint.setText("Binds the exported SamsungSEAgentService and calls the raw "
                + "ISseAgentApi transaction for each request type. Read only.");
        seAgentHint.setTextSize(14);
        seAgentHint.setPadding(0, 0, 0, dp(8));
        content.addView(seAgentHint, matchWidthWrapHeight());

        TextView warning = new TextView(this);
        warning.setText("These switches do not create a TSM, eSE, server entitlement, "
                + "or transport card. Real activation and migration can still fail.");
        warning.setTextSize(14);
        warning.setPadding(0, dp(4), 0, sectionGap);
        content.addView(warning, matchWidthWrapHeight());

        TextView scope = new TextView(this);
        scope.setText("Target: com.samsung.android.spay\n"
                + "com.samsung.android.spayfw\n"
                + "com.samsung.android.samsungpay.gear\n"
                + "Region: EG/EGY -> CN (always on)\n"
                + "Model: SM-S911B -> SM-S9110 (switch)\n"
                + "Door key: isSupportDummyKey -> true (switch)\n"
                + "eSE: 90202009 -> 00000001 (switch)\n"
                + "Default: all switches disabled");
        scope.setTextSize(14);
        content.addView(scope, matchWidthWrapHeight());

        ScrollView scrollView = new ScrollView(this);
        scrollView.addView(content, matchWidthWrapHeight());
        final int basePagePadding = pagePadding;
        scrollView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets windowInsets) {
                Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars());
                content.setPadding(
                        basePagePadding,
                        basePagePadding + bars.top,
                        basePagePadding,
                        basePagePadding + bars.bottom);
                return windowInsets;
            }
        });
        setContentView(scrollView);
    }

    private void addSectionHeading(LinearLayout content, String text) {
        TextView heading = new TextView(this);
        heading.setText(text);
        heading.setTextSize(18);
        heading.setPadding(0, dp(12), 0, dp(8));
        content.addView(heading, matchWidthWrapHeight());
    }

    private void addSwitch(LinearLayout content, String label, String description,
            final String key) {
        Switch toggle = new Switch(this);
        toggle.setText(label);
        toggle.setTextSize(17);
        toggle.setChecked(preferences.getBoolean(key, false));
        toggle.setPadding(0, dp(12), 0, dp(4));
        content.addView(toggle, matchWidthWrapHeight());

        TextView detail = new TextView(this);
        detail.setText(description);
        detail.setTextSize(14);
        detail.setPadding(0, 0, 0, dp(8));
        content.addView(detail, matchWidthWrapHeight());

        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                preferences.edit().putBoolean(key, isChecked).apply();
            }
        });
    }

    private void addTextField(LinearLayout content, String label, String description,
            final String key) {
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextSize(16);
        caption.setPadding(0, dp(12), 0, dp(4));
        content.addView(caption, matchWidthWrapHeight());

        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("empty = unchanged");
        input.setText(preferences.getString(key, ""));
        input.setSelection(input.getText().length());
        content.addView(input, matchWidthWrapHeight());

        TextView detail = new TextView(this);
        detail.setText(description);
        detail.setTextSize(14);
        detail.setPadding(0, 0, 0, dp(8));
        content.addView(detail, matchWidthWrapHeight());

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                preferences.edit()
                        .putString(key, s == null ? "" : s.toString().trim())
                        .apply();
            }
        });
    }

    /**
     * Talks to the exported SamsungSEAgentService (com.samsung.android.ese) with raw
     * binder transactions, so we can enumerate what the eSE agent exposes without
     * needing its SDK. Read-only: no payload is supplied.
     */
    private void probeSamsungSeAgent() {
        final android.content.Context context = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                android.content.ServiceConnection connection = null;
                try {
                    android.content.Intent intent = new android.content.Intent(
                            "com.samsung.android.ese.SamsungSEAgentService");
                    intent.setPackage("com.samsung.android.ese");
                    final java.util.concurrent.CountDownLatch latch =
                            new java.util.concurrent.CountDownLatch(1);
                    final android.os.IBinder[] holder = new android.os.IBinder[1];
                    final android.content.ServiceConnection conn =
                            new android.content.ServiceConnection() {
                        @Override
                        public void onServiceConnected(android.content.ComponentName name,
                                android.os.IBinder service) {
                            holder[0] = service;
                            latch.countDown();
                        }

                        @Override
                        public void onServiceDisconnected(android.content.ComponentName name) {
                        }
                    };
                    connection = conn;
                    boolean bound = context.bindService(
                            intent, conn, android.content.Context.BIND_AUTO_CREATE);
                    latch.await(6, java.util.concurrent.TimeUnit.SECONDS);
                    android.os.IBinder binder = holder[0];
                    android.util.Log.i(TAG, "SEAgent bind=" + bound + " binder=" + binder);
                    if (binder == null) {
                        return;
                    }

                    dalvik.system.DexClassLoader dex = new dalvik.system.DexClassLoader(
                            "/system/priv-app/SamsungSeAgent/SamsungSeAgent.apk",
                            context.getCodeCacheDir().getAbsolutePath(),
                            null, context.getClassLoader());
                    Class<?> resultClass = dex.loadClass("d0.v");
                    Object creator = resultClass.getField("CREATOR").get(null);
                    java.lang.reflect.Method createFromParcel = creator.getClass()
                            .getMethod("createFromParcel", android.os.Parcel.class);

                    String[] methods = new String[]{
                            "getSEId", "getSEData", "getSEAvailableMemorySize",
                            "getCasdCertificate", "syncLatestSeState", "deleteCardContent",
                            "getVersionCode", "getVersionName", "updateAccessPolicy",
                            "setEnvironment", "checkEligibility", "executeScript",
                            "executeAttestationRemoteJob", "retrieveRemoteData",
                            "controlContactlessEntry", "deactivateContactlessStatus",
                            "onNfcCosUpdate"};

                    for (int type = 1; type <= 4; type++) {
                      for (String method : methods) {
                        android.os.Parcel data = android.os.Parcel.obtain();
                        android.os.Parcel reply = android.os.Parcel.obtain();
                        try {
                            data.writeInterfaceToken("com.samsung.android.ese.ISseAgentApi");
                            data.writeInt(type);
                            data.writeString(method);
                            android.os.Parcelable payload = buildPayload(
                                    resultClass.getClassLoader(), new Object[0]);
                            data.writeInt(1); // non-null, matches readTypedObject()
                            payload.writeToParcel(data, 0);
                            binder.transact(1, data, reply, 0);
                            reply.readException();
                            Object result;
                            try {
                                result = createFromParcel.invoke(creator, reply);
                            } catch (Throwable ignored) {
                                // some calls return a bare value instead of d0/v
                                result = null;
                                android.util.Log.i(TAG, "SEAgent type=" + type + " " + method
                                        + " -> raw=" + reply.readString());
                            }
                            android.util.Log.i(TAG, "SEAgent type=" + type + " " + method
                                    + " -> ok=" + readField(resultClass, result, "a")
                                    + " value=" + readField(resultClass, result, "b")
                                    + " json=" + readField(resultClass, result, "d"));
                        } catch (Throwable throwable) {
                            android.util.Log.i(TAG, "SEAgent type=" + type + " " + method
                                    + " failed: " + throwable);
                        } finally {
                            data.recycle();
                            reply.recycle();
                        }
                      }
                    }
                } catch (Throwable throwable) {
                    android.util.Log.i(TAG, "SEAgent probe failed: " + throwable);
                } finally {
                    if (connection != null) {
                        try {
                            context.unbindService(connection);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }).start();
    }

    /**
     * Builds the SE agent payload: int argCount, then for each argument a byte with
     * the RequestParameters$Type ordinal followed by the encoded value.
     */
    private static android.os.Parcelable buildPayload(
            ClassLoader loader, Object[] args) throws Exception {
        Class<?> payloadClass = loader.loadClass("com.samsung.android.ese.e");
        android.os.Parcel parcel = android.os.Parcel.obtain();
        parcel.writeInt(args.length);
        for (Object arg : args) {
            if (arg instanceof String) {
                parcel.writeByte((byte) 6); // STRING
                parcel.writeString((String) arg);
            } else if (arg instanceof Integer) {
                parcel.writeByte((byte) 1); // INTEGER
                parcel.writeInt((Integer) arg);
            } else if (arg instanceof byte[]) {
                parcel.writeByte((byte) 7); // BYTE_ARRAY
                parcel.writeByteArray((byte[]) arg);
            } else {
                throw new IllegalArgumentException("unsupported arg " + arg);
            }
        }
        parcel.setDataPosition(0);
        Object creator = payloadClass.getField("CREATOR").get(null);
        java.lang.reflect.Method create = creator.getClass()
                .getMethod("createFromParcel", android.os.Parcel.class);
        Object payload = create.invoke(creator, parcel);
        parcel.recycle();
        return (android.os.Parcelable) payload;
    }

    private static Object readField(Class<?> owner, Object instance, String name) {
        try {
            java.lang.reflect.Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(instance);
        } catch (Throwable throwable) {
            return "<" + throwable + ">";
        }
    }

    private LinearLayout.LayoutParams matchWidthWrapHeight() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
