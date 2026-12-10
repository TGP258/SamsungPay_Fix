package com.ealina.spayregionfix;

import android.graphics.Typeface;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Secondary page: every diagnostic switch, header override and raw probe from
 * the original module UI, kept out of the primary page.
 */
public final class DeveloperActivity extends ThemedActivity {
    private static final String TAG = "SpayRegionFix";


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("开发者设置");

        LinearLayout content = buildPage();

        LinearLayout hero = buildCard();
        TextView title = new TextView(this);
        title.setText("开发者设置");
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        hero.addView(title, matchWidthWrapHeight());
        TextView subtitle = new TextView(this);
        subtitle.setText("诊断探针 / 请求头覆盖 / 底层通道。修改后重启钱包生效。");
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setTextSize(13);
        subtitle.setPadding(0, dp(4), 0, 0);
        hero.addView(subtitle, matchWidthWrapHeight());
        content.addView(hero, matchWidthWrapHeight());
        content.addView(verticalGap(14));

        LinearLayout card = buildCard();

        addSectionHeading(card, "eSE 通道（SKMS 进程）");
        addSwitch(card, "记录 eSE APDU 流量",
                "打印 SKMS agent 推给芯片的每条 APDU 及原始应答（明文）。",
                ModuleSettings.KEY_PROBE_ESE, false);
        addSwitch(card, "跳过 eSE 会话检查",
                "强制 SemServiceManager.open() 返回成功。后续仍访问真实芯片，"
                        + "失败点下移至下一层。",
                ModuleSettings.KEY_FAKE_ESE_OPEN, false);

        addSectionHeading(card, "智能门卡");
        addSwitch(card, "记录门卡支持判定",
                "打印门卡检查读取的偏好值、期望值与最终判定。",
                ModuleSettings.KEY_PROBE_DOORKEY, false);

        addSectionHeading(card, "身份与 TSM 调试");
        addSwitch(card, "SKMS 进程内伪装设备身份",
                "SKMS 后端按 deviceModel 决定是否下发 encryptedAllowList。"
                        + "注意：开启后 attestation 第二步可能因机型与证书不一致被拒，"
                        + "默认关闭。",
                ModuleSettings.KEY_FAKE_SKMS_IDENTITY, false);
        addSwitch(card, "记录 HTTP 请求（URL + 头）",
                "打印前 40 条 Volley 请求的最终 URL 与请求头。",
                ModuleSettings.KEY_PROBE_HTTP, false);
        addSwitch(card, "记录 RTSM 请求细节",
                "打印 x-sptsm-* 头与 HttpUtil.a() 参数。",
                ModuleSettings.KEY_VERBOSE_RTSM, false);
        addSwitch(card, "失败后删除服务端残留 SSD",
                "下载失败后运行 RTSM SDK 的 deleteAMSD 脚本，避免 createSSD "
                        + "被残留记录短路。",
                ModuleSettings.KEY_DELETE_SSD, false);

        addSectionHeading(card, "请求头覆盖（留空 = 保持真实值）");
        addTextField(card, "x-sptsm-cplc",
                "eSE CPLC 值，仅在明确知道目标值时设置。",
                ModuleSettings.KEY_RTSM_CPLC);
        addTextField(card, "x-sptsm-instance-id",
                "呈现给服务端的 RTSM 实例 ID。",
                ModuleSettings.KEY_RTSM_INSTANCE_ID);
        addTextField(card, "x-sptsm-imei",
                "呈现给三星钱包的 IMEI，不改变真实 IMEI。",
                ModuleSettings.KEY_RTSM_IMEI);
        addTextField(card, "ril.product_code（x-smps-model-detail-id）",
                "留空 = 自动跟随伪装型号（型号 + ZKDCHC）。",
                ModuleSettings.KEY_PRODUCT_CODE);

        addSectionHeading(card, "SamsungSEAgent（com.samsung.android.ese）");
        addSwitch(card, "绕过 SamsungSEAgent 调用方过滤",
                "强制 eSE agent 的调用方白名单通过。需要在 LSPosed 作用域勾选 "
                        + "com.samsung.android.ese。",
                ModuleSettings.KEY_FAKE_SE_AGENT, false);

        Button seAgentButton = new Button(this);
        seAgentButton.setText("枚举 SamsungSEAgent 接口（输出至 logcat）");
        seAgentButton.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                probeSamsungSeAgent();
            }
        });
        card.addView(seAgentButton, matchWidthWrapHeight());

        TextView seAgentHint = new TextView(this);
        seAgentHint.setText("绑定导出的 SamsungSEAgentService 并调用原始 ISseAgentApi "
                + "事务，只读操作。");
        seAgentHint.setTextColor(COLOR_MUTED);
        seAgentHint.setTextSize(12);
        seAgentHint.setPadding(dp(4), dp(6), dp(4), dp(8));
        card.addView(seAgentHint, matchWidthWrapHeight());

        content.addView(card, matchWidthWrapHeight());
    }

    /**
     * Talks to the exported SamsungSEAgentService (com.samsung.android.ese) with
     * raw binder transactions, so we can enumerate what the eSE agent exposes
     * without needing its SDK. Read-only: no payload is supplied.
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
     * Builds the SE agent payload: int argCount, then for each argument a byte
     * with the RequestParameters$Type ordinal followed by the encoded value.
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
}
