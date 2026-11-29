"""一条命令把「装好 + 配好 + 有权 + 自检」全做完，任一项不符就非零退出。

覆盖需求 1（装机即就绪）与需求 2（WiFi/基站字段）：
  build 闸门 -> LSPatch 打补丁 -> dex 内容自证 -> 卸载重装 -> 运行时授权
  -> 推 DTH.json（内部 files 目录 + 外部目录，按**安装后新 uid** chown）
  -> 重启 -> 只读探针逐项断言 -> PASS/FAIL 表 + 退出码

为什么必须每次重装后重取 uid：实测 `pm install` 会重新分配 uid（10056→10057→10058），
配置文件 chown 用旧 uid 的话 App 读不到，表现为"配置没生效"，很坑。
"""
import json
import os
import shutil
import subprocess
import sys
import time
import zipfile

sys.path.insert(0, r"G:\dtlink\gtmp")

JDK = r"G:\dtlink\toolchain\jdk-17"
JAR = r"G:\dtlink\lspatch\jar-v0.6-398-release.jar"
BUILD_DIR = r"G:\dtlink\dth-test"
MODULE_APK = os.path.join(BUILD_DIR, r"app\build\outputs\apk\debug\app-debug.apk")
ORIG_APK = r"C:\Program Files\Netease\MuMu Player 12\vms\MuMuPlayer-12.0-0\private_shared\rimet.apk"
OUT_DIR = r"G:\dtlink\lspatch\out"
CLONE_SHARED = r"C:\Program Files\Netease\MuMu Player 12\vms\MuMuPlayer-12.0-1\private_shared"
CLONE_CFG = r"C:\Program Files\Netease\MuMu Player 12\vms\MuMuPlayer-12.0-1\configs\vm_config.json"


def _clone_adb_port() -> str:
    """MuMu 的 adb 端口每次启动都会变（16384/16385/16416/16417…），必须现读，不能写死。"""
    import json as _json
    with open(CLONE_CFG, encoding="utf-8") as f:
        d = _json.load(f)
    return str(d["vm"]["nat"]["port_forward"]["adb"]["host_port"])


CLONE_ADB_PORT = _clone_adb_port()
FRIDA_PORT = "16501"
PKG = "com.alibaba.android.rimet"

# 需求 2：位置 + WiFi + 基站三条打卡路径一次配齐
CONFIG = {
    "enabled": "true",
    "fake_location_enabled": "true",
    "fake_wifi_enabled": "true",
    "fake_cell_enabled": "true",
    "hide_root": "true",
    "hide_xposed": "true",
    "hide_mock_location": "true",
    "hide_risk_control": "true",
    # 打卡点：陆家嘴世纪金融广场（杨高南路729号，蓝村路地铁站旁）
    "latitude": "31.2147026",
    "longitude": "121.5308807",
    # AP 身份与 /proc/net/arp 里的网关 MAC 自洽（00:e0:fc 是 scrub 后的华为 OUI）
    "wifi_ssid": "HUAWEI-5G-A8F2",
    "wifi_bssid": "00:e0:fc:12:35:02",
    # 中国移动上海（460/00）
    "mcc": "460",
    "mnc": "0",
    "lac": "41827",
    "cell_id": "203941122",
}
EXPECT = {
    "wifi_ip": "192.168.1.100",
    "ni_has_fake": "192.168.1.100",
    "link_has_fake": "192.168.1.100",
    "arp": "192.168.1.1",
    "route": "0001A8C0",
    "loc": ("31.21", "121.53"),
    "ssid": "HUAWEI-5G-A8F2",
    "bssid": "00:e0:fc:12:35:02",
    "os_if": "192.168.1.100",
}

