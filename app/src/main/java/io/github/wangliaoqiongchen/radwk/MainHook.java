package io.github.wangliaoqiongchen.radwk;

import android.app.Activity;
import android.content.Intent;
import android.util.Log;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * WakeUp课程表 6.9.0 (com.suda.yzune.wakeupschedule) 去广告。
 *
 * 广告决策中心是混淆类 o0OOo0oO.o000000O（smali: Lo0OOo0oO/o000000O;），
 * 四个闸门方法内部依次检查 admissionBlock / vipUser / abBlock，全部通过
 * 才返回"有广告"。这里把闸门替换为免广告分支的返回值，等价于 App 自身
 * 对 VIP 用户走的路径，不触碰会员、支付或服务端状态。
 *
 * 闸门对应关系（smali 中的 adType 字符串）：
 *   OooO0Oo()Z  -> coldSplash      冷启动开屏广告
 *   OooO00o()Z  -> hotSplash       热启动开屏广告
 *   OooO0O0()Z  -> scheduleInsert  课表页插入广告
 *   OooO0oo()I  -> scheduleStream  课表信息流广告（返回资源 id，-1 表示无广告）
 *   OooO0OO()Z  -> 信息流广告总开关
 */
public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "WakeUpNoAd";
    private static final String TARGET_PKG = "com.suda.yzune.wakeupschedule";
    // 注意：传给 Xposed 的必须是 Java 点分名，不是 smali 描述符
    private static final String AD_GATE = "o0OOo0oO.o000000O";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpp) {
        if (!TARGET_PKG.equals(lpp.packageName)) {
            return;
        }
        log("module loaded into " + lpp.packageName);
        ClassLoader cl = lpp.classLoader;

        Class<?> gate = null;
        try {
            gate = XposedHelpers.findClass(AD_GATE, cl);
        } catch (Throwable t) {
            log("FATAL: ad gate class not found: " + t);
        }

        if (gate != null) {
            // Boolean 闸门：无广告
            hookGateFalse(gate, "OooO0Oo", "coldSplash");
            hookGateFalse(gate, "OooO00o", "hotSplash");
            hookGateFalse(gate, "OooO0O0", "scheduleInsert");
            hookGateFalse(gate, "OooO0OO", "streamSwitch");

            // Int 闸门：-1 = 无广告资源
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

        // 热启动广告页（ResumeSplashActivity）直接跳过：不注册广告流程，
        // 立即走它的正常 finish 转场
        try {
            Class<?> resume = XposedHelpers.findClass(
                    "com.suda.yzune.wakeupschedule.launch.pages.resume.ResumeSplashActivity", cl);
            XposedHelpers.findAndHookMethod(resume, "o00000O", new XC_MethodReplacement() {
                @Override
                protected Object replaceHookedMethod(MethodHookParam param) {
                    log("ResumeSplashActivity ad flow suppressed");
                    Activity act = (Activity) param.thisObject;
                    try {
                        XposedHelpers.callMethod(param.thisObject, "o00000O0");
                    } catch (Throwable t) {
                        act.finish();
                    }
                    return null;
                }
            });
            log("hooked ResumeSplashActivity");
        } catch (Throwable t) {
            log("ResumeSplashActivity hook failed: " + t);
        }

        // SDK 层保险丝：仅拦截开屏广告位的请求（FastSplashSpot），
        // 其他类型（激励视频等信息流）放行，避免误伤用户主动观看的场景
        try {
            Class<?> spot = XposedHelpers.findClass(
                    "com.homework.fastad.core.BaseFastAdSpot", cl);
            final Class<?> splashSpot = XposedHelpers.findClass(
                    "com.homework.fastad.splash.FastSplashSpot", cl);
            XposedHelpers.findAndHookMethod(spot, "Oooo000", String.class,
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
            log("hooked BaseFastAdSpot.loadAd (splash-only kill)");
        } catch (Throwable t) {
            log("BaseFastAdSpot hook failed: " + t);
        }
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
