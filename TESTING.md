# DingTalkHelper 实测报告（v1.1.0 @ 钉钉 9.0.1.3）

日期：2026-10-25/26。工具链：JDK 17.0.20 + Gradle 8.2 + AGP 8.2.2 + compileSdk 34。
验证环境：MuMu 模拟器 12（Android 12 / API 32 / x86_64，houdini 跑 armeabi），root + SELinux Permissive。
**钉钉未登录**，全部验证在登录页状态下完成。

## 一、构建

- `assembleDebug` / `assembleRelease` 均 BUILD SUCCESSFUL，零错误。
- release 经 R8 后 2.95 MB，`HookEntry` + 19 个 hook 类全部保留；`assets/xposed_init` 与 4 项 xposed meta 完整。
- ⚠️ release 默认落 **debug 证书**（未设 `KEYSTORE_FILE`）。分发前必须配 keystore。

## 二、单元测试：`testDebugUnitTest`，13 用例全绿

```powershell
./gradlew testDebugUnitTest
```

修复的 bug（本仓库历史问题）：`ClassFinder` 的包名模式写的是 glob
（`"com.alibaba.*security*"`，22 处），实现却用字面量 `String.startsWith()` 比较，
动态类查找**永远返回空**，每次都静默回退到 `@Deprecated` 硬编码类名。
现改为 `matchesPackagePattern()` 支持 `*`，含回归测试。
反向验证：把 `ClassFinder` 退回 HEAD 旧实现后重跑，**13/13 全红**
（旧实现里根本没有 `matchesPackagePattern` 这个方法，反射调用直接抛
`NoSuchMethodException`，所以是全灭而不是部分转红）。

**遗留风险（重要）**：glob 接通后，`com.alibaba.*security*` 在钉钉 9.0.1.3 上会命中
`com.alibaba.wireless.security.aopsdk.*`（283 个 AOP 框架类）——不是 lbswua，属于误 hook。
`Constants` 里的 patterns 需要按下面审计结果改成真实存在的包，改法待定。

## 三、静态审计：硬编码类名 vs 钉钉 9.0.1.3（versionCode 1276）

来源为应用宝真包（33 个 dex、232 MB、85310 个 `com.alibaba.*` 类）。

| 判定 | 数量 | 代表 |
|---|---|---|
| 仍在 | 6 | `safeguard.SafeGuardMain` / `LocationInterface` / `SafeGuardInterface` / `CommandType`、`open.securitybody.ISecurityBodyComponent`、`open.securesignature.ISecureSignatureComponent` |
| 消失 | 21 | `wireless.security.securitybody.*` 实现类、`lbswua.*`、`ddsec.*`、`riskcontrol.*`、`DeviceUtils` |

`safeguard` 包 99 个类**整体未混淆**。运行时 dump 的方法表：
`SafeGuardMain` 32 个方法（`isInited/getLocation/setLocation/getSecurityDataEx/doUploadBasicData*` …），
`LocationInterface` 15 个方法（12 个定位属性 + `getSimulatedBySoftware` / `getProducedByAccessory`）。
方法名全文计数：`getSimulatedBySoftware` ×1、`enterRiskScene` ×3、
`nativeGetSecurityData` ×**0**、`nativeSetLocation` ×**0**——`NativeHook` 对应条目必然落空。

## 四、运行时验证（Frida 16.4.10）

frida 17 在 MuMu 上起不来（内核无 user namespace），用 16.4.10；
钉钉主进程是 `app_process32`，必须用 32 位 server 按 PID attach；
宿主经 adbd 转发隧道连 server。三步实测全部成功：

1. 登录页 30 秒被动观测：7/7 hook 安装成功，**0 次调用**——登录页不触发风控，`isInited()=false`。
2. `Location.isFromMockProvider()`：构造 mock Location，before=True → 装 hook → after=False。
3. `SafeGuardMain`：`setLocation(22.5431,113.9213)` 成功，值落进**静态字段
   `argvMap`（key `lc`）= 钉钉自己的风控上报容器**；再给 `getLocation` 装替换，
   读到 39.9042,116.4074。读写都被成功拦截。

## 五、"哪个版本能 hook"的答案

- 本模块**没有版本白名单**；`LEGACY/STANDARD/MODERN` 三档只影响 `Class.forName` 的应答伪装，不筛选 hook 点。
- 版本无关：39 处 `android.*/java.*` 框架 hook + `safeguard.*` 私有类（9.0.1.3 运行时可拦截，见第四节）。
- 版本相关：`lbswua/ddsec/riskcontrol` 实现类与 `nativeGet*` 系列在 9.0.1.3 已不存在——风控对抗那一半失效。
- 可对外表述：**"框架定位层 + safeguard 层在 9.0.1.3 实测可拦截；lbswua/ddsec 层已失效；
  以上是 Frida 验证，不是 LSPosed 端到端。"**

**LSPosed 端到端未验证，且 MuMu 上做不到**：`ro.dalvik.vm.native.bridge` 被 houdini 占用，
与 Riru/Zygisk 互斥（换掉钉钉就起不来）；MuMu 无 boot 分区可 patch。
真验证需真机 / 云手机 / 原生 arm64 镜像。
