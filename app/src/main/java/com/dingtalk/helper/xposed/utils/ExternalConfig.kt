package com.dingtalk.helper.xposed.utils

import org.json.JSONObject
import java.io.File

/**
 * 外部 JSON 配置通道（给 LSPatch 内嵌模式用）。
 *
 * 为什么要它：内嵌进目标 APK 后没有模块 UI，ConfigManager 的加密 prefs 没人写，
 * 于是"打卡坐标 / 各类开关"没法设 —— 功能装上了却没法真正使用。
 * 这里读一个纯文本 JSON，字段名与 ConfigManager 的 key 一致，缺省不影响原逻辑。
 *
 * 查找顺序（谁先存在用谁）：
 *   /sdcard/DTH.json → /storage/emulated/0/DTH.json → /mnt/sdcard/DTH.json
 *
 * 示例：
 * { "enabled": "true", "fake_location_enabled": "true",
 *   "latitude": "31.2304", "longitude": "121.4737",
 *   "fake_wifi_enabled": "true", "fake_cell_enabled": "true" }
 */
object ExternalConfig {
    @Volatile
    private var map: Map<String, String>? = null

    fun get(key: String): String? {
        val m = load() ?: return null
        return m[key]
    }

    fun reload() {
        map = null
    }

    private fun load(): Map<String, String>? {
        map?.let { return it }
        synchronized(this) {
            map?.let { return it }
            val result = mutableMapOf<String, String>()
            for (path in candidates()) {
                try {
                    val f = File(path)
                    if (!f.exists() || !f.canRead()) continue
                    val json = JSONObject(f.readText())
                    val it = json.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        result[k] = json.get(k).toString()
                    }
                    map = result
                    return result
                } catch (_: Throwable) {
                    // 换下一个路径
                }
            }
            map = result
            return result
        }
    }

    // 2026-10-29 实测：/sdcard 根目录被分区存储挡住（targetSdk 30+ 下 App 读根目录报
    // EACCES，不是 Unix 权限问题），所以首选 **App 自己的外部私有目录**
    //   /sdcard/Android/data/<pkg>/files/DTH.json
    // 这个路径 App 无需任何存储权限即可读写；宿主侧用 root cp 放进去。
    private fun candidates(): List<String> {
        val list = mutableListOf<String>()
        try {
            val ctx = com.dingtalk.helper.xposed.HookEntry.moduleContext
            ctx?.getExternalFilesDir(null)?.let { list.add(File(it, "DTH.json").absolutePath) }
            ctx?.filesDir?.let { list.add(File(it, "DTH.json").absolutePath) }
        } catch (_: Throwable) {
        }
        list.add("/sdcard/DTH.json")
        list.add("/storage/emulated/0/DTH.json")
        return list
    }
}
