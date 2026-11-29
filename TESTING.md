# DingTalkHelper 实测报告

目标：钉钉 9.0.1.3（versionCode 1276）+ DingTalkHelper v1.1.0
环境：MuMu 模拟器 12（Android 12 / API 32 / x86_64 宿主 + houdini 跑 ARM 库）
最后实测：2026-11-29

---

## 一、一句话结论

**模块在钉钉 9.0.1.3 上能装、能跑、能改值；定位/网络/机型/环境指纹四层实测生效。**
注入 20 个 handler 全成功、0 失败；一致性自检 19 项全通过；`dth_deploy.py` 验收闸门 22 项全 PASS。

---

## 二、怎么跑起来（LSPatch 路线）

MuMu 上装不了 LSPosed（`ro.dalvik.vm.native.bridge` 被 houdini 占用，与 Riru/Zygisk 互斥），
改用 **LSPatch 便携模式**把框架打进 APK：

```powershell
# 1) 编译模块
./gradlew assembleDebug

# 2) 打补丁（-l 1 = pm 级签名绕过，必须开）
java -Xmx3g '-Djava.io.tmpdir=G:\dtlink\gtmp' -jar jar-v0.6-398-release.jar `
     -m app-debug.apk -l 1 -o out rimet.apk

# 3) 一条命令装机 + 配好 + 自检（scripts/dth_deploy.py）
python scripts/dth_deploy.py
```

`dth_deploy.py` 六步：构建闸门 → 打补丁 → dex 自证 → 卸载重装 → 下发配置 → 重启 + 探针 + 断言。
任一项不符退出码非 0。

---

## 三、实测生效的 13 项环境指纹

钉钉进程内（frida 只读探针）读到的值：

| 项 | MuMu 真值 | 模块改后 |
|---|---|---|
| `ro.build.hv.platform` | `vbox` | `""` |
| `ro.dalvik.vm.native.bridge` | `libnb.so` | `""` |
| `ro.enable.native.bridge.exec` | `1` | `0` |
| `ro.product.cpu.abi` | `x86_64` | `arm64-v8a` |
| `ro.product.cpu.abilist`（6 组变体） | 含 `x86,x86_64` | 纯 ARM |
| `Build.SUPPORTED_ABIS` | 含 `x86_x64,x86` | 纯 ARM |
| `ro.board.platform` | `vivo` | 与 `Build.BOARD` 一致 |
| `ro.build.flavor` | `missi_V2324HA-user` | `${DEVICE}-user` |
| `ro.build.host` | `6b29a8384f29` | `SRPXG000000` |
| `ro.build.version.sdk` | `32` | 与 `Build.VERSION.SDK_INT` 一致 |
| `ro.build.version.security_patch` | `2022-04-05` | 与 DeviceConfig 一致 |
| `/sys/devices/virtual/dmi/id/*` | `innotek GmbH` / `NiohBox` | 不可读（tmpfs 覆盖） |

---

## 四、四个踩坑记录（都是实测出来的，不是推理）

### 1. `SUPPORTED_ABIS` 的字段引用换不掉

`XposedHelpers.setStaticObjectField` 无效、反射 `Field.set(null, ...)` 也无效，
但同修饰符的 `SUPPORTED_32_BIT_ABIS` / `SUPPORTED_64_BIT_ABIS` 却能写。

**解法**：反射拿到原数组，用 `java.lang.reflect.Array.set` 逐元素覆盖成 ARM 值。

### 2. 只写一次会被覆盖回去

`handleLoadPackage` 阶段写入后，App 初始化又把字段刷回真值。

**解法**：`Handler.postDelayed` 在 3 秒、10 秒各重写一次。

### 3. `File.exists()` 在 LSPatch 下拦不住

`FileInputStream` 构造器能拦（读 DMI 内容返回 `FileNotFoundException`），
但 `File.exists()` 仍返回 true，`android.system.Os.access` 也拦不到（native 方法）。

**解法**：root 下 `mount -t tmpfs -o size=1k tmpfs /sys/devices/virtual/dmi`，
并写进 `ensure_clone.py` 启动链，每次开机自动重挂。

### 4. 阿里安全 SDK 的组件接口不能直接 hook

`findAndHookMethod` 对接口方法抛 `IllegalArgumentException: Cannot hook abstract methods`；
实现类由 native 插件运行时动态生成，类名不可预知；枚举已加载类会因 32 位进程内存不足把 frida 撑爆。

**解法**：hook `SecurityGuardManager` 的 5 个 getter（具体方法、在 dex 里），
返回 `java.lang.reflect.Proxy` 动态代理，代理里对关键方法返回假值。
其中 **`getSimulatorDetectComp` → `ISimulatorDetectComponent.isSimulator()` 返回 false**
是最直接的检测点。

---

## 五、风控层的真实现状

`RiskControlHooks` 七段，实测 1 成功 / 6 跳过（跳过原因都是类在 9.0.1.3 里已不存在）：

| 分段 | 结果 | 原因 |
|---|---|---|
| Native 库加载 | ✅ | — |
| 数据采集 | ❌ 跳过 | `com.alibaba.wireless.security.securitybody.DataCollector` 不存在 |
| 设备信息采集 | ❌ 跳过 | 同上 |
| 安全类 | ❌ 跳过 | `lbswua` / `ddsec` 包在 dex 里 0 次命中 |
| 加密函数 | ❌ 跳过 | 同上 |
| 签名校验 | ❌ 跳过 | 同上 |
| 安全SDK组件 | ✅ 5 getter | 本轮新增，走 `SecurityGuardManager` 代理 |

**注意**：dex 全文扫描实测 `com.alibaba.wireless.security` 仍有 283 个类，
但 `securitybody` 只剩 2 个**接口**（`ISecurityBodyComponent` / `SecurityBodyDefine`），
实现类全没了 —— 之前"整个包已移除"的说法不准确，已在此更正。

---

## 六、一致性自检（本轮新增）

`SelfCheckHooks`：延迟 12 秒（等所有延迟重写跑完），按当前 DeviceConfig 逐项核对，
发现脱节就成对打出来。实测输出：

```
[SelfCheck] 一致性自检通过（19 项）
[SelfCheck] 传感器 14 个，厂商: STMicro/akm/qualcomm/ams AG/Bosch/xiaomi
```

检查项包括 Build ↔ SystemProperties 同源字段、平台自洽、版本自洽、ABI 自洽、
模拟器标识为空、FINGERPRINT 不含 generic/vbox/emulator 关键字、DMI 不可读。

---

## 七、验收闸门

`scripts/dth_deploy.py` 末尾 22 项断言，实测全 PASS：

```
wifi_ip / ssid / bssid / networkinterface / linkproperties
arp / route / cpuinfo可读 / location
hv_platform / native_bridge / bridge_exec / cpu_abi / abilist
supported_abis / board_platform / sdk一致 / sec_patch一致 / build_host
dmi隐藏 / 注入无失败
=== 结果: 全部通过（0 项不符）===
```

---

## 八、边界（必须说清楚）

- **只验到"进程内读数变假"**。没登录、没打卡、没看服务端反应。
- **LSPatch ≠ LSPosed**：注入点同（lsplant/ART 替换）、Xposed API 相同，
  但 LSPatch 没有作用域开关与模块管理器，配置只能走 prefs 文件。
- **native 层仍裸**：`getsockname` / `getifaddrs` / `fopen("/proc/net/tcp")`
  走 libc，所有 Java hook 都拦不到。要拦需引入 Dobby/ShadowHook 编 .so（2–3 天）。
- **服务端是否接受**：完全未测。

---

## 九、脚本清单

| 脚本 | 用途 |
|---|---|
| `scripts/dth_deploy.py` | 一条命令装机+配置+自检，退出码判定 |
| `G:\dtlink\gtmp\ensure_clone.py` | 冷机一键拉起（VM → DMI 遮蔽 → frida → 隧道 → 钉钉），带 `--watch` 守护 |
| `G:\dtlink\gtmp\verify_fingerprints.py` | 只跑 11 项指纹断言，不重装 |
| `G:\dtlink\gtmp\adb_shell.py` | 直连 adbd 的 shell 客户端（绕开 MuMuManager 抖动） |
| `G:\dtlink\gtmp\adbtunnel2.py` | 宿主 adb forward 隧道（MuMu NAT 进不来时用） |
