package com.dingtalk.helper.xposed.hooks

import android.hardware.SensorManager
import android.os.Build
import com.dingtalk.helper.xposed.HookEntry
import com.dingtalk.helper.xposed.data.RandomizedDeviceId
import com.dingtalk.helper.xposed.utils.Constants
import com.dingtalk.helper.xposed.utils.DeviceProfileStore
import com.dingtalk.helper.xposed.utils.HookUtils
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.io.File

class EmulatorHooks : HookEntry.HookHandler {

    companion object {
        private const val TAG = "${Constants.LOG_PREFIX}/Emulator"

        private val EMULATOR_SENSOR_KEYWORDS = setOf(
            "goldfish", "ranchu", "emulator", "qemu", "vbox",
            "genymotion", "nox", "bluestacks", "ldplayer"
        )

        private data class DeviceConfig(
            val brand: String,
            val model: String,
            val device: String,
            val product: String,
            val board: String,
            val hardware: String,
            val manufacturer: String,
            val fingerprint: String,
            val display: String,
            val incremental: String,
            val release: String,
            val sdkInt: Int,
            val securityPatch: String
        )

        @Suppress("SpellCheckingInspection")
        private val DEVICE_PROFILES = listOf(
            // ==================== Samsung ====================
            DeviceConfig(
                brand = "samsung", model = "SM-S928B", device = "e3q", product = "e3q",
                board = "pineapple", hardware = "qcom", manufacturer = "samsung",
                fingerprint = "samsung/e3q/e3q:14/UP1A.231005.007/S928BXXU3AXK4:user/release-keys",
                display = "UP1A.231005.007", incremental = "S928BXXU3AXK4",
                release = "14", sdkInt = 34, securityPatch = "2024-11-01"
            ),
            DeviceConfig(
                brand = "samsung", model = "SM-S911B", device = "r11", product = "r11",
                board = "taro", hardware = "qcom", manufacturer = "samsung",
                fingerprint = "samsung/r11/r11:14/UP1A.231005.007/S911BXXU5CWK1:user/release-keys",
                display = "UP1A.231005.007", incremental = "S911BXXU5CWK1",
                release = "14", sdkInt = 34, securityPatch = "2024-11-01"
            ),
            DeviceConfig(
                brand = "samsung", model = "SM-A546B", device = "a54x", product = "a54x",
                board = "s5e8835", hardware = "samsungexynos1380", manufacturer = "samsung",
                fingerprint = "samsung/a54x/a54x:14/UP1A.231005.007/A546BXXU7DXJ3:user/release-keys",
                display = "UP1A.231005.007", incremental = "A546BXXU7DXJ3",
                release = "14", sdkInt = 34, securityPatch = "2024-10-01"
            ),
            DeviceConfig(
                brand = "samsung", model = "SM-A346B", device = "a34x", product = "a34x",
                board = "mt6877", hardware = "mt6877", manufacturer = "samsung",
                fingerprint = "samsung/a34x/a34x:14/UP1A.231005.007/A346BXXU7DXI1:user/release-keys",
                display = "UP1A.231005.007", incremental = "A346BXXU7DXI1",
                release = "14", sdkInt = 34, securityPatch = "2024-09-01"
            ),
            DeviceConfig(
                brand = "samsung", model = "SM-F731B", device = "b3q", product = "b3q",
                board = "taro", hardware = "qcom", manufacturer = "samsung",
                fingerprint = "samsung/b3q/b3q:14/UP1A.231005.007/F731BXXU3AXK3:user/release-keys",
                display = "UP1A.231005.007", incremental = "F731BXXU3AXK3",
                release = "14", sdkInt = 34, securityPatch = "2024-11-01"
            ),
            DeviceConfig(
                brand = "samsung", model = "SM-N986B", device = "c2q", product = "c2q",
                board = "exynos990", hardware = "samsungexynos990", manufacturer = "samsung",
                fingerprint = "samsung/c2q/c2q:13/TP1A.220624.014/N986BXXS8FWA1:user/release-keys",
                display = "TP1A.220624.014", incremental = "N986BXXS8FWA1",
                release = "13", sdkInt = 33, securityPatch = "2024-01-01"
            ),
            // ==================== Xiaomi ====================
            DeviceConfig(
                brand = "xiaomi", model = "23127PN0CC", device = "houji", product = "houji",
                board = "kalama", hardware = "qcom", manufacturer = "Xiaomi",
                fingerprint = "Xiaomi/houji/houji:14/UKQ1.231003.001/V816.0.24.10.17.DEV:user/release-keys",
                display = "UKQ1.231003.001", incremental = "V816.0.24.10.17.DEV",
                release = "14", sdkInt = 34, securityPatch = "2024-10-01"
            ),
            DeviceConfig(
                brand = "xiaomi", model = "23116PN5BC", device = "manet", product = "manet",
                board = "manet", hardware = "qcom", manufacturer = "Xiaomi",
                fingerprint = "Xiaomi/manet/manet:14/UKQ1.231003.001/OS1.0.23.12.11.DEV:user/release-keys",
                display = "UKQ1.231003.001", incremental = "OS1.0.23.12.11.DEV",
                release = "14", sdkInt = 34, securityPatch = "2024-06-01"
            ),
            DeviceConfig(
                brand = "xiaomi", model = "Redmi Note 12", device = "topaz", product = "topaz",
                board = "mt6768", hardware = "mt6768", manufacturer = "Xiaomi",
                fingerprint = "Xiaomi/topaz/topaz:13/TP1A.220624.014/V14.0.23.12.13.DEV:user/release-keys",
                display = "TP1A.220624.014", incremental = "V14.0.23.12.13.DEV",
                release = "13", sdkInt = 33, securityPatch = "2023-12-01"
            ),
            DeviceConfig(
                brand = "xiaomi", model = "M2012K11AC", device = "star", product = "star",
                board = "kona", hardware = "qcom", manufacturer = "Xiaomi",
                fingerprint = "Xiaomi/star/star:13/TKQ1.220829.002/V14.0.23.9.27.DEV:user/release-keys",
                display = "TKQ1.220829.002", incremental = "V14.0.23.9.27.DEV",
                release = "13", sdkInt = 33, securityPatch = "2023-09-01"
            ),
            // ==================== Huawei ====================
            DeviceConfig(
                brand = "huawei", model = "ALN-AL10", device = "ALN", product = "ALN",
                board = "kirin9000s", hardware = "kirin9000s", manufacturer = "HUAWEI",
                fingerprint = "HUAWEI/ALN-AL10/ALN:14/HUAWEIALN-AL10/110.0.1.130C234E1:user/release-keys",
                display = "HUAWEIALN-AL10", incremental = "110.0.1.130C234E1",
                release = "14", sdkInt = 34, securityPatch = "2024-09-01"
            ),
            DeviceConfig(
                brand = "huawei", model = "MNA-AL00", device = "MNA", product = "MNA",
                board = "kirin990", hardware = "kirin990", manufacturer = "HUAWEI",
                fingerprint = "HUAWEI/MNA-AL00/MNA:12/SP1A.210812.016/12.0.1.160C605E2:user/release-keys",
                display = "SP1A.210812.016", incremental = "12.0.1.160C605E2",
                release = "12", sdkInt = 31, securityPatch = "2023-07-01"
            ),
            DeviceConfig(
                brand = "huawei", model = "BNE-AL00", device = "BNE", product = "BNE",
                board = "kirin9000s", hardware = "kirin9000s", manufacturer = "HUAWEI",
                fingerprint = "HUAWEI/BNE-AL00/BNE:14/HUAWEIBNE-AL00/102.0.1.120C636E1:user/release-keys",
                display = "HUAWEIBNE-AL00", incremental = "102.0.1.120C636E1",
                release = "14", sdkInt = 34, securityPatch = "2024-06-01"
            ),
            DeviceConfig(
                brand = "huawei", model = "VCN-AL00", device = "VCN", product = "VCN",
                board = "kirin990", hardware = "kirin990", manufacturer = "HUAWEI",
                fingerprint = "HUAWEI/VCN-AL00/VCN:12/SP1A.210812.016/12.0.0.126C605E2:user/release-keys",
                display = "SP1A.210812.016", incremental = "12.0.0.126C605E2",
                release = "12", sdkInt = 31, securityPatch = "2023-01-01"
            ),
            // ==================== OPPO ====================
            DeviceConfig(
                brand = "oppo", model = "PHZ110", device = "socrates", product = "socrates",
                board = "kite", hardware = "qcom", manufacturer = "OPPO",
                fingerprint = "OPPO/socrates/socrates:14/UKQ1.231003.001/PHZ110_14.0.1.600(EX01V110P02)_:user/release-keys",
                display = "UKQ1.231003.001", incremental = "PHZ110_14.0.1.600(EX01V110P02)_",
                release = "14", sdkInt = 34, securityPatch = "2024-08-01"
            ),
            DeviceConfig(
                brand = "oppo", model = "PJZ110", device = "astrid", product = "astrid",
                board = "mt6895", hardware = "mt6895", manufacturer = "OPPO",
                fingerprint = "OPPO/astrid/astrid:14/UKQ1.231003.001/PJZ110_14.0.1.500(EX01V110P01)_:user/release-keys",
                display = "UKQ1.231003.001", incremental = "PJZ110_14.0.1.500(EX01V110P01)_",
                release = "14", sdkInt = 34, securityPatch = "2024-07-01"
            ),
            DeviceConfig(
                brand = "oppo", model = "CPH2591", device = "magnolia", product = "magnolia",
                board = "mt6769", hardware = "mt6769", manufacturer = "OPPO",
                fingerprint = "OPPO/magnolia/magnolia:13/TP1A.220624.014/CPH2591_13.1.1.400(EX01V110P01)_:user/release-keys",
                display = "TP1A.220624.014", incremental = "CPH2591_13.1.1.400(EX01V110P01)_",
                release = "13", sdkInt = 33, securityPatch = "2023-11-01"
            ),
            // ==================== vivo ====================
            DeviceConfig(
                brand = "vivo", model = "V2324A", device = "V2324A", product = "V2324A",
                board = "kite", hardware = "qcom", manufacturer = "vivo",
                fingerprint = "vivo/V2324A/V2324A:14/UP1A.231005.007/14.0.23.12.12.W30.V1:user/release-keys",
                display = "UP1A.231005.007", incremental = "14.0.23.12.12.W30.V1",
                release = "14", sdkInt = 34, securityPatch = "2024-06-01"
            ),
            DeviceConfig(
                brand = "vivo", model = "V2332A", device = "V2332A", product = "V2332A",
                board = "mt6895", hardware = "mt6895", manufacturer = "vivo",
                fingerprint = "vivo/V2332A/V2332A:14/UKQ1.231003.001/14.0.12.2.W30.V1:user/release-keys",
                display = "UKQ1.231003.001", incremental = "14.0.12.2.W30.V1",
                release = "14", sdkInt = 34, securityPatch = "2024-05-01"
            ),
            DeviceConfig(
                brand = "vivo", model = "V2249A", device = "V2249A", product = "V2249A",
                board = "mt6769", hardware = "mt6769", manufacturer = "vivo",
                fingerprint = "vivo/V2249A/V2249A:13/TP1A.220624.014/13.0.8.5.W30.V1:user/release-keys",
                display = "TP1A.220624.014", incremental = "13.0.8.5.W30.V1",
                release = "13", sdkInt = 33, securityPatch = "2023-10-01"
            ),
            // ==================== OnePlus ====================
            DeviceConfig(
                brand = "oneplus", model = "CPH2573", device = "aston", product = "aston",
                board = "kalama", hardware = "qcom", manufacturer = "OnePlus",
                fingerprint = "OnePlus/aston/aston:14/UKQ1.230924.001/R.136e757_1:user/release-keys",
                display = "UKQ1.230924.001", incremental = "R.136e757_1",
                release = "14", sdkInt = 34, securityPatch = "2024-09-01"
            ),
            DeviceConfig(
                brand = "oneplus", model = "PJZ110", device = "sultan", product = "sultan",
                board = "mt6895", hardware = "mt6895", manufacturer = "OnePlus",
                fingerprint = "OnePlus/sultan/sultan:14/UKQ1.231003.001/Sultan_14.0.1.600:user/release-keys",
                display = "UKQ1.231003.001", incremental = "Sultan_14.0.1.600",
                release = "14", sdkInt = 34, securityPatch = "2024-08-01"
            ),
            // ==================== Honor ====================
            DeviceConfig(
                brand = "honor", model = "BVL-AN16", device = "BVL", product = "BVL",
                board = "kite", hardware = "qcom", manufacturer = "HONOR",
                fingerprint = "HONOR/BVL-AN16/BVL:14/UKQ1.231003.001/7.2.0.162SP2C636E2:user/release-keys",
                display = "UKQ1.231003.001", incremental = "7.2.0.162SP2C636E2",
                release = "14", sdkInt = 34, securityPatch = "2024-09-01"
            ),
            DeviceConfig(
                brand = "honor", model = "REP-AN00", device = "REP", product = "REP",
                board = "taro", hardware = "qcom", manufacturer = "HONOR",
                fingerprint = "HONOR/REP-AN00/REP:13/TP1A.220624.014/7.1.0.155C636E2:user/release-keys",
                display = "TP1A.220624.014", incremental = "7.1.0.155C636E2",
                release = "13", sdkInt = 33, securityPatch = "2023-12-01"
            ),
            // ==================== Realme ====================
            DeviceConfig(
                brand = "realme", model = "RMX3888", device = "gokun", product = "gokun",
                board = "kite", hardware = "qcom", manufacturer = "realme",
                fingerprint = "realme/gokun/gokun:14/UKQ1.231003.001/RMX3888_14.0.1.600EX110P01:user/release-keys",
                display = "UKQ1.231003.001", incremental = "RMX3888_14.0.1.600EX110P01",
                release = "14", sdkInt = 34, securityPatch = "2024-07-01"
            ),
            DeviceConfig(
                brand = "realme", model = "RMX3771", device = "kritzl", product = "kritzl",
                board = "mt6893", hardware = "mt6893", manufacturer = "realme",
                fingerprint = "realme/kritzl/kritzl:13/TP1A.220624.014/RMX3771_13.1.1.400EX110P01:user/release-keys",
                display = "TP1A.220624.014", incremental = "RMX3771_13.1.1.400EX110P01",
                release = "13", sdkInt = 33, securityPatch = "2023-11-01"
            ),
            // ==================== Google ====================
            DeviceConfig(
                brand = "google", model = "Pixel 8 Pro", device = "shiba", product = "shiba",
                board = "zuma", hardware = "zuma", manufacturer = "Google",
                fingerprint = "google/shiba/shiba:14/UD1A.231105.004/11021471:user/release-keys",
                display = "UD1A.231105.004", incremental = "11021471",
                release = "14", sdkInt = 34, securityPatch = "2024-11-05"
            ),
            DeviceConfig(
                brand = "google", model = "Pixel 7a", device = "lynx", product = "lynx",
                board = "taro", hardware = "qcom", manufacturer = "Google",
                fingerprint = "google/lynx/lynx:14/UD1A.231105.004/11021471:user/release-keys",
                display = "UD1A.231105.004", incremental = "11021471",
                release = "14", sdkInt = 34, securityPatch = "2024-11-05"
            ),
            // ==================== Motorola ====================
            DeviceConfig(
                brand = "motorola", model = "XT2313-2", device = "fog", product = "fog",
                board = "taro", hardware = "qcom", manufacturer = "motorola",
                fingerprint = "motorola/fog/fog:14/UD1A.231105.004/11021471:user/release-keys",
                display = "UD1A.231105.004", incremental = "11021471",
                release = "14", sdkInt = 34, securityPatch = "2024-11-05"
            ),
            DeviceConfig(
                brand = "motorola", model = "XT2201-2", device = "dubai", product = "dubai",
                board = "taro", hardware = "qcom", manufacturer = "motorola",
                fingerprint = "motorola/dubai/dubai:13/TP1A.220624.014/SDS22.22-12-14:user/release-keys",
                display = "TP1A.220624.014", incremental = "SDS22.22-12-14",
                release = "13", sdkInt = 33, securityPatch = "2023-08-01"
            )
        )

        private const val CPU_CORES = 8
        private const val MEMORY_SIZE = 12884901888L

        // 2026-10-29：原来每次进程启动都 random()，导致设备身份不停漂移（详见 DeviceProfileStore）
        private val SELECTED_DEVICE by lazy {
            DEVICE_PROFILES[DeviceProfileStore.pick(DEVICE_PROFILES.size)]
        }
        private val DEVICE_SEED by lazy {
            (SELECTED_DEVICE.model.hashCode().toLong() shl 32) or
                    (android.os.Build.SERIAL.hashCode().toLong() and 0xFFFFFFFFL)
        }

        fun getRandomIMEI(): String = RandomizedDeviceId.generateIMEI(DEVICE_SEED)

        fun getRandomAndroidID(): String = RandomizedDeviceId.generateAndroidId(DEVICE_SEED)

        fun getRandomSerial(): String = RandomizedDeviceId.generateSerial(DEVICE_SEED)

        fun getRandomIMSI(): String = RandomizedDeviceId.generateIMSI(DEVICE_SEED)

        fun getDeviceBrand(): String = SELECTED_DEVICE.brand
        fun getDeviceModel(): String = SELECTED_DEVICE.model
        fun getDeviceDevice(): String = SELECTED_DEVICE.device
        fun getDeviceProduct(): String = SELECTED_DEVICE.product
        fun getDeviceBoard(): String = SELECTED_DEVICE.board
        fun getDeviceHardware(): String = SELECTED_DEVICE.hardware
        fun getDeviceManufacturer(): String = SELECTED_DEVICE.manufacturer
        fun getDeviceFingerprint(): String = SELECTED_DEVICE.fingerprint
        fun getDeviceDisplay(): String = SELECTED_DEVICE.display
        fun getDeviceIncremental(): String = SELECTED_DEVICE.incremental
        fun getDeviceRelease(): String = SELECTED_DEVICE.release
        fun getDeviceSdkInt(): Int = SELECTED_DEVICE.sdkInt
        fun getDeviceSecurityPatch(): String = SELECTED_DEVICE.securityPatch
    }

