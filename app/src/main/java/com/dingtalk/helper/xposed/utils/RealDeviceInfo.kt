package com.dingtalk.helper.xposed.utils

import android.os.Build

/**
 * 真机原始 Build 信息快照。
 *
 * 必须在任何机型伪装**之前**采集：RomCompatibilityHooks 原来直接用 Build.MANUFACTURER 判 ROM，
 * 而 EmulatorHooks 先一步把 Build 改成了假机型 —— 实测同一台 MuMu 三次启动分别被判成
 * MIUI / OneUI / ColorOS，然后去 hook 那些 ROM 根本不存在的类（每次都整段失败）。
 *
 * 采集点：HookEntry.handleLoadPackage 一开始（任何 handler 之前）。
 */
object RealDeviceInfo {
    @Volatile var manufacturer: String = ""
        private set
    @Volatile var brand: String = ""
        private set
    @Volatile var display: String = ""
        private set
    @Volatile var model: String = ""
        private set
    @Volatile var captured: Boolean = false
        private set

    fun capture() {
        if (captured) return
        try {
            manufacturer = Build.MANUFACTURER ?: ""
            brand = Build.BRAND ?: ""
            display = Build.DISPLAY ?: ""
            model = Build.MODEL ?: ""
        } catch (_: Throwable) {
        }
        captured = true
    }
}
