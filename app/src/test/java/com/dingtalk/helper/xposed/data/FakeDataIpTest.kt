package com.dingtalk.helper.xposed.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * IP 遮蔽换算单测（2026-10-28 实测定稿的黄金表）。
 *
 * 基准值全部来自真机实测，不是推演：
 *   - 10.0.2.15 在小端 int 下 = 0x0F02000A = 251789322（钉钉进程内读 WifiInfo.getIpAddress() 所得）
 *   - 之前两处实现 bug 的教训：大端拼 (192 shl 24)|... 解出来是 100.1.168.192；
 *     拿 0x0101A8C0（其实是 192.168.1.1 网关值）当主机 IP 会造出「手机 == 网关」的矛盾。
 */
class FakeDataIpTest {

    @Test
    fun `ipToIntLittleEndian matches observed emulator value`() {
        // 实测基准：MuMu 里钉钉读到的原始 int
        assertEquals(251789322, FakeDataProvider.ipToIntLittleEndian("10.0.2.15"))
        assertEquals(0x0F02000A, FakeDataProvider.ipToIntLittleEndian("10.0.2.15"))
        assertEquals(33685514, FakeDataProvider.ipToIntLittleEndian("10.0.2.2"))
        assertEquals(50462730, FakeDataProvider.ipToIntLittleEndian("10.0.2.3"))
    }

    @Test
    fun `fake host ip is 192p168p1p100 not gateway`() {
        val fakeHost = FakeDataProvider.ipToIntLittleEndian("192.168.1.100")
        assertEquals(1677830336, fakeHost)   // 0x6401A8C0
        // 回归钉桩：主机 IP 与网关 IP 必须不同（曾经 supervisor 误用网关值当主机）
        val fakeGw = FakeDataProvider.ipToIntLittleEndian("192.168.1.1")
        assertEquals(16885952, fakeGw)       // 0x0101A8C0
        assert(fakeHost != fakeGw)
    }

    @Test
    fun `roundtrip int to ip to int is stable`() {
        for (ip in listOf("0.0.0.0", "10.0.2.15", "192.168.1.100", "255.255.255.255", "1.16.64.128")) {
            val i = FakeDataProvider.ipToIntLittleEndian(ip)
            assertEquals(ip, FakeDataProvider.intToIpLittleEndian(i))
        }
    }

    @Test
    fun `fakeIpIntFor maps known emulator addrs and passes others through`() {
        // host
        assertEquals(1677830336, FakeDataProvider.fakeIpIntFor(251789322))
        // gateway / dns -> 网关假值
        assertEquals(16885952, FakeDataProvider.fakeIpIntFor(33685514))
        assertEquals(16885952, FakeDataProvider.fakeIpIntFor(50462730))
        // 未知值原样（幂等：假值不在映射表内，二次调用不变）
        assertEquals(1677830336, FakeDataProvider.fakeIpIntFor(1677830336))
        assertEquals(0, FakeDataProvider.fakeIpIntFor(0))
    }

    @Test
    fun `fakeIpStringFor maps dotted strings`() {
        assertEquals("192.168.1.100", FakeDataProvider.fakeIpStringFor("10.0.2.15"))
        assertEquals("192.168.1.1", FakeDataProvider.fakeIpStringFor("10.0.2.2"))
        assertEquals("192.168.1.1", FakeDataProvider.fakeIpStringFor("10.0.2.3"))
        assertEquals("8.8.8.8", FakeDataProvider.fakeIpStringFor("8.8.8.8"))
        assertNull(FakeDataProvider.fakeIpStringFor(null))
    }

    @Test
    fun `emulatorKindOfAddress uses raw bytes not strings`() {
        // 不受 getHostAddress hook 串扰的字节判定
        assertEquals("host", FakeDataProvider.emulatorKindOfAddress(byteArrayOf(10, 0, 2, 15)))
        assertEquals("gw", FakeDataProvider.emulatorKindOfAddress(byteArrayOf(10, 0, 2, 2)))
        assertEquals("gw", FakeDataProvider.emulatorKindOfAddress(byteArrayOf(10, 0, 2, 3)))
        assertNull(FakeDataProvider.emulatorKindOfAddress(byteArrayOf(10, 0, 2, 99)))
        assertNull(FakeDataProvider.emulatorKindOfAddress(byteArrayOf(192.toByte(), 168.toByte(), 1.toByte(), 100.toByte())))
        assertNull(FakeDataProvider.emulatorKindOfAddress(null))
        assertNull(FakeDataProvider.emulatorKindOfAddress(ByteArray(16)))
    }

    @Test
    fun `fakeBytesFor yields expected octets`() {
        assertArrayEquals(byteArrayOf(192.toByte(), 168.toByte(), 1.toByte(), 100.toByte()),
            FakeDataProvider.fakeBytesFor("host"))
        assertArrayEquals(byteArrayOf(192.toByte(), 168.toByte(), 1.toByte(), 1.toByte()),
            FakeDataProvider.fakeBytesFor("gw"))
    }

    @Test
    fun `scrubProcNetText replaces route hex arp ip and qemu oui`() {
        val route = "Iface\tDestination\tGateway \tFlags\tRefCnt\tUse\tMetric\tMask\t\tMTU\tWindow\tIRTT\n" +
            "wlan0\t0002000A\t00000000\t0001\t0\t0\t0\t00FFFFFF\t0\t0\t0\n"
        val scrubbed = FakeDataProvider.scrubProcNetText(route)
        assert(scrubbed.contains("0001A8C0"))
        assert(!scrubbed.contains("0002000A"))

        val arp = "IP address       HW type     Flags       HW address            Mask     Device\n" +
            "10.0.2.2         0x1         0x2         52:54:00:12:35:02     *        wlan0\n"
        val scrubbedArp = FakeDataProvider.scrubProcNetText(arp)
        assert(scrubbedArp.contains("192.168.1.1"))
        assert(scrubbedArp.contains("00:e0:fc"))
        assert(!scrubbedArp.contains("10.0.2.2"))
        assert(!scrubbedArp.contains("52:54:00"))

        // 无目标串时原样返回
        val clean = "no targets here\n"
        assertEquals(clean, FakeDataProvider.scrubProcNetText(clean))
    }
}
