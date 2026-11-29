# 钉钉虚拟定位助手

一个基于 LSPosed 框架的钉钉虚拟定位 Xposed 模块。

## 功能特性

### 1. GPS 位置伪造
- 自定义经纬度坐标
- 自定义海拔高度
- 隐藏模拟位置标记
- 阻止 GNSS 状态回调

### 2. WiFi 信息伪造
- 自定义 WiFi SSID
- 自定义 WiFi BSSID (MAC地址)
- 伪造 WiFi 扫描结果

### 3. 基站信息伪造
- 自定义 Cell ID
- 自定义 LAC (位置区码)
- 自定义 MCC/MNC
- 支持 GSM/LTE 基站

### 4. 风控数据拦截
- 拦截安全 SDK 组件（`SecurityGuardManager` 代理层，5 个组件 getter）
- 篡改风控上报数据（`getSecurityBodyDataEx` / `enterRiskScene`）
- 拦截模拟器检测（`ISimulatorDetectComponent.isSimulator()` 返回 false）

> **实测边界（钉钉 9.0.1.3）**：原写的"拦截 lbswua / ddsec 数据上报"在 9.0.1.3 上**已失效**——
> 这两个包在 dex 里 0 次命中，实现类不存在。现在走 `com.alibaba.wireless.security.open.*`
> 组件接口 + `SecurityGuardManager` getter 代理。详见 [TESTING.md](TESTING.md) 第五节。

### 5. 环境隐藏
- 隐藏 ROOT 环境 (su 文件、Magisk)
- 隐藏 Xposed/LSPosed 框架
- 隐藏开发者选项
- 隐藏分身应用检测

## 环境要求

- Android 9.0+ (API 28+)
- 二选一：
  - **A. 真机 / 云手机**：Magisk 24.0+ 已 ROOT + LSPosed (Zygisk 版) —— 功能最完整，可管理作用域
  - **B. 模拟器（如 MuMu 12）**：**装不了 LSPosed**，改用 LSPatch 便携模式（见下）

> **为什么模拟器装不了 LSPosed**：MuMu 用 houdini 做 ARM 翻译，占用了
> `ro.dalvik.vm.native.bridge`（值为 `libnb.so`）。Riru/Zygisk 唯一的工作机制就是占同一个属性，
> 两者互斥；而钉钉只带 `lib/armeabi` 库，关掉翻译层钉钉直接起不来。
> 另外 MuMu 没有可 patch 的 boot/ramdisk，Magisk 常规路线也不成立。
> 这是硬冲突，不是配置问题。

## 安装步骤

### 路线 A：真机 / 云手机（Magisk + LSPosed）

1. **装 Magisk**：用 Magisk App 修补本机 boot.img，`fastboot flash boot` 刷入
2. **装 LSPosed**：Magisk → 模块 → 从本地安装 `LSPosed-zygisk.zip` → 重启
3. **构建模块**

   ```bash
   ./gradlew assembleRelease
   adb install app/build/outputs/apk/release/app-release.apk
   ```

4. **启用**：打开 LSPosed 管理器 → 模块 → 勾选「钉钉助手」→ 作用域选「钉钉」→ 重启钉钉

### 路线 B：模拟器（LSPatch 便携模式）

LSPatch 把 LSPosed 的 LSPLoader/lsplant **直接打进目标 APK**，在应用自己进程内完成 hook，
不注入 zygote、不碰 native bridge，所以 houdini 那个冲突它完全绕开。

```bash
# 1) 编译模块
./gradlew assembleDebug

# 2) 打补丁（-l 1 = pm 级签名绕过，必须开；否则钉钉校验签名失败起不来）
java -Xmx3g -Djava.io.tmpdir=<可写临时目录> \
     -jar jar-v0.6-398-release.jar \
     -m app-debug.apk -l 1 -o out 原版钉钉.apk

# 3) 卸载原钉钉（签名变了，不能覆盖装）
adb uninstall com.alibaba.android.rimet
adb install out/rimet-lspatched.apk

# 4) 下发配置（内嵌模式没有模块 UI，配置走文件）
#    配置写到 /data/data/com.alibaba.android.rimet/files/DTH.json
#    注意每次重装 uid 会变，chown 要用新的
```

三个必须注意的细节：

- **`-Djava.io.tmpdir` 必须指到可写目录**：apkzlib 建临时目录，默认 `%TEMP%` 在受限环境下会
  `AccessDeniedException` 直接崩
- **`-l 1` 必须开**：钉钉自己校验签名，重签后不绕过会死在启动
- **`pm install` 后进程不一定换新**：要么 `am force-stop` 重启再验，要么先比对
  `dumpsys package … lastUpdateTime`

一条命令做完（装机 + 授权 + 下发配置 + 10 项断言）：

```bash
python scripts/dth_deploy.py
```

### 构建 release 包（需要自己的签名）

`app/build.gradle.kts` 从环境变量读签名配置；不设就走 debug 证书（能装但不适合分发）。

