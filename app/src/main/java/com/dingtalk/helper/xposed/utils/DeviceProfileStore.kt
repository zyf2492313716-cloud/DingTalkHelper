package com.dingtalk.helper.xposed.utils

import com.dingtalk.helper.xposed.HookEntry
import java.io.File
import java.util.Random

/**
 * 机型档位持久化。
 *
 * 2026-10-29 发现的原设计问题：EmulatorHooks 原来 `DEVICE_PROFILES.random()` 是
 * **每个进程**随机一次 —— 钉钉有主进程 + :channel + 推送等多个进程，还会频繁重启，
 * 于是 brand/model/fingerprint/IMEI/AndroidID/序列号 全都在不停变化。
 * 对"真实使用"是致命的：同一账号短时间内设备指纹不断漂移，比不伪装更容易被风控。
 *
 * 现在：首次启动随机选一档并写入 App 私有目录，之后永远复用它。
 */
object DeviceProfileStore {
    private const val FILE_NAME = "device_profile_index"

    @Volatile
    private var cached: Int = -1

    fun pick(size: Int): Int {
        if (cached in 0 until size) return cached
        if (size <= 0) return 0

        val file: File? = try {
            HookEntry.moduleContext?.let { File(it.filesDir, FILE_NAME) }
        } catch (_: Throwable) {
            null
        }

        // 读已有选择
        try {
            if (file != null && file.exists()) {
                file.readText().trim().toIntOrNull()?.let { idx ->
                    if (idx in 0 until size) {
                        cached = idx
                        return idx
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // 首次：随机并落盘
        val idx = Random().nextInt(size)
        try {
            file?.writeText(idx.toString())
        } catch (_: Throwable) {
        }
        cached = idx
        return idx
    }
}
