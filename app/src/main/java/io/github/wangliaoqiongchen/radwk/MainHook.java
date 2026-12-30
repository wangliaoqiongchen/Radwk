package io.github.wangliaoqiongchen.radwk;

import android.app.Activity;
import android.util.Log;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * WakeUp课程表 (com.suda.yzune.wakeupschedule) 去广告。
 *
 * 广告决策中心是一个混淆类，四个闸门方法内部依次检查
 * admissionBlock / vipUser / abBlock，全部通过才返回"有广告"。
 * 这里把闸门替换为免广告分支的返回值，等价于 App 自身对 VIP 用户
 * 走的路径，不触碰会员、支付或服务端状态。
 *
 * 闸门对应关系（smali 中的 adType 字符串）：
 *   OooO0Oo()Z  -> coldSplash      冷启动开屏广告
 *   OooO00o()Z  -> hotSplash       热启动开屏广告
 *   OooO0O0()Z  -> scheduleInsert  课表页插入广告
 *   OooO0oo()I  -> scheduleStream  课表信息流广告（返回资源 id，-1 表示无广告）
 *   OooO0OO()Z  -> 信息流广告总开关
 *
 * 每个 App 版本的混淆名不同，下表按版本列出，模块逐个尝试、命中即 hook，
 * 因此同一个 APK 可同时支持多个 App 版本。
 */
public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "WakeUpNoAd";
    private static final String TARGET_PKG = "com.suda.yzune.wakeupschedule";

    // 注意：传给 Xposed 的必须是 Java 点分名，不是 smali 描述符
    private static final String[] AD_GATES = {
            "o0Ooo0oo.o00O0000",     // 7.0.0 (versionCode 590)
            "o0OOo0oO.o000000O",     // 6.9.0 (versionCode 580)
    };
    private static final String[] RESUME_START = {"o0000oO", "o00000O"};
    private static final String[] RESUME_FINISH = {"o0000oo", "o00000O0"};
    private static final String[] LOAD_AD = {"OooOooO", "Oooo000"};

    private static final String RESUME_ACTIVITY =
            "com.suda.yzune.wakeupschedule.launch.pages.resume.ResumeSplashActivity";
    private static final String BASE_SPOT = "com.homework.fastad.core.BaseFastAdSpot";
    private static final String SPLASH_SPOT = "com.homework.fastad.splash.FastSplashSpot";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpp) {
        if (!TARGET_PKG.equals(lpp.packageName)) {
            return;
        }
        log("module loaded into " + lpp.packageName);
        ClassLoader cl = lpp.classLoader;

        Class<?> gate = findFirst(cl, AD_GATES, "ad gate class");
        if (gate != null) {
            hookGateFalse(gate, "OooO0Oo", "coldSplash");
            hookGateFalse(gate, "OooO00o", "hotSplash");
            hookGateFalse(gate, "OooO0O0", "scheduleInsert");
            hookGateFalse(gate, "OooO0OO", "streamSwitch");

            try {
                XposedHelpers.findAndHookMethod(gate, "OooO0oo",
                        new XC_MethodReplacement() {
                            @Override
                            protected Object replaceHookedMethod(MethodHookParam param) {
                                return -1;
                            }
                        });
                log("hooked scheduleStream gate (int)");
            } catch (Throwable t) {
                log("scheduleStream gate hook failed: " + t);
            }
        }

        // 热启动广告页直接跳过：不启动广告流程，立即走它自己的 finish 转场
        try {
            final Class<?> resume = XposedHelpers.findClass(RESUME_ACTIVITY, cl);
            final String finishMethod = findMethodName(resume, RESUME_FINISH);
            final String startMethod = findMethodName(resume, RESUME_START);
            if (startMethod != null) {
                XposedHelpers.findAndHookMethod(resume, startMethod, new XC_MethodReplacement() {
                    @Override
                    protected Object replaceHookedMethod(MethodHookParam param) {
                        log("ResumeSplashActivity ad flow suppressed");
                        Activity act = (Activity) param.thisObject;
                        try {
                            if (finishMethod != null) {
                                XposedHelpers.callMethod(param.thisObject, finishMethod);
                            } else {
                                act.finish();
                            }
                        } catch (Throwable t) {
                            act.finish();
                        }
                        return null;
                    }
                });
                log("hooked ResumeSplashActivity (" + startMethod + ")");
            } else {
                log("ResumeSplashActivity start method not found");
            }
        } catch (Throwable t) {
            log("ResumeSplashActivity hook failed: " + t);
        }

        // SDK 层保险丝：仅拦截开屏广告位的请求（FastSplashSpot），
        // 其他类型（激励视频等信息流）放行，避免误伤用户主动观看的场景
        try {
            Class<?> spot = XposedHelpers.findClass(BASE_SPOT, cl);
            final Class<?> splashSpot = XposedHelpers.findClass(SPLASH_SPOT, cl);
            String loadAd = findMethodName(spot, LOAD_AD);
            if (loadAd == null) {
                throw new NoSuchMethodError("loadAd");
            }
            XposedHelpers.findAndHookMethod(spot, loadAd, String.class,
                    new XC_MethodReplacement() {
                        @Override
                        protected Object replaceHookedMethod(MethodHookParam param) throws Throwable {
                            if (splashSpot.isInstance(param.thisObject)) {
                                log("FastSplashSpot.loadAd suppressed");
                                return null;
                            }
                            return XposedBridge.invokeOriginalMethod(
                                    param.method, param.thisObject, param.args);
                        }
                    });
            log("hooked BaseFastAdSpot.loadAd (splash-only kill, " + loadAd + ")");
        } catch (Throwable t) {
            log("BaseFastAdSpot hook failed: " + t);
        }
    }

    private static Class<?> findFirst(ClassLoader cl, String[] names, String what) {
        for (String name : names) {
            try {
                Class<?> c = XposedHelpers.findClass(name, cl);
                log(what + ": " + name);
                return c;
            } catch (Throwable ignored) {
                // 尝试下一个版本的名字
            }
        }
        log("FATAL: " + what + " not found for this app version");
        return null;
    }

    private static String findMethodName(Class<?> clazz, String[] names) {
        for (String name : names) {
            try {
                clazz.getDeclaredMethod(name);
                return name;
            } catch (Throwable ignored) {
                // 尝试下一个版本的名字
            }
        }
        return null;
    }

    private static void hookGateFalse(Class<?> gate, String method, final String tag) {
        try {
            XposedHelpers.findAndHookMethod(gate, method, new XC_MethodReplacement() {
                @Override
                protected Object replaceHookedMethod(MethodHookParam param) {
                    return false;
                }
            });
            log("hooked " + tag + " gate");
        } catch (Throwable t) {
            log(tag + " gate hook failed: " + t);
        }
    }

    private static void log(String msg) {
        Log.i(TAG, msg);
        XposedBridge.log("[" + TAG + "] " + msg);
    }
}
