package com.dingtalk.helper.xposed

import android.content.Context
import com.dingtalk.helper.xposed.hooks.*
import com.dingtalk.helper.xposed.utils.Constants
import com.dingtalk.helper.xposed.utils.RealDeviceInfo
import com.dingtalk.helper.xposed.utils.HookUtils
import com.dingtalk.helper.utils.ConfigManager
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import com.dingtalk.helper.xposed.utils.HookLogger
import java.util.concurrent.Executors
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class HookEntry : IXposedHookLoadPackage, IXposedHookZygoteInit {

    companion object {
        const val TAG = Constants.LOG_PREFIX

        @Volatile var instance: HookEntry? = null

        @Volatile var moduleContext: Context? = null

        var isInitialized = false
            private set

        private var hookSuccessCount = 0
        private var hookFailCount = 0
    }

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        instance = this
        HookUtils.log("$TAG: 模块已加载到 Zygote")
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != Constants.DINGTALK_PACKAGE) {
            return
        }

        HookUtils.log("$TAG: 检测到钉钉应用加载")

        val totalStartTime = System.currentTimeMillis()

        hookSuccessCount = 0
        hookFailCount = 0

        try {
            initModuleContext(lpparam)
            // 必须在任何机型伪装之前抓真机信息（ROM 判定依赖它）
            RealDeviceInfo.capture()

            if (!ConfigManager.isEnabled()) {
                HookUtils.log("$TAG: 模块未启用，跳过注入")
                return
            }

            executeHooksOptimized(lpparam)

            HookUtils.log("$TAG: Hook 完成 - 成功: $hookSuccessCount, 失败: $hookFailCount")
            isInitialized = true

        } catch (e: Exception) {
            HookUtils.log("$TAG: 初始化失败: ${e.message}")
            if (Constants.DEBUG_MODE) {
                e.printStackTrace()
            }
        } finally {
            val totalDuration = System.currentTimeMillis() - totalStartTime
            HookUtils.log("$TAG: 总启动耗时 ${totalDuration}ms")
        }
    }

    /**
     * 逐 handler 关闭开关（2026-11-02 加）。
     *
     * 配置里写 disable_handlers = "NativeHook,RiskControlHooks"（逗号分隔，类名不带包），
     * 对应 handler 就完全不装钩子。用于二分定位"哪条钩子把 App 搞崩"：
     * 改配置 + 重启只要 30 秒，重编+重打 372MB 补丁要 6 分钟。
     */
    private fun keepHandler(handler: Any): Boolean {
        val name = handler.javaClass.simpleName
        if (name in disabledHandlers) {
            HookUtils.log("$TAG: 按配置跳过 handler[$name]")
            return false
        }
        return true
    }

    private val disabledHandlers: Set<String> by lazy {
        try {
            (com.dingtalk.helper.xposed.utils.ExternalConfig.get("disable_handlers") ?: "")
                .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun executeHooksOptimized(lpparam: XC_LoadPackage.LoadPackageParam) {
        val startTime = System.currentTimeMillis()

        val syncHandlers = listOf(
            DeepHidingHooks(),
            AntiTraceHooks(),
            EnvironmentHooks(),
            EmulatorHooks(),
            AppHidingHooks(),
            AdvancedAntiDetectionHooks()
        ).filter { keepHandler(it) }

        for (handler in syncHandlers) {
            val name = handler.javaClass.simpleName
            try {
                handler.hook(lpparam)
                hookSuccessCount++
                HookLogger.logSuccess(name)
            } catch (e: Throwable) {
                // 必须捕获 Throwable：NoSuchMethodError / NoClassDefFoundError 是 Error 不是 Exception，
                // 实测（2026-10-28 LSPatch）一个 handler 抛 Error 会把后续所有 hook 一起带走
                hookFailCount++
                HookUtils.log("$TAG: $name 加载失败: ${e}")
                if (Constants.DEBUG_MODE) {
                    e.printStackTrace()
                }
            }
        }

        val syncDuration = System.currentTimeMillis() - startTime
        HookUtils.log("$TAG: 同步 Hook 完成 (${syncDuration}ms)")

        val pool = Executors.newFixedThreadPool(4) { r ->
            Thread(r, "DTH-Init").apply { isDaemon = true }
        }

        val batch1 = listOf(
            LocationHooks(),
            WifiHooks(),
            CellHooks(),
            SensorHooks(),
            GnssHooks()
        ).filter { keepHandler(it) }

        val batch2 = listOf(
            NmeaHooks(),
            FusedLocationHooks(),
            DingTalkCompatHooks(),
            SafeguardHooks()
        ).filter { keepHandler(it) }

        val batch3 = listOf(
            DataCollectionInterceptor(),
            NativeHook(),
            RiskControlHooks(),
            RomCompatibilityHooks(),
            // 2026-11-29：一致性自检。只读、延迟 12 秒执行，
            // 放在最后一批保证它看到的是所有 handler 改完之后的最终状态。
            SelfCheckHooks()
        ).filter { keepHandler(it) }

        val latch = CountDownLatch(3)

        pool.submit {
            for (handler in batch1) {
                val name = handler.javaClass.simpleName
                try {
                    handler.hook(lpparam)
                    synchronized(this) { hookSuccessCount++ }
                    HookLogger.logSuccess(name)
                } catch (e: Throwable) {
                    // 同上：Error 也要接住，否则单个 handler 崩掉整批
                    synchronized(this) { hookFailCount++ }
                    HookUtils.log("$TAG: $name 加载失败: ${e}")
                    if (Constants.DEBUG_MODE) {
                        e.printStackTrace()
                    }
                }
            }
            latch.countDown()
        }

        pool.submit {
            for (handler in batch2) {
                val name = handler.javaClass.simpleName
                try {
                    handler.hook(lpparam)
                    synchronized(this) { hookSuccessCount++ }
                    HookLogger.logSuccess(name)
                } catch (e: Throwable) {
                    // 同上：Error 也要接住，否则单个 handler 崩掉整批
                    synchronized(this) { hookFailCount++ }
                    HookUtils.log("$TAG: $name 加载失败: ${e}")
                    if (Constants.DEBUG_MODE) {
                        e.printStackTrace()
                    }
                }
            }
            latch.countDown()
        }

        pool.submit {
            for (handler in batch3) {
                val name = handler.javaClass.simpleName
                try {
                    handler.hook(lpparam)
                    synchronized(this) { hookSuccessCount++ }
                    HookLogger.logSuccess(name)
                } catch (e: Throwable) {
                    // 同上：Error 也要接住，否则单个 handler 崩掉整批
                    synchronized(this) { hookFailCount++ }
                    HookUtils.log("$TAG: $name 加载失败: ${e}")
                    if (Constants.DEBUG_MODE) {
                        e.printStackTrace()
                    }
                }
            }
            latch.countDown()
        }

        latch.await(30, TimeUnit.SECONDS)
        pool.shutdown()

        val duration = System.currentTimeMillis() - startTime
        HookUtils.log("$TAG: 所有 Hook 已注入完成 (耗时 ${duration}ms)")
    }

    /**
     * 初始化模块上下文。
     *
     * 2026-10-28 实测（LSPatch 内嵌注入）暴露两个问题，这里一并修掉：
     * 1. 原实现只拿 ActivityThread.getSystemContext()——那是包名 "android" 的系统上下文，
     *    getSharedPreferences 会报 `No data directory found for package android`。
     *    改为优先取**目标 App 自己的 Context**（AndroidAppHelper.currentApplication()，
     *    LSPosed/LSPatch 下都可用），兜底才回退 system context 并用 createPackageContext 切包。
     * 2. 原实现初始化失败会 throw，直接把整个注入流程带崩（日志里只剩"初始化失败"，
     *    一条 hook 都没装）。改成失败不阻断：配置读不出来时按默认值继续注入。
     */
    private fun initModuleContext(lpparam: XC_LoadPackage.LoadPackageParam) {
        var ctx: Context? = null

        // 1) 目标 App 的 Application（内嵌注入时它就是当前进程的 context）
        try {
            val helperClass = XposedHelpers.findClass("android.app.AndroidAppHelper", lpparam.classLoader)
            ctx = XposedHelpers.callStaticMethod(helperClass, "currentApplication") as? Context
        } catch (_: Throwable) {
            // 经典 Xposed（非 LSPosed）没有 AndroidAppHelper，走下面的兜底
        }

        // 2) system context + createPackageContext 切到钉钉包
        if (ctx == null) {
            try {
                val activityThread = XposedHelpers.callStaticMethod(
                    XposedHelpers.findClass("android.app.ActivityThread", lpparam.classLoader),
                    "currentActivityThread"
                )
                val system = XposedHelpers.callMethod(activityThread, "getSystemContext") as? Context
                ctx = try {
                    system?.createPackageContext(lpparam.packageName, Context.CONTEXT_IGNORE_SECURITY)
                } catch (_: Throwable) {
                    system
                }
            } catch (_: Throwable) {
            }
        }

        moduleContext = ctx

        if (ctx == null) {
            HookUtils.log("$TAG: 模块上下文获取失败，配置将使用默认值（不阻断注入）")
            return
        }

        try {
            ConfigManager.init(ctx)
            HookUtils.log("$TAG: 模块上下文初始化成功（pkg=${ctx.packageName}）")
        } catch (e: Exception) {
            // 关键：不抛。否则一条 hook 都装不上（实测就是这个后果）
            HookUtils.log("$TAG: 配置初始化失败，按默认值继续注入: ${e.message}")
        }
    }

    interface HookHandler {
        fun hook(lpparam: XC_LoadPackage.LoadPackageParam)
    }
}
