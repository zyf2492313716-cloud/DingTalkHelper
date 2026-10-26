package com.dingtalk.helper.xposed.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ClassFinder 包名模式匹配回归测试
 *
 * 背景：patterns 里写的是 glob（"com.alibaba.*security*"），
 * 但早期实现把它交给 String.startsWith() 当字面量比较，导致动态查找
 * 永远返回空、每次都退化到 @Deprecated 的硬编码类名。
 *
 * 这些用例钉住两个方向：glob 必须命中真实混淆类名，且不能误伤别的包。
 */
class ClassFinderGlobTest {

    /** matchesPackagePattern 是 private，走反射，避免为了测试放宽可见性。 */
    private fun matches(className: String, pattern: String?): Boolean {
        val m = ClassFinder::class.java.getDeclaredMethod(
            "matchesPackagePattern", String::class.java, String::class.java
        )
        m.isAccessible = true
        return m.invoke(ClassFinder, className, pattern) as Boolean
    }

    // ==================== 修复前全部 false 的真实类名 ====================

    @Test
    fun `glob matches wireless securitybody class`() {
        assertTrue(matches(
            "com.alibaba.wireless.security.securitybody.SecurityBody",
            "com.alibaba.*security*"
        ))
    }

    @Test
    fun `glob matches ddsec manager class`() {
        assertTrue(matches(
            "com.alibaba.security.ddsec.DdsecManager",
            "com.alibaba.*security*"
        ))
    }

    @Test
    fun `riskcontrol glob matches riskcontrol class`() {
        assertTrue(matches(
            "com.alibaba.wireless.security.riskcontrol.RiskControlManager",
            "com.alibaba.*riskcontrol*"
        ))
    }

    @Test
    fun `riskcontrol glob also matches classes containing riskcontrol later`() {
        assertTrue(matches(
            "com.alibaba.wireless.security.riskcontrol.RiskControlManager",
            "com.alibaba.*security*"
        ))
    }

    // ==================== 防误伤：不该命中的必须不命中 ====================

    @Test
    fun `riskcontrol glob does not match securitybody class`() {
        assertFalse(matches(
            "com.alibaba.wireless.security.securitybody.SecurityBody",
            "com.alibaba.*riskcontrol*"
        ))
    }

    @Test
    fun `glob does not match a different top-level package`() {
        assertFalse(matches(
            "com.taobao.security.SecurityBody",
            "com.alibaba.*security*"
        ))
    }

    @Test
    fun `glob does not match unrelated rimet activity`() {
        assertFalse(matches(
            "com.alibaba.rimet.MainActivity",
            "com.alibaba.*security*"
        ))
    }

    @Test
    fun `glob does not match framework classes`() {
        assertFalse(matches(
            "android.location.LocationManager",
            "com.alibaba.*security*"
        ))
    }

    // ==================== 无通配符时保持原前缀语义 ====================

    @Test
    fun `literal pattern matches exact class name`() {
        assertTrue(matches("com.alibaba.android.rimet", "com.alibaba.android.rimet"))
    }

    @Test
    fun `literal pattern matches by prefix`() {
        assertTrue(matches("com.alibaba.android.rimet.foo.Bar", "com.alibaba.android.rimet"))
    }

    @Test
    fun `literal pattern rejects shorter name that is not a prefix`() {
        assertFalse(matches("com.alibaba.android.rim", "com.alibaba.android.rimet"))
    }

    // ==================== null 模式 = 不过滤 ====================

    @Test
    fun `null pattern matches everything`() {
        assertTrue(matches("anything.At.All", null))
    }

    // ==================== 全部真实 patterns 至少命中一个真实类名 ====================

    /**
     * 关键回归：Constants 里每个 packageNamePattern 都必须能命中至少一个
     * 钉钉安全 SDK 的真实类名，否则动态查找形同虚设。
     */
    @Test
    fun `every declared pattern can hit at least one real class name`() {
        val realClassNames = listOf(
            "com.alibaba.wireless.security.securitybody.SecurityGuardManager",
            "com.alibaba.wireless.security.securitybody.SecurityBody",
            "com.alibaba.wireless.security.securitybody.DataCollector",
            "com.alibaba.wireless.security.securitybody.EncryptManager",
            "com.alibaba.wireless.security.open.securitybody.ISecurityBodyComponent",
            "com.alibaba.wireless.security.lbswua.Lbswua",
            "com.alibaba.security.lbswua.LbswuaManager",
            "com.alibaba.security.ddsec.DdsecManager",
            "com.alibaba.wireless.security.ddsec.Ddsec",
            "com.alibaba.wireless.security.riskcontrol.RiskControlManager",
            "com.alibaba.security.riskcontrol.RiskControl",
            "com.alibaba.security.SecurityGuard"
        )

        val patterns = listOf(
            "com.alibaba.*security*",
            "com.alibaba.*riskcontrol*"
        )

        for (pattern in patterns) {
            val hit = realClassNames.filter { matches(it, pattern) }
            assertTrue(
                "pattern '$pattern' matched nothing — dynamic lookup would silently fall back",
                hit.isNotEmpty()
            )
        }
    }
}
