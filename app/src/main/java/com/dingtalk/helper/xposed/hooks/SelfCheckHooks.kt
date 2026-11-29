package com.dingtalk.helper.xposed.hooks

import android.os.Build
import com.dingtalk.helper.xposed.HookEntry
import com.dingtalk.helper.xposed.utils.Constants
import com.dingtalk.helper.xposed.utils.HookUtils
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * 一致性自检（2026-11-29 新增）。
 *
 * 解决的问题：模块有 19 个 handler 各自改一批值，改完之后**没人核对它们互相是否自洽**。
 * 实测踩过的坑：
 *   - Build.MODEL 是 S23，但 ro.board.platform 还是 vivo
 *   - Build.FINGERPRINT 写 Android 14，但 ro.build.version.sdk 还是 32
 *   - cpuinfo 改成 ARMv8，但 ro.product.cpu.abi 还是 x86_64
 * 单看每一项都"改过了"，合起来一眼假，而且日志里看不出来。
 *
 * 做法：等所有 hook 装完（延迟 12 秒，避开 App 初始化覆盖），按当前 DeviceConfig
 * 逐项核对，把不一致的**成对打出来**，一行一个。
 *
 * 这是只读自检，不改任何值——改值是各 handler 的职责，这里只负责发现脱节。
 */
class SelfCheckHooks : HookEntry.HookHandler {

    companion object {
        private const val TAG = "${Constants.LOG_PREFIX}:SelfCheck"

        @Volatile
        private var scheduled = false
    }

    override fun hook(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (scheduled) return
        scheduled = true
        try {
            val handlerClass = XposedHelpers.findClass("android.os.Handler", null)
            val looperClass = XposedHelpers.findClass("android.os.Looper", null)
            val mainLooper = XposedHelpers.callStaticMethod(looperClass, "getMainLooper")
            val handler = XposedHelpers.newInstance(handlerClass, mainLooper)
            val task = object : Runnable {
                override fun run() {
                    try {
                        report()
                    } catch (e: Throwable) {
                        HookUtils.log("$TAG: 自检异常 ${e.javaClass.simpleName}: ${e.message}")
                    }
                }
            }
            // 12 秒：等 EmulatorHooks 的 3s/10s 延迟重写都跑完
            XposedHelpers.callMethod(handler, "postDelayed", task, 12000L)
        } catch (e: Throwable) {
            HookUtils.log("$TAG: 自检调度失败: ${e.message}")
        }
    }

    private fun report() {
        val issues = mutableListOf<String>()
        var checked = 0

        fun chk(name: String, actual: Any?, expected: Any?) {
            checked++
            val a = actual?.toString() ?: "null"
            val e = expected?.toString() ?: "null"
            if (a != e) issues.add("$name: 实际=$a 期望=$e")
        }

        fun prop(k: String): String? = try {
            val cls = XposedHelpers.findClass("android.os.SystemProperties", null)
            XposedHelpers.callStaticMethod(cls, "get", k) as? String
        } catch (_: Throwable) {
            null
        }

        try {
            // 1) Build 与 SystemProperties 同源字段
            chk("ro.product.model", prop("ro.product.model"), Build.MODEL)
            chk("ro.product.brand", prop("ro.product.brand"), Build.BRAND)
            chk("ro.product.device", prop("ro.product.device"), Build.DEVICE)
            chk("ro.hardware", prop("ro.hardware"), Build.HARDWARE)
            chk("ro.product.board", prop("ro.product.board"), Build.BOARD)
            chk("ro.build.fingerprint", prop("ro.build.fingerprint"), Build.FINGERPRINT)

            // 2) 平台自洽
            chk("ro.board.platform vs BOARD", prop("ro.board.platform"), Build.BOARD)
            chk("ro.build.host", prop("ro.build.host"), Build.HOST)
            chk("ro.build.flavor", prop("ro.build.flavor"), "${Build.DEVICE}-user")

            // 3) 版本自洽
            chk("ro.build.version.sdk", prop("ro.build.version.sdk"), Build.VERSION.SDK_INT)
            chk("ro.build.version.release", prop("ro.build.version.release"), Build.VERSION.RELEASE)
            chk("ro.build.version.security_patch",
                prop("ro.build.version.security_patch"), Build.VERSION.SECURITY_PATCH)

            // 4) ABI 自洽：cpu.abi 与 SUPPORTED_ABIS 首项必须一致
            val abi = prop("ro.product.cpu.abi")
            val abis = Build.SUPPORTED_ABIS
            chk("cpu.abi vs SUPPORTED_ABIS[0]", abi, abis?.firstOrNull())
            if (abis != null && abis.any { it.contains("x86") }) {
                issues.add("SUPPORTED_ABIS 仍含 x86: ${abis.joinToString(",")}")
            }

            // 5) 模拟器标识必须为空/0
            chk("ro.build.hv.platform", prop("ro.build.hv.platform"), "")
            chk("ro.dalvik.vm.native.bridge", prop("ro.dalvik.vm.native.bridge"), "")
            chk("ro.enable.native.bridge.exec", prop("ro.enable.native.bridge.exec"), "0")
            chk("ro.kernel.qemu", prop("ro.kernel.qemu"), "0")
            chk("ro.boot.qemu", prop("ro.boot.qemu"), "0")

            // 6) 机型档位不该出现 generic/emulator 字样
            val fp = Build.FINGERPRINT ?: ""
            for (bad in listOf("generic", "vbox", "test-keys", "emulator", "sdk_gphone")) {
                if (fp.contains(bad, ignoreCase = true)) {
                    issues.add("FINGERPRINT 含模拟器关键字 '$bad': $fp")
                }
            }

            // 7) DMI 目录（x86 虚拟机专有）
            try {
                val f = java.io.File("/sys/devices/virtual/dmi/id/sys_vendor")
                if (f.exists()) issues.add("DMI 仍可读: sys_vendor 存在（应由 tmpfs 覆盖）")
                else checked++
            } catch (_: Throwable) {}

            // 8) 传感器厂商与机型是否可能自洽（只做提示，不算错）
            val sensorHint = try {
                val ctx = XposedHelpers.callStaticMethod(
                    XposedHelpers.findClass("android.app.ActivityThread", null),
                    "currentActivityThread"
                )
                val sysCtx = XposedHelpers.callMethod(ctx, "getSystemContext")
                val sm = XposedHelpers.callMethod(sysCtx, "getSystemService", "sensor")
                val list = XposedHelpers.callMethod(sm, "getSensorList", -1) as? List<*>
                val vendors = list?.mapNotNull {
                    try { XposedHelpers.callMethod(it, "getVendor") as? String } catch (_: Throwable) { null }
                }?.distinct() ?: emptyList()
                "传感器 ${list?.size ?: 0} 个，厂商: ${vendors.joinToString("/")}"
            } catch (_: Throwable) {
                "传感器读取失败"
            }

            // 输出
            if (issues.isEmpty()) {
                HookUtils.log("$TAG: 一致性自检通过（$checked 项）")
            } else {
                HookUtils.log("$TAG: 一致性自检发现 ${issues.size} 项脱节（共查 $checked 项）:")
                for (i in issues) HookUtils.log("$TAG:   - $i")
            }
            HookUtils.log("$TAG: $sensorHint")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: 自检执行失败 ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