    private val deviceIMEI by lazy { getRandomIMEI() }

    /** App 自己的 ClassLoader。2026-10-28 LSPatch 实测：
     * 原来用 XposedHelpers.findClass(name, null) 找 com.alibaba.dingtalk.* 永远抛
     * ClassNotFoundError——null 走的是系统 classloader，看不到 App 的类。 */
    @Volatile
    private var appClassLoader: ClassLoader? = null



    /**
     * 分段隔离注入。
     *
     * 2026-10-28 实测教训：原来 10 个子 hook 共用一个 try，任一段抛出去
     * 后面的段就全不执行（当时 /proc/net/route|arp 文本替换、传感器、网卡 hook
     * 全被一段 ClassNotFound 带走，实测 arp 仍暴露 10.0.2.2 + QEMU MAC）。
     * 现在每段独立捕获 Throwable：坏一段不坏其余，并打成功/失败计数。
     */
    override fun hook(lpparam: XC_LoadPackage.LoadPackageParam) {
        HookUtils.log("$TAG: 开始隐藏模拟器特征")
        appClassLoader = lpparam.classLoader

        val steps = listOf<Pair<String, () -> Unit>>(
            "Build 属性" to ::hookBuildProperties,
            "SystemProperties" to ::hookSystemProperties,
            "模拟器检测方法" to ::hookEmulatorDetection,
            "文件检测(/proc)" to ::hookFileDetection,
            "传感器" to ::hookSensorDetection,
            "电话栈" to ::hookTelephonyDetection,
            "Android ID" to ::hookAndroidId,
            "Os 接口地址" to ::hookOsInterfaces,
            "硬件指纹" to ::hookHardwareDetection,
            "Settings" to ::hookSettingsDetection,
            "Native 属性" to ::hookNativeProperties,
            "网络接口" to { hookNetworkInterfaceDetection(lpparam) }
        )

        var ok = 0
        var bad = 0
        for ((name, step) in steps) {
            try {
                step()
                ok++
            } catch (e: Throwable) {
                bad++
                HookUtils.log("$TAG: 分段[$name] 失败: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        HookUtils.log("$TAG: 模拟器特征隐藏完成（分段成功 $ok / 失败 $bad）")

        // 2026-11-29：Build 可能在 steps 执行期间被 App 首次初始化，把字段覆盖回真值。
        // 全部步骤跑完后再写一次 ABI 字段，保证最终状态是假值。
        try { reapplyAbiFields() } catch (_: Throwable) {}

        // 再挂两个延迟重写：Build/ART 的初始化可能晚于 handleLoadPackage，
        // 等 App 真正跑起来后再写一遍（实测只写一次会被覆盖回去）。
        try {
            val handlerClass = XposedHelpers.findClass("android.os.Handler", null)
            val looperClass = XposedHelpers.findClass("android.os.Looper", null)
            val mainLooper = XposedHelpers.callStaticMethod(looperClass, "getMainLooper")
            val handler = XposedHelpers.newInstance(handlerClass, mainLooper)
            val task = object : Runnable {
                override fun run() {
                    try { reapplyAbiFields() } catch (_: Throwable) {}
                }
            }
            XposedHelpers.callMethod(handler, "postDelayed", task, 3000L)
            XposedHelpers.callMethod(handler, "postDelayed", task, 10000L)
        } catch (_: Throwable) {}
    }

    /** 再写一次 ABI 相关静态字段（幂等）。 */
    private fun reapplyAbiFields() {
        val abis = arrayOf("arm64-v8a", "armeabi-v7a", "armeabi")
        val targets = listOf(
            "SUPPORTED_ABIS" to abis,
            "SUPPORTED_32_BIT_ABIS" to arrayOf("armeabi-v7a", "armeabi"),
            "SUPPORTED_64_BIT_ABIS" to arrayOf("arm64-v8a")
        )
        for ((field, value) in targets) {
            try {
                val f = Build::class.java.getDeclaredField(field)
                f.isAccessible = true
                f.set(null, value)
            } catch (_: Throwable) {
                try {
                    XposedHelpers.setStaticObjectField(Build::class.java, field, value)
                } catch (_: Throwable) {}
            }
            // 2026-11-29 实测：LSPatch 下 SUPPORTED_ABIS 的**引用**换不掉（同修饰符的
            // 32/64 字段却能换），但数组内容可以就地改。这里把残留的 x86 元素覆盖掉。
            // 注意：必须用反射 get 取值，XposedHelpers.getStaticObjectField 对 final 字段会抛。
            try {
                val f2 = Build::class.java.getDeclaredField(field)
                f2.isAccessible = true
                val cur = f2.get(null)
                if (cur is Array<*>) {
                    for (i in cur.indices) {
                        try {
                            java.lang.reflect.Array.set(cur, i, value[i % value.size])
                        } catch (_: Throwable) {}
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun hookBuildProperties() {
        try {
            XposedHelpers.setStaticObjectField(Build::class.java, "BRAND", getDeviceBrand())
            XposedHelpers.setStaticObjectField(Build::class.java, "MODEL", getDeviceModel())
            XposedHelpers.setStaticObjectField(Build::class.java, "DEVICE", getDeviceDevice())
            XposedHelpers.setStaticObjectField(Build::class.java, "PRODUCT", getDeviceProduct())
            XposedHelpers.setStaticObjectField(Build::class.java, "BOARD", getDeviceBoard())
            XposedHelpers.setStaticObjectField(Build::class.java, "HARDWARE", getDeviceHardware())
            XposedHelpers.setStaticObjectField(Build::class.java, "MANUFACTURER", getDeviceManufacturer())
            XposedHelpers.setStaticObjectField(Build::class.java, "FINGERPRINT", getDeviceFingerprint())
            XposedHelpers.setStaticObjectField(Build::class.java, "DISPLAY", getDeviceDisplay())
            XposedHelpers.setStaticObjectField(Build::class.java, "TYPE", "user")
            XposedHelpers.setStaticObjectField(Build::class.java, "TAGS", "release-keys")
            XposedHelpers.setStaticObjectField(Build::class.java, "SERIAL", getRandomSerial())
            XposedHelpers.setStaticObjectField(Build::class.java, "HOST", "SRPXG000000")
            XposedHelpers.setStaticObjectField(Build::class.java, "USER", "dpi")
            XposedHelpers.setStaticObjectField(Build::class.java, "ID", getDeviceDisplay())
            XposedHelpers.setStaticObjectField(Build::class.java, "BOOTLOADER", "${getDeviceDevice()}-1.0-123456")
            XposedHelpers.setStaticObjectField(Build::class.java, "RADIO", getDeviceIncremental())

            val versionClass = Build.VERSION::class.java
            XposedHelpers.setStaticObjectField(versionClass, "RELEASE", getDeviceRelease())
            XposedHelpers.setStaticIntField(versionClass, "SDK_INT", getDeviceSdkInt())
            XposedHelpers.setStaticObjectField(versionClass, "INCREMENTAL", getDeviceIncremental())
            XposedHelpers.setStaticObjectField(versionClass, "RELEASE_OR_CODENAME", getDeviceRelease())
            XposedHelpers.setStaticObjectField(versionClass, "SECURITY_PATCH", getDeviceSecurityPatch())

            XposedHelpers.findAndHookMethod(
                Build::class.java, "getString", String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[0] as? String ?: return
                        param.result = when (key) {
                            "ro.product.brand" -> getDeviceBrand()
                            "ro.product.model" -> getDeviceModel()
                            "ro.product.device" -> getDeviceDevice()
                            "ro.product.board" -> getDeviceBoard()
                            "ro.product.name" -> getDeviceProduct()
                            "ro.hardware" -> getDeviceHardware()
                            "ro.build.fingerprint" -> getDeviceFingerprint()
                            "ro.serialno" -> getRandomSerial()
                            else -> param.result
                        }
                    }
                }
            )

            try {
                XposedHelpers.findAndHookMethod(
                    Build::class.java, "getSerial",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            param.result = getRandomSerial()
                        }
                    }
                )
            } catch (_: Throwable) {}

            // ===== 2026-11-29 补齐：ABI 数组 =====
            // MuMu 真值是 [arm64-v8a, armeabi-v7a, armeabi, x86_x64, x86]，
            // x86 系条目是硬破绽；与 ro.product.cpu.abi 一起换成纯 ARM 列表。
            // 注意：XposedHelpers.setStaticObjectField 对 SUPPORTED_ABIS 实测不生效
            //（32/64 两个同修饰符字段能写进去，唯独这个不行），改用反射直接写。
            try {
                val abis = arrayOf("arm64-v8a", "armeabi-v7a", "armeabi")
                for ((field, value) in listOf(
                    "SUPPORTED_ABIS" to abis,
                    "SUPPORTED_32_BIT_ABIS" to arrayOf("armeabi-v7a", "armeabi"),
                    "SUPPORTED_64_BIT_ABIS" to arrayOf("arm64-v8a")
                )) {
                    try {
                        val f = Build::class.java.getDeclaredField(field)
                        f.isAccessible = true
                        f.set(null, value)
                    } catch (_: Throwable) {
                        XposedHelpers.setStaticObjectField(Build::class.java, field, value)
                    }
                }
            } catch (e: Throwable) {
                HookUtils.logDebug("$TAG: SUPPORTED_ABIS 伪装失败: ${e.message}")
            }

            HookUtils.logDebug("$TAG: Build 属性已伪装")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: Build 属性伪装失败: ${e.message}")
        }
    }

    private fun hookSystemProperties() {
        try {
            val propsClass = XposedHelpers.findClass("android.os.SystemProperties", null)

            val propOverrides = mapOf(
                "ro.hardware" to getDeviceHardware(),
                "ro.boot.hardware" to getDeviceHardware(),
                "ro.product.model" to getDeviceModel(),
                "ro.product.device" to getDeviceDevice(),
                "ro.product.board" to getDeviceBoard(),
                "ro.product.brand" to getDeviceBrand(),
                "ro.product.name" to getDeviceProduct(),
                "ro.product.manufacturer" to getDeviceManufacturer(),
                "ro.build.fingerprint" to getDeviceFingerprint(),
                "ro.build.display.id" to getDeviceDisplay(),
                "ro.build.type" to "user",
                "ro.build.tags" to "release-keys",
                "ro.build.characteristics" to "default",
                "ro.boot.qemu" to "0",
                "ro.kernel.qemu" to "0",
                "ro.debuggable" to "0",
                "ro.secure" to "1",
                "ro.boot.verifiedbootstate" to "green",
                "ro.boot.flash.locked" to "1",
                "gsm.version.baseband" to getDeviceIncremental(),
                "ro.serialno" to getRandomSerial(),
                "ro.boot.serialno" to getRandomSerial(),
                "net.dns1" to "8.8.8.8",
                "net.dns2" to "8.8.4.4",
                "ro.setupwizard.mode" to "OPTIONAL",
                "qemu.sf.fake_camera" to "",
                "qemu.hw.mainkeys" to "",
                "init.svc.qemu-props" to "",

                // ===== 2026-11-29 补齐：模拟器指纹收口 =====
                // 虚拟化平台：真机该属性为空；MuMu 上是 "vbox"
                "ro.build.hv.platform" to "",
                // ARM 翻译层：只有模拟器才挂 native bridge
                "ro.dalvik.vm.native.bridge" to "",
                "ro.enable.native.bridge.exec" to "0",
                "ro.enable.native.bridge.exec64" to "0",
                // ABI：与 /proc/cpuinfo 的 ARMv8 对齐（MuMu 真值是 x86_64）
                "ro.product.cpu.abi" to "arm64-v8a",
                "ro.product.cpu.abilist" to "arm64-v8a,armeabi-v7a,armeabi",
                "ro.product.cpu.abilist32" to "armeabi-v7a,armeabi",
                "ro.product.cpu.abilist64" to "arm64-v8a",
                "ro.system.product.cpu.abilist" to "arm64-v8a,armeabi-v7a,armeabi",
                "ro.system.product.cpu.abilist32" to "armeabi-v7a,armeabi",
                "ro.system.product.cpu.abilist64" to "arm64-v8a",
                "ro.odm.product.cpu.abilist" to "arm64-v8a,armeabi-v7a,armeabi",
                "ro.odm.product.cpu.abilist32" to "armeabi-v7a,armeabi",
                "ro.odm.product.cpu.abilist64" to "arm64-v8a",
                "ro.vendor.product.cpu.abilist" to "arm64-v8a,armeabi-v7a,armeabi",
                "ro.vendor.product.cpu.abilist32" to "armeabi-v7a,armeabi",
                "ro.vendor.product.cpu.abilist64" to "arm64-v8a",
                // 版本/平台自洽：与 Build.* 的假值对齐，消除互相打架
                "ro.board.platform" to getDeviceBoard(),
                "ro.build.flavor" to "${getDeviceDevice()}-user",
                "ro.build.host" to "SRPXG000000",
                "ro.build.version.sdk" to getDeviceSdkInt().toString(),
                "ro.build.version.release" to getDeviceRelease(),
                "ro.build.version.security_patch" to getDeviceSecurityPatch(),
                "ro.build.version.incremental" to getDeviceIncremental()
            )

            XposedHelpers.findAndHookMethod(
                propsClass, "get", String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[0] as? String ?: return
                        propOverrides[key]?.let { param.result = it }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                propsClass, "get", String::class.java, String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[0] as? String ?: return
                        propOverrides[key]?.let { param.result = it }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                propsClass, "getInt", String::class.java, Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[0] as? String ?: return
                        when (key) {
                            "ro.kernel.qemu" -> param.result = 0
                            "ro.boot.qemu" -> param.result = 0
                            "ro.debuggable" -> param.result = 0
                            "ro.secure" -> param.result = 1
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                propsClass, "getBoolean", String::class.java, Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[0] as? String ?: return
                        when (key) {
                            "ro.kernel.qemu" -> param.result = false
                            "ro.boot.qemu" -> param.result = false
                            "ro.debuggable" -> param.result = false
                            "ro.secure" -> param.result = true
                        }
                    }
                }
            )

            HookUtils.logDebug("$TAG: SystemProperties 已 Hook")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: SystemProperties Hook 失败: ${e.message}")
        }
    }

    private fun hookEmulatorDetection() {
        try {
            try {
                XposedHelpers.setStaticBooleanField(Build::class.java, "IS_EMULATOR", false)
            } catch (_: Throwable) {}

            val emulatorChecks = listOf(
                "isEmulator" to false,
                "isSimulator" to false,
                "isVirtual" to false,
                "isRunningInEmulator" to false,
                "isTest" to false
            )

            val detectionClasses = listOf(
                "com.alibaba.dingtalk.util.DeviceUtils",
                "com.alibaba.dingtalk.runtimebase.DeviceInfo",
                "com.alibaba.security.util.DeviceDetector",
                "com.alibaba.wireless.security.util.DeviceUtils"
            )

            for (className in detectionClasses) {
                try {
                    val clazz = XposedHelpers.findClass(className, appClassLoader)
                    for ((methodName, _) in emulatorChecks) {
                        try {
                            XposedHelpers.findAndHookMethod(
                                clazz, methodName,
                                object : XC_MethodHook() {
                                    override fun afterHookedMethod(param: MethodHookParam) {
                                        param.result = false
                                    }
                                }
                            )
                        } catch (_: Throwable) {}
                    }
                } catch (_: Throwable) {}
            }

            // 2026-10-29：删掉 System.getProperty 的钩子。实测它在 LSPatch 下会自递归
            // （hook 体里读 SharedPreferences -> Android 内部又调 System.getProperty），
            // 直接 StackOverflowError；而且 java.lang.System 是 boot 类，invokeOriginal 路径
            // 本身也会绕回钩子。同样语义改由下面的 SystemProperties.get 钩子覆盖。
HookUtils.logDebug("$TAG: 模拟器检测方法已 Hook")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: 模拟器检测 Hook 失败: ${e.message}")
        }
    }

    /**
     * Hook Settings.Secure.getString(cr, "android_id")
     *
     * android_id 是最常被风控采集的稳定设备标识之一，原来完全没管：
     * MuMu 上它是固定值，与随机出来的机型/IMEI 对不上，属于"一眼假"的破绽。
     * 这里用与 IMEI 同一颗种子派生，保证同档位下自洽。
     */
    private fun hookAndroidId() {
        val secureClass = try {
            XposedHelpers.findClass("android.provider.Settings\$Secure", null)
        } catch (_: Throwable) {
            return
        }
        XposedHelpers.findAndHookMethod(
            secureClass, "getString",
            android.content.ContentResolver::class.java, String::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val key = param.args[1] as? String ?: return
                    if (key != "android_id") return
                    param.result = getRandomAndroidID()
                }
            }
        )
        HookUtils.logDebug("$TAG: Android ID Hook 完成")
    }

    /**
     * Hook android.system.Os.getifaddrs() / getsockname()
     *
     * 2026-10-29 实测缺口：WifiInfo / NetworkInterface / LinkProperties / arp / route
     * 都改完了，但 android.system.Os.getifaddrs() 仍返回内核真值 10.0.2.15 ——
     * 同一个进程里两套答案互相矛盾，本身就是风控信号（全仓 grep Os/libcore 零命中）。
     * 这里补 Java 可达的最后一层。
     *
     * 诚实边界：纯 native 代码（如 libsgmain 里直接调 libc getifaddrs/getsockname）
     * 不经过 android.system.Os，要靠 NDK 内联 hook（bytehook/xhook）才能盖，本模块尚未引入。
     *
     * 全程反射：字段或构造签名不存在时静默跳过，不会因 ROM 差异让整段失败。
     */
    private fun hookOsInterfaces() {
        val osClass = try {
            XposedHelpers.findClass("android.system.Os", null)
        } catch (_: Throwable) {
            return
        }
        val fakeAddr = try {
            java.net.InetAddress.getByName(Constants.FAKE_IP_HOST).address
        } catch (_: Throwable) {
            null
        } ?: return

        // 2026-10-30 实测：Android 12 的 android.system.Os **没有 getifaddrs()**
        // （Frida 直接调用报 "not a function"；findAndHookMethod 也是空转）。
        // 这里先判存在性，不存在就明确记一条，别再假装覆盖了。
        val hasIfaddrs = try {
            osClass.getDeclaredMethod("getifaddrs"); true
        } catch (_: Throwable) {
            false
        }
        val hasSockname = try {
            osClass.getDeclaredMethod("getsockname", java.io.FileDescriptor::class.java); true
        } catch (_: Throwable) {
            false
        }
        if (!hasIfaddrs && !hasSockname) {
            HookUtils.logDebug("$TAG: android.system.Os 无 getifaddrs/getsockname（本 ROM 实测），跳过；native 层需 NDK 内联 hook")
            return
        }

        // getifaddrs() -> StructIfaddr[]
        try {
            XposedHelpers.findAndHookMethod(osClass, "getifaddrs",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val arr = param.result ?: return
                            val len = java.lang.reflect.Array.getLength(arr)
                            val cls = arr.javaClass.componentType
                            val ctor = cls.getDeclaredConstructor(
                                String::class.java,
                                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                                ByteArray::class.java, ByteArray::class.java, ByteArray::class.java
                            ).apply { isAccessible = true }
                            var changed = 0
                            for (i in 0 until len) {
                                val item = java.lang.reflect.Array.get(arr, i) ?: continue
                                val addr = try {
                                    XposedHelpers.getObjectField(item, "ifa_addr") as? ByteArray
                                } catch (_: Throwable) {
                                    null
                                }
                                if (addr == null || addr.size != 4) continue
                                // 只动模拟器 NAT 段（10.0.2.x），其它地址原样保留
                                if (!(addr[0] == 10.toByte() && addr[1] == 0.toByte() && addr[2] == 2.toByte())) continue
                                val name = try { XposedHelpers.getObjectField(item, "ifa_name") as? String } catch (_: Throwable) { null }
                                val flags = try { XposedHelpers.getIntField(item, "ifa_flags") } catch (_: Throwable) { 0 }
                                val index = try { XposedHelpers.getIntField(item, "ifa_index") } catch (_: Throwable) { 0 }
                                val mask = try { XposedHelpers.getObjectField(item, "ifa_netmask") as? ByteArray } catch (_: Throwable) { null }
                                val dst = try { XposedHelpers.getObjectField(item, "ifa_dstaddr") as? ByteArray } catch (_: Throwable) { null }
                                try {
                                    java.lang.reflect.Array.set(
                                        arr, i,
                                        ctor.newInstance(name ?: "wlan0", flags, index, fakeAddr, mask, dst)
                                    )
                                    changed++
                                } catch (_: Throwable) {
                                }
                            }
                            if (changed > 0) HookUtils.logDebug("$TAG: Os.getifaddrs 已替换 $changed 个地址")
                        } catch (_: Throwable) {
                        }
                    }
                })
        } catch (_: Throwable) {
        }

        // getsockname(FileDescriptor) -> StructSockaddr（不同版本字段名不一，逐个试探）
        try {
            XposedHelpers.findAndHookMethod(osClass, "getsockname", java.io.FileDescriptor::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val sa = param.result ?: return
                        val host = Constants.FAKE_IP_HOST
                        for (fieldName in arrayOf("sin_addr", "sin6_addr")) {
                            try {
                                val cur = XposedHelpers.getObjectField(sa, fieldName) as? String
                                if (cur != null && cur.startsWith("10.0.2.")) {
                                    XposedHelpers.setObjectField(sa, fieldName, host)
                                    HookUtils.logDebug("$TAG: Os.getsockname 已替换 $fieldName")
                                    break
                                }
                            } catch (_: Throwable) {
                            }
                        }
                        // 有些版本地址藏在 byte[] 字段里
                        try {
                            val b = XposedHelpers.getObjectField(sa, "addr") as? ByteArray
                            if (b != null && b.size == 4 && b[0] == 10.toByte()) {
                                System.arraycopy(fakeAddr, 0, b, 0, 4)
                            }
                        } catch (_: Throwable) {
                        }
                    }
                })
        } catch (_: Throwable) {
        }
        HookUtils.logDebug("$TAG: android.system.Os 接口地址 Hook 完成")
    }

    private fun hookFileDetection() {
        try {
            XposedHelpers.findAndHookMethod(
                File::class.java, "exists",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (param.result == true) {
                            val file = param.thisObject as File
                            val path = file.absolutePath
                            if (path in Constants.EMULATOR_FILES) {
                                param.result = false
                                return
                            }
                        }
                    }
                }
            )

            // 2026-11-29：exists() 之外再堵一层 —— 有检测直接 new FileInputStream(path)，
            // 不看 exists()。真机上这些路径会抛 FileNotFoundException，这里保持同样行为。
            try {
                XposedHelpers.findAndHookConstructor(
                    java.io.FileInputStream::class.java, String::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val p = param.args[0] as? String ?: return
                            if (p.startsWith("/sys/devices/virtual/dmi")) {
                                param.throwable = java.io.FileNotFoundException(p)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}
            try {
                XposedHelpers.findAndHookConstructor(
                    java.io.FileInputStream::class.java, File::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val f = param.args[0] as? File ?: return
                            if (f.absolutePath.startsWith("/sys/devices/virtual/dmi")) {
                                param.throwable = java.io.FileNotFoundException(f.absolutePath)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            // 2026-11-29：File.exists 在 LSPatch 下实测拦不住（可能是 boot 镜像内联），
            // 往下压一层到 android.system.Os.access —— File.exists() 最终就调它。
            try {
                val osClass = XposedHelpers.findClass("android.system.Os", null)
                XposedHelpers.findAndHookMethod(
                    osClass, "access", String::class.java, Int::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val p = param.args[0] as? String ?: return
                            if (p.startsWith("/sys/devices/virtual/dmi")) {
                                param.result = -1
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            // 2026-11-29：只拦 exists() 不够 —— 枚举父目录时 "dmi" 仍会出现在列表里。
            // 真机 /sys/devices/virtual 下没有 dmi，这里同步摘掉。
            try {
                XposedHelpers.findAndHookMethod(
                    File::class.java, "list",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val names = param.result as? Array<*> ?: return
                            val file = param.thisObject as File
                            if (file.absolutePath == "/sys/devices/virtual") {
                                param.result = names.filterNotNull()
                                    .filter { it.toString() != "dmi" }
                                    .toTypedArray()
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            val fisClass = java.io.FileInputStream::class.java
            // 两个重载都要挂：Scanner/StreamDecoder 走的是 read(byte[],int,int)，
            // 只挂 read(byte[]) 时 /proc/net/* 的替换根本不会触发（2026-10-29 实测 arp/route 仍是原值）
            val procPaths = setOf(
                "/proc/cpuinfo", "/proc/version",
                "/proc/net/route", "/proc/net/arp", "/proc/net/tcp", "/proc/net/udp"
            )

            fun scrub(path: String?, buffer: ByteArray?, count: Int): Int {
                if (path == null || buffer == null || count <= 0) return count
                val content = String(buffer, 0, count)
                val fake = if (path == "/proc/cpuinfo") {
                    if (!(content.contains("goldfish") || content.contains("ranchu") ||
                            content.contains("GenuineIntel") || content.contains("x86_64"))) return count
                    content.replace("goldfish", "armv8").replace("ranchu", "armv8")
                        .replace("x86_64", "aarch64").replace("GenuineIntel", "ARM")
                } else {
                    val scrubbed = com.dingtalk.helper.xposed.data.FakeDataProvider.scrubProcNetText(content)
                    if (scrubbed == content) return count
                    scrubbed
                }
                val fakeBytes = fake.toByteArray()
                val n = minOf(fakeBytes.size, buffer.size)
                System.arraycopy(fakeBytes, 0, buffer, 0, n)
                return n
            }

            fun fisPathOf(self: Any): String? = try {
                val f = fisClass.getDeclaredField("path")
                f.isAccessible = true
                f.get(self) as? String
            } catch (_: Throwable) {
                null
            }

            try {
                XposedHelpers.findAndHookMethod(
                    fisClass, "read", ByteArray::class.java,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            try {
                                val path = fisPathOf(param.thisObject!!) ?: return
                                if (path !in procPaths) return
                                val cnt = param.result as? Int ?: return
                                param.result = scrub(path, param.args[0] as? ByteArray, cnt)
                            } catch (_: Throwable) {}
                        }
                    }
                )
            } catch (_: Throwable) {}

            try {
                XposedHelpers.findAndHookMethod(
                    fisClass, "read",
                    ByteArray::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            try {
                                val path = fisPathOf(param.thisObject!!) ?: return
                                if (path !in procPaths) return
                                val cnt = param.result as? Int ?: return
                                if (cnt <= 0) return
                                val buffer = param.args[0] as? ByteArray ?: return
                                // 只在「从 0 开始读」时改写：带 offset 的分片读会错位
                                if ((param.args[1] as? Int) != 0) return
                                val written = scrub(path, buffer, minOf(cnt, buffer.size))
                                if (written != cnt) {
                                    param.result = maxOf(written, cnt)
                                }
                            } catch (_: Throwable) {}
                        }
                    }
                )
            } catch (_: Throwable) {}

            HookUtils.logDebug("$TAG: 文件检测已 Hook")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: 文件检测 Hook 失败: ${e.message}")
        }
    }

    private fun hookSensorDetection() {
        try {
            XposedHelpers.findAndHookMethod(
                SensorManager::class.java, "getSensorList", Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        @Suppress("UNCHECKED_CAST")
                        val sensors = param.result as? List<Any> ?: return
                        val filtered = sensors.filter { sensor ->
                            val name = XposedHelpers.callMethod(sensor, "getName") as? String ?: ""
                            val vendor = XposedHelpers.callMethod(sensor, "getVendor") as? String ?: ""
                            val nameLower = name.lowercase()
                            val vendorLower = vendor.lowercase()
                            !EMULATOR_SENSOR_KEYWORDS.any { keyword ->
                                nameLower.contains(keyword) || vendorLower.contains(keyword)
                            }
                        }
                        param.result = filtered
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                SensorManager::class.java, "getDefaultSensor", Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val sensor = param.result ?: return
                        val name = XposedHelpers.callMethod(sensor, "getName") as? String ?: ""
                        val vendor = XposedHelpers.callMethod(sensor, "getVendor") as? String ?: ""
                        val nameLower = name.lowercase()
                        val vendorLower = vendor.lowercase()
                        if (EMULATOR_SENSOR_KEYWORDS.any { keyword ->
                                nameLower.contains(keyword) || vendorLower.contains(keyword)
                            }) {
                            param.result = null
                        }
                    }
                }
            )

            try {
                XposedHelpers.findAndHookMethod(
                    SensorManager::class.java, "getDefaultSensor",
                    Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val sensor = param.result ?: return
                            val name = XposedHelpers.callMethod(sensor, "getName") as? String ?: ""
                            val vendor = XposedHelpers.callMethod(sensor, "getVendor") as? String ?: ""
                            val nameLower = name.lowercase()
                            val vendorLower = vendor.lowercase()
                            if (EMULATOR_SENSOR_KEYWORDS.any { keyword ->
                                    nameLower.contains(keyword) || vendorLower.contains(keyword)
                                }) {
                                param.result = null
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            HookUtils.logDebug("$TAG: 传感器检测已 Hook")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: 传感器检测 Hook 失败: ${e.message}")
        }
    }

    private fun hookTelephonyDetection() {
        try {
            val tmClass = android.telephony.TelephonyManager::class.java

            val imeiMethods = listOf(
                "getDeviceId", "getImei", "getMeid"
            )
            for (method in imeiMethods) {
                try {
                    XposedHelpers.findAndHookMethod(
                        tmClass, method,
                        object : XC_MethodHook() {
                            override fun afterHookedMethod(param: MethodHookParam) {
                                param.result = deviceIMEI
                            }
                        }
                    )
                    try {
                        XposedHelpers.findAndHookMethod(
                            tmClass, method, Int::class.javaPrimitiveType,
                            object : XC_MethodHook() {
                                override fun afterHookedMethod(param: MethodHookParam) {
                                    param.result = deviceIMEI
                                }
                            }
                        )
                    } catch (_: Throwable) {}
                } catch (_: Throwable) {}
            }

            try {
                XposedHelpers.findAndHookMethod(
                    tmClass, "getSubscriberId",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            param.result = getRandomIMSI()
                        }
                    }
                )
            } catch (_: Throwable) {}

            try {
                XposedHelpers.findAndHookMethod(
                    tmClass, "getSimSerialNumber",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            param.result = "8986012345678901234"
                        }
                    }
                )
            } catch (_: Throwable) {}

            try {
                XposedHelpers.findAndHookMethod(
                    tmClass, "getLine1Number",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            param.result = "13812345678"
                        }
                    }
                )
            } catch (_: Throwable) {}

            val operatorInfo = getOperatorInfoForLocation()
            val operatorOverrides = mapOf(
                "getNetworkOperator" to operatorInfo.networkOperator,
                "getNetworkOperatorName" to operatorInfo.networkOperatorName,
                "getSimOperator" to operatorInfo.simOperator,
                "getSimOperatorName" to operatorInfo.simOperatorName,
                "getNetworkCountryIso" to operatorInfo.networkCountryIso,
                "getSimCountryIso" to operatorInfo.simCountryIso
            )
            for ((method, value) in operatorOverrides) {
                try {
                    XposedHelpers.findAndHookMethod(
                        tmClass, method,
                        object : XC_MethodHook() {
                            override fun afterHookedMethod(param: MethodHookParam) {
                                param.result = value
                            }
                        }
                    )
                } catch (_: Throwable) {}
            }

            try {
                XposedHelpers.findAndHookMethod(
                    tmClass, "getPhoneType",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            param.result = android.telephony.TelephonyManager.PHONE_TYPE_GSM
                        }
                    }
                )
            } catch (_: Throwable) {}

            try {
                XposedHelpers.findAndHookMethod(
                    tmClass, "getNetworkType",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            param.result = android.telephony.TelephonyManager.NETWORK_TYPE_LTE
                        }
                    }
                )
            } catch (_: Throwable) {}

            HookUtils.logDebug("$TAG: 电话状态检测已 Hook")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: 电话状态检测 Hook 失败: ${e.message}")
        }
    }

    private fun hookHardwareDetection() {
        try {
            XposedHelpers.findAndHookMethod(
                Runtime::class.java, "availableProcessors",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        param.result = CPU_CORES
                    }
                }
            )

            try {
                val amClass = android.app.ActivityManager::class.java
                val miClass = android.app.ActivityManager.MemoryInfo::class.java

                XposedHelpers.findAndHookMethod(
                    amClass, "getMemoryInfo", miClass,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val mi = param.args[0]
                            XposedHelpers.setLongField(mi, "totalMem", MEMORY_SIZE)
                        }
                    }
                )
            } catch (_: Throwable) {}

            HookUtils.logDebug("$TAG: 硬件检测已 Hook")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: 硬件检测 Hook 失败: ${e.message}")
        }
    }

    private fun hookSettingsDetection() {
        try {
            val settingsSecureClass = android.provider.Settings.Secure::class.java
            val settingsGlobalClass = android.provider.Settings.Global::class.java

            XposedHelpers.findAndHookMethod(
                settingsSecureClass, "getString",
                android.content.ContentResolver::class.java, String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[1] as? String ?: return
                        when (key) {
                            "android_id" -> {
                                param.result = generateAndroidId()
                            }
                            "mock_location" -> {
                                param.result = "0"
                            }
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                settingsSecureClass, "getInt",
                android.content.ContentResolver::class.java, String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[1] as? String ?: return
                        when (key) {
                            "mock_location" -> param.result = 0
                            "development_settings_enabled" -> param.result = 0
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                settingsGlobalClass, "getString",
                android.content.ContentResolver::class.java, String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[1] as? String ?: return
                        when (key) {
                            "development_settings_enabled" -> param.result = "0"
                            "adb_enabled" -> param.result = "0"
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                settingsGlobalClass, "getInt",
                android.content.ContentResolver::class.java, String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val key = param.args[1] as? String ?: return
                        when (key) {
                            "development_settings_enabled" -> param.result = 0
                            "adb_enabled" -> param.result = 0
                        }
                    }
                }
            )

            HookUtils.logDebug("$TAG: Settings 检测已 Hook")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: Settings 检测 Hook 失败: ${e.message}")
        }
    }

    private fun hookNativeProperties() {
        try {
            HookUtils.logDebug("$TAG: Native 属性读取已处理 (通过 SystemProperties Hook)")
        } catch (e: Throwable) {
            HookUtils.log("$TAG: Native 属性读取处理失败: ${e.message}")
        }
    }

    private fun generateAndroidId(): String = getRandomAndroidID()

    private data class OperatorInfo(
        val networkOperator: String,
        val networkOperatorName: String,
        val simOperator: String,
        val simOperatorName: String,
        val networkCountryIso: String,
        val simCountryIso: String
    )

    private fun getOperatorInfoForLocation(): OperatorInfo {
        return try {
            val lat = com.dingtalk.helper.utils.ConfigManager.getLatitude()
            val lon = com.dingtalk.helper.utils.ConfigManager.getLongitude()

            when {
                lat in 18.0..54.0 && lon in 73.0..135.0 -> OperatorInfo(
                    networkOperator = "46000",
                    networkOperatorName = "中国移动",
                    simOperator = "46000",
                    simOperatorName = "中国移动",
                    networkCountryIso = "cn",
                    simCountryIso = "cn"
                )
                lat in 24.0..49.0 && lon in -125.0..-66.0 -> OperatorInfo(
                    networkOperator = "310260",
                    networkOperatorName = "T-Mobile",
                    simOperator = "310260",
                    simOperatorName = "T-Mobile",
                    networkCountryIso = "us",
                    simCountryIso = "us"
                )
                else -> OperatorInfo(
                    networkOperator = "46000",
                    networkOperatorName = "中国移动",
                    simOperator = "46000",
                    simOperatorName = "中国移动",
                    networkCountryIso = "cn",
                    simCountryIso = "cn"
                )
            }
        } catch (_: Throwable) {
            OperatorInfo(
                networkOperator = "46000",
                networkOperatorName = "中国移动",
                simOperator = "46000",
                simOperatorName = "中国移动",
                networkCountryIso = "cn",
                simCountryIso = "cn"
            )
        }
    }

    /**
     * Hook NetworkInterface.getNetworkInterfaces()
     * 模拟器通常有 eth0, sit0, tun0, tap0 等特征网卡
     * 真实设备通常只有 wlan0, rmnet0 等
     */
    private fun hookNetworkInterfaceDetection(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            val niClass = java.net.NetworkInterface::class.java

            // 模拟器特征网卡名称
            val emulatorInterfacePrefixes = setOf(
                "eth", "sit", "tun", "tap", "vbox", "virbr",
                "docker", "br-", "veth"
            )

            // Hook getNetworkInterfaces()
            XposedHelpers.findAndHookMethod(
                niClass, "getNetworkInterfaces",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (param.hasThrowable()) return
                        val interfaces = param.result as? java.util.Enumeration<*> ?: return

                        val filteredInterfaces = mutableListOf<java.net.NetworkInterface>()
                        while (interfaces.hasMoreElements()) {
                            val ni = interfaces.nextElement() as? java.net.NetworkInterface ?: continue
                            val name = ni.name.lowercase()

                            // 过滤模拟器特征网卡
                            val isEmulatorInterface = emulatorInterfacePrefixes.any { name.startsWith(it) }
                            if (!isEmulatorInterface) {
                                filteredInterfaces.add(ni)
                            }
                        }

                        // 返回过滤后的枚举
                        param.result = java.util.Collections.enumeration(filteredInterfaces)
                    }
                }
            )

            // Hook NetworkInterface.getName() - 备份
            XposedHelpers.findAndHookMethod(
                niClass, "getName",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val name = param.result as? String ?: return
                        val nameLower = name.lowercase()

                        // 如果是模拟器特征网卡，返回 "wlan0"
                        if (emulatorInterfacePrefixes.any { nameLower.startsWith(it) }) {
                            param.result = "wlan0"
                        }
                    }
                }
            )

            // Hook NetworkInterface.getDisplayName() - 备份
            XposedHelpers.findAndHookMethod(
                niClass, "getDisplayName",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val name = param.result as? String ?: return
                        val nameLower = name.lowercase()

                        if (emulatorInterfacePrefixes.any { nameLower.startsWith(it) }) {
                            param.result = "wlan0"
                        }
                    }
                }
            )

            HookUtils.logDebug("$TAG: NetworkInterface 检测已 Hook")
        } catch (e: Throwable) {
            HookUtils.logDebug("$TAG: NetworkInterface Hook 失败: ${e.message}")
        }
    }
}