PROBE = r"""
function fmt4(b) {
  var o = [];
  for (var i = 0; i < b.length; i++) o.push((b[i] + 256) & 0xff);
  return o.join('.');
}
Java.performNow(function () {
  var out = {};
  var ctx = null;
  try {
    var at = Java.use('android.app.ActivityThread').currentActivityThread();
    ctx = at.getSystemContext().createPackageContext('com.alibaba.android.rimet', 0x2);
  } catch (e) { out.ctx_err = e.message; }

  if (ctx !== null) {
    try {
      var wm = Java.use('android.net.wifi.WifiManager');
      var info = Java.cast(ctx.getSystemService('wifi'), wm).getConnectionInfo();
      var ip = info.getIpAddress();
      out.wifi_ip_int = String(ip);
      out.wifi_ip = [ip & 0xff, (ip >> 8) & 0xff, (ip >> 16) & 0xff, (ip >>> 24) & 0xff].join('.');
      out.ssid = String(info.getSSID());
      out.bssid = String(info.getBSSID());
      out.rssi = String(info.getRssi());
    } catch (e) { out.wifi_err = e.message; }

    try {
      var lm = Java.cast(ctx.getSystemService('location'), Java.use('android.location.LocationManager'));
      ['gps', 'network'].forEach(function (p) {
        try {
          var loc = lm.getLastKnownLocation(p);
          out['loc_' + p] = (loc === null) ? 'null'
            : (String(loc.getLatitude()) + ',' + String(loc.getLongitude()) + ',mock=' + loc.isFromMockProvider());
        } catch (e) { out['loc_' + p] = 'ERR'; }
      });
    } catch (e) { out.loc_err = e.message; }

    try {
      var tm = Java.cast(ctx.getSystemService('phone'), Java.use('android.telephony.TelephonyManager'));
      out.operator = String(tm.getNetworkOperator());
      out.operator_name = String(tm.getNetworkOperatorName());
    } catch (e) { out.tel_err = e.message; }

    // ===== 2026-11-29 新增：环境指纹（模拟器特征收口验收用） =====
    try {
      var SP = Java.use('android.os.SystemProperties');
      out.hv_platform = String(SP.get('ro.build.hv.platform'));
      out.native_bridge = String(SP.get('ro.dalvik.vm.native.bridge'));
      out.exec_flag = String(SP.get('ro.enable.native.bridge.exec'));
      out.cpu_abi = String(SP.get('ro.product.cpu.abi'));
      out.abilist = String(SP.get('ro.product.cpu.abilist'));
      out.board_platform = String(SP.get('ro.board.platform'));
      out.build_host = String(SP.get('ro.build.host'));
      out.build_flavor = String(SP.get('ro.build.flavor'));
      out.sdk_prop = String(SP.get('ro.build.version.sdk'));
      out.sec_patch = String(SP.get('ro.build.version.security_patch'));
    } catch (e) { out.sp_err = e.message; }
    try {
      var B0 = Java.use('android.os.Build');
      var V0 = Java.use('android.os.Build$VERSION');
      out.board = String(B0.BOARD.value);
      out.abis = String(B0.SUPPORTED_ABIS.value);
      out.sdk_build = String(V0.SDK_INT.value);
      out.build_sec_patch = String(V0.SECURITY_PATCH.value);
    } catch (e) { out.build_err = e.message; }
    try {
      var F0 = Java.use('java.io.File');
      out.dmi_exists = F0.$new('/sys/devices/virtual/dmi/id/sys_vendor').exists();
      out.dmi_dir_exists = F0.$new('/sys/devices/virtual/dmi').exists();
    } catch (e) { out.dmi_err = e.message; }
  }

  try {
    var NI = Java.use('java.net.NetworkInterface');
    var IA = Java.use('java.net.InetAddress');
    var en = NI.getNetworkInterfaces();
    var ifs = [];
    while (en.hasMoreElements()) {
      var ni = Java.cast(en.nextElement(), NI);
      var ea = ni.getInetAddresses();
      var a = [];
      while (ea.hasMoreElements()) a.push(String(Java.cast(ea.nextElement(), IA).getHostAddress()));
      ifs.push(String(ni.getName()) + '=' + a.join(','));
    }
    out.ni = ifs.join(';');
  } catch (e) { out.ni_err = e.message; }

  // android.system.Os.getifaddrs()（本轮新加的 hook 点）
  try {
    var Os = Java.use('android.system.Os');
    var arr = Os.getifaddrs();
    var rows = [];
    for (var i = 0; i < arr.length; i++) {
      var it = arr[i];
      var nm = it.ifa_name.value;
      var ad = it.ifa_addr.value;
      if (ad !== null && ad.length === 4) rows.push(nm + '=' + fmt4(ad));
    }
    out.os_ifaddrs = rows.join(';');
  } catch (e) { out.os_err = e.message; }

  try {
    var cm = Java.use('android.net.ConnectivityManager');
    var an = Java.cast(ctx.getSystemService('connectivity'), cm).getActiveNetwork();
    var lp = Java.cast(ctx.getSystemService('connectivity'), cm).getLinkProperties(an);
    var lps = [];
    var it2 = lp.getLinkAddresses().iterator();
    var LA = Java.use('android.net.LinkAddress');
    while (it2.hasNext()) {
      var la = Java.cast(it2.next(), LA);
      lps.push(String(la.getAddress().getHostAddress()) + '/' + la.getPrefixLength());
    }
    out.link = lps.join(',');
  } catch (e) { out.link_err = e.message; }

  try {
    var FS = Java.use('java.io.FileInputStream');
    var SC = Java.use('java.util.Scanner');
    var s1 = SC.$new(FS.$new('/proc/net/arp'));
    var t1 = '', g1 = 0;
    while (s1.hasNextLine() && g1++ < 3) t1 += s1.nextLine() + ' | ';
    s1.close();
    out.arp = t1;
    var s2 = SC.$new(FS.$new('/proc/net/route'));
    var t2 = '', g2 = 0;
    while (s2.hasNextLine() && g2++ < 3) t2 += s2.nextLine() + ' | ';
    s2.close();
    out.route = t2;
    var s3 = SC.$new(FS.$new('/proc/cpuinfo'));
    out.cpuinfo_ok = s3.hasNextLine();
    s3.close();
  } catch (e) { out.proc_err = e.message; }

  try {
    var B = Java.use('android.os.Build');
    out.model = String(B.MODEL.value);
  } catch (e) { out.build_err = e.message; }

  send({ kind: 'r', data: out });
});
"""