```bash
# 1) 生成 keystore（只做一次，务必自己保管好，丢了就无法覆盖升级）
keytool -genkeypair -v -keystore my-release.jks -alias dingtalkhelper \
        -keyalg RSA -keysize 2048 -validity 10000

# 2) 设环境变量后构建
export KEYSTORE_FILE=/abs/path/my-release.jks
export KEYSTORE_PASSWORD=***
export KEY_ALIAS=dingtalkhelper
export KEY_PASSWORD=***
./gradlew assembleRelease
```

产物在 `app/build/outputs/apk/release/app-release.apk`，可用
`apksigner verify --print-certs` 确认签名者 DN 不是 `CN=Android Debug`。

> `*.jks` / `*.keystore` 已在 `.gitignore` 里，别把密钥提交进仓库。

## 使用说明

### 配置虚拟位置

1. 打开"钉钉助手"应用
2. 启用模块
3. 启用"虚拟位置"
4. 输入目标经纬度坐标
5. 点击保存
6. 重启钉钉

### 获取目标坐标

可以使用以下方式获取目标位置的经纬度：

1. **Google Maps**
   - 打开 https://maps.google.com
   - 右键点击目标位置
   - 查看坐标信息

2. **高德地图**
   - 打开 https://www.amap.com
   - 右键点击目标位置
   - 查看坐标信息

3. **坐标拾取器**
   - https://lbs.amap.com/tools/picker

### 配置 WiFi 信息（推荐）

为了提高隐蔽性，建议同时配置目标位置的 WiFi 信息：

1. 在目标位置获取 WiFi 信息
   - SSID: WiFi 名称
   - BSSID: WiFi MAC 地址

2. 在模块中配置 WiFi 信息
3. 启用 WiFi 伪造

### 配置基站信息（可选）

如果需要更高的隐蔽性，可以配置基站信息：

1. 在目标位置获取基站信息
   - Cell ID
   - LAC
   - MCC/MNC

2. 在模块中配置基站信息
3. 启用基站伪造

## 注意事项

### 风险提示

1. **技术风险**
   - 钉钉可能更新检测机制
   - WiFi/基站/GPS 不一致可能被标记
   - 虚拟定位软件可能泄露隐私

2. **职业风险**
   - 虚拟定位打卡可能被视为考勤欺诈
   - 严重者可能被解除劳动合同

3. **法律风险**
   - 制作/销售虚拟定位工具可能触犯法律
   - 《刑法》第 285 条、第 286 条

### 使用建议

1. **保守使用**
   - 不要频繁使用
   - 不要在重要场合使用

2. **保持一致性**
   - GPS、WiFi、基站信息保持一致
   - 避免"矛盾打卡"

3. **及时更新**
   - 关注钉钉更新
   - 及时更新模块

## 开发说明

### 项目结构

```
DingTalkHelper/
├── app/
│   └── src/main/
│       ├── java/com/dingtalk/helper/
│       │   ├── ui/                    # 界面
│       │   │   └── MainActivity.kt
│       │   ├── utils/                 # 工具类
│       │   │   └── ConfigManager.kt
│       │   └── xposed/               # Xposed 模块
│       │       ├── HookEntry.kt      # 模块入口
│       │       └── hooks/            # Hook 实现
│       │           ├── LocationHooks.kt    # GPS 伪造
│       │           ├── WifiHooks.kt        # WiFi 伪造
│       │           ├── CellHooks.kt        # 基站伪造
│       │           ├── SensorHooks.kt      # 传感器伪造
│       │           ├── RiskControlHooks.kt # 风控拦截
│       │           └── EnvironmentHooks.kt # 环境隐藏
│       ├── res/                       # 资源文件
│       └── AndroidManifest.xml
├── build.gradle.kts
└── README.md
```

### 核心类说明

1. **HookEntry.kt**
   - 模块入口
   - 加载所有 Hook 处理器
   - 初始化模块上下文

2. **LocationHooks.kt**
   - Hook LocationManagerService
   - 伪造 GPS 坐标
   - 隐藏模拟位置标记

3. **RiskControlHooks.kt**
   - 经 SecurityGuardManager getter 代理拦截安全 SDK 组件
   - 篡改风控上报数据
   - 拦截模拟器检测

4. **EnvironmentHooks.kt**
   - 隐藏 ROOT 环境
   - 隐藏 Xposed 框架
   - 隐藏开发者选项

### 添加新功能

1. 创建新的 Hook 类
2. 实现 HookEntry.HookHandler 接口
3. 在 HookEntry 中注册

```kotlin
class NewFeatureHooks : HookEntry.HookHandler {
    override fun hook(lpparam: XC_LoadPackage.LoadPackageParam) {
        // 实现 Hook 逻辑
    }
}
```

## 参考项目

- [FuckLocation](https://github.com/Mikotwa/FuckLocation)
- [XposedFakeLocation](https://github.com/noobexon1/XposedFakeLocation)
- [Portal](https://github.com/ella8192/Portal)

## 免责声明

本项目仅供学习和研究使用，不承担任何因使用本项目产生的法律责任。

## 许可证

MIT License