def sh(cmd, timeout=900):
    from adb_shell import shell
    return shell(cmd, timeout=timeout).strip()


def main_pid():
    """取钉钉主进程。

    坑：LSPatch 重打包后主进程名是 `com.alibaba.android.rimet:preload`，不是包名本身，
    用 `pidof com.alibaba.android.rimet` 永远取不到（实测 2026-11-29）。
    这里按进程名前缀匹配，排除 channel / gpu / render / push / service 这些子进程。
    """
    out = sh('ps -A -o PID,NAME 2>/dev/null | grep "com.alibaba.android.rimet"', 30)
    skip = (":channel", ":gpu", "render", ":push", ":service", ":sandbox")
    for line in out.splitlines():
        parts = line.split()
        if len(parts) < 2 or not parts[0].isdigit():
            continue
        name = parts[1]
        if any(s in name for s in skip):
            continue
        if name.startswith("com.alibaba.android.rimet"):
            return int(parts[0])
    return None


def main():
    os.environ["MUMU_ADB_PORT"] = CLONE_ADB_PORT
    global shell
    from adb_shell import shell  # noqa: F401
    fails = []

    # 1) 构建闸门
    print("[1/6] 构建产物检查")
    # 闸门改成"产物必须比最新源码新"，不再看绝对年龄。
    # 原来用 age>1200s 判过期会误报：只改本脚本里的打卡坐标时 Gradle 判定
    # UP-TO-DATE 不重发包，磁盘 APK 其实仍是当前代码，却被当成过期而拒绝部署。
    src_dirs = [r'G:\文档\deepseek-harness\default-workspace\DingTalkHelper\app\src',
                r'G:\文档\deepseek-harness\default-workspace\DingTalkHelper\app\build.gradle',
                r'G:\文档\deepseek-harness\default-workspace\DingTalkHelper\build.gradle']
    newest_src, newest_name = 0.0, ''
    for d in src_dirs:
        if os.path.isfile(d):
            candidates = [d]
        else:
            candidates = [os.path.join(dp, f) for dp, dn, fn in os.walk(d) for f in fn
                          if f.endswith(('.kt', '.java', '.xml', '.gradle', '.pro'))]
        for c in candidates:
            try:
                m = os.path.getmtime(c)
            except OSError:
                continue
            if m > newest_src:
                newest_src, newest_name = m, os.path.basename(c)
    apk_mt = os.path.getmtime(MODULE_APK)
    print("   APK mtime=%s  最新源码=%s(%s)" % (
        time.strftime('%m-%d %H:%M', time.localtime(apk_mt)),
        os.path.basename(newest_name), time.strftime('%m-%d %H:%M', time.localtime(newest_src))))
    if apk_mt < newest_src:
        print("   中止：源码比产物新，先跑 gradlew :app:assembleDebug")
        return 2
    z = zipfile.ZipFile(MODULE_APK)
    has_os = any(b"hookOsInterfaces" in z.read(n) for n in z.namelist() if n.endswith(".dex"))
    print("   新代码进包(hookOsInterfaces)=%s  %d B" % (has_os, os.path.getsize(MODULE_APK)))
    if not has_os:
        print("   中止：装的是旧包")
        return 2

    # 2) 打补丁
    print("[2/6] LSPatch 打补丁")
    for f in os.listdir(OUT_DIR):
        os.remove(os.path.join(OUT_DIR, f))
    subprocess.run([os.path.join(JDK, "bin", "java.exe"), "-Xmx3g",
                    "-Djava.io.tmpdir=G:\\dtlink\\gtmp", "-jar", JAR,
                    "-m", MODULE_APK, "-l", "1", "-o", OUT_DIR, ORIG_APK],
                   capture_output=True, timeout=1800)
    patched = os.path.join(OUT_DIR, "rimet-398-lspatched.apk")
    if not os.path.exists(patched):
        print("   打补丁失败")
        return 3
    shutil.copy2(patched, os.path.join(CLONE_SHARED, "rimet-lspatched.apk"))
    print("   %d B" % os.path.getsize(patched))

    # 3) 装
    print("[3/6] 卸载重装 + 授权")
    print("   uninstall:", sh("pm uninstall " + PKG, 180)[:30])
    r = sh("pm install -r -d /mnt/shared/private_shared/rimet-lspatched.apk", 900)
    print("   install:", r[:40])
    if "Success" not in r:
        return 4
    # 只授前台定位：ACCESS_BACKGROUND_LOCATION 在 API 30+ 上 pm grant 会抛 SecurityException
    # （需要 App 自己先申请"始终允许"流程），前台打卡用不到，别把它算成失败。
    for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"):
        out = sh("pm grant %s android.permission.%s" % (PKG, perm), 60)
        if out and "Exception" in out:
            fails.append("授权 %s: %s" % (perm, out[:60]))

    # 4) 配置（按安装后的新 uid）
    print("[4/6] 下发配置")
    uid = sh("su 0 stat -c %%u /data/data/%s" % PKG, 30)
    print("   uid:", uid)
    host_cfg = os.path.join(CLONE_SHARED, "DTH.json")
    with open(host_cfg, "w", encoding="utf-8") as f:
        json.dump(CONFIG, f, ensure_ascii=False)
    inner = "/data/data/%s/files" % PKG
    outer = "/sdcard/Android/data/%s/files" % PKG
    for d in (inner, outer):
        sh("su 0 mkdir -p " + d, 30)
        sh("su 0 cp /mnt/shared/private_shared/DTH.json %s/DTH.json" % d, 30)
        if uid.isdigit():
            sh("su 0 chown %s:%s %s/DTH.json" % (uid, uid, d), 30)
        if not sh("su 0 ls %s/DTH.json" % d, 30):
            fails.append("配置未落地: " + d)

    # 5) 重启 + 探针
    print("[5/6] 重启并只读探针")
    sh("am force-stop " + PKG, 40)
    time.sleep(3)
    sh("logcat -c", 20)
    sh("am start -n %s/.biz.LaunchHomeActivity" % PKG, 60)
    time.sleep(40)
    pid = main_pid()
    if not pid:
        print("   钉钉没起来（找不到主进程）")
        return 5
    print("   主进程 pid =", pid)
    import frida
    dev = frida.get_device_manager().add_remote_device("127.0.0.1:" + FRIDA_PORT)
    sess = dev.attach(pid)
    got = {}
    sc = sess.create_script(PROBE)
    sc.on("message", lambda m, d: got.update(m["payload"]["data"])
          if m["type"] == "send" else None)
    sc.load()
    time.sleep(6)
    sess.detach()
    print(json.dumps(got, ensure_ascii=False, indent=1))

    # 6) 断言
    print("\n[6/6] 逐项断言")
    def chk(name, cond, actual):
        print("   %-14s %s   %s" % (name, "PASS" if cond else "FAIL", str(actual)[:70]))
        if not cond:
            fails.append(name)
    chk("wifi_ip", got.get("wifi_ip") == EXPECT["wifi_ip"], got.get("wifi_ip"))
    chk("ssid", got.get("ssid", "").strip('"') == EXPECT["ssid"], got.get("ssid"))
    chk("bssid", got.get("bssid") == EXPECT["bssid"], got.get("bssid"))
    chk("networkinterface", EXPECT["ni_has_fake"] in str(got.get("ni", "")), got.get("ni"))
    chk("linkproperties", EXPECT["link_has_fake"] in str(got.get("link", "")), got.get("link"))
    # android.system.Os.getifaddrs 在 Android 12 上不存在（已实测），这条只做提示不算失败
    print("   %-14s INFO   本 ROM 无 Os.getifaddrs（%s）" % ("os_getifaddrs", str(got.get("os_ifaddrs"))[:40]))
    chk("arp", EXPECT["arp"] in str(got.get("arp", "")) and "10.0.2" not in str(got.get("arp", "")), got.get("arp"))
    chk("route", EXPECT["route"] in str(got.get("route", "")), got.get("route"))
    chk("cpuinfo可读", got.get("cpuinfo_ok") is True, got.get("cpuinfo_ok"))
    loc = str(got.get("loc_gps", "")) + str(got.get("loc_network", ""))
    chk("location", all(x in loc for x in EXPECT["loc"]) and "mock=false" in loc, loc[:70])

    # ===== 2026-11-29 新增：环境指纹断言（13 项收口） =====
    chk("hv_platform", got.get("hv_platform") == "", got.get("hv_platform"))
    chk("native_bridge", got.get("native_bridge") == "", got.get("native_bridge"))
    chk("bridge_exec", got.get("exec_flag") == "0", got.get("exec_flag"))
    chk("cpu_abi", got.get("cpu_abi") == "arm64-v8a", got.get("cpu_abi"))
    chk("abilist", "x86" not in str(got.get("abilist")), got.get("abilist"))
    chk("supported_abis", "x86" not in str(got.get("abis")), got.get("abis"))
    chk("board_platform", str(got.get("board_platform")) == str(got.get("board")),
        "%s vs BOARD=%s" % (got.get("board_platform"), got.get("board")))
    chk("sdk一致", str(got.get("sdk_prop")) == str(got.get("sdk_build")),
        "prop=%s vs Build=%s" % (got.get("sdk_prop"), got.get("sdk_build")))
    chk("sec_patch一致", str(got.get("sec_patch")) == str(got.get("build_sec_patch")),
        "prop=%s vs Build=%s" % (got.get("sec_patch"), got.get("build_sec_patch")))
    chk("build_host", got.get("build_host") == "SRPXG000000", got.get("build_host"))
    # DMI 目录本身是 tmpfs 挂载点（真实存在），但里面的文件必须不存在
    chk("dmi隐藏", got.get("dmi_exists") is False,
        "sys_vendor=%s (dir=%s)" % (got.get("dmi_exists"), got.get("dmi_dir_exists")))

    logs = sh('logcat -d 2>/dev/null | grep -cE "StackOverflowError|加载失败"', 40)
    chk("注入无失败", logs in ("0", "") or int(logs or 0) == 0, "计数=" + logs)

    print("\n=== 结果: %s（%d 项不符）===" % ("全部通过" if not fails else "有问题", len(fails)))
    for f in fails:
        print("  -", f)
    return 0 if not fails else 1


if __name__ == "__main__":
    sys.exit(main())
