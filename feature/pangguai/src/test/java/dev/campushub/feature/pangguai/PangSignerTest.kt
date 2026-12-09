package dev.campushub.feature.pangguai

import dev.campushub.feature.pangguai.data.PangSigner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 签名算法的回归测试。
 *
 * 这些用例的意义：签名错了服务端不会说"签名错"，而是说
 * "版本过低，请升级APP后再使用"。所以必须靠单测把拼接规则钉死，
 * 否则线上排查会完全走错方向。
 */
class PangSignerTest {

    private val version = "1.151.1"

    @Test
    fun `base64 secret 解码后与明文一致`() {
        assertTrue(PangSigner.verifySecretConsistency())
    }

    @Test
    fun `未登录时 raw 串里不出现 token 参数`() {
        val raw = PangSigner.buildRawString(
            path = "/goods/scan/v2",
            timestampMs = 1_796_819_889_436,
            token = null,
            appVersion = version,
        )
        assertFalse("空 token 时不能出现 &token=", raw.contains("token="))
        assertEquals(
            "appSecret=" + PangSigner.APP_SECRET +
                "&channel=android_app" +
                "&timestamp=1796819889436" +
                "&version=1.151.1" +
                "&/goods/scan/v2",
            raw,
        )
    }

    @Test
    fun `空字符串 token 与 null 等价`() {
        val a = PangSigner.buildRawString("/goods/scan/v2", 1L, null, version)
        val b = PangSigner.buildRawString("/goods/scan/v2", 1L, "", version)
        assertEquals("空串必须与 null 走同一条分支", a, b)
    }

    @Test
    fun `已登录时 token 插在 timestamp 与 version 之间`() {
        val raw = PangSigner.buildRawString(
            path = "/goods/scan/v2",
            timestampMs = 1_796_819_889_436,
            token = "759fd94606c12c0044da2a4ba3d5065a",
            appVersion = version,
        )
        assertEquals(
            "appSecret=" + PangSigner.APP_SECRET +
                "&channel=android_app" +
                "&timestamp=1796819889436" +
                "&token=759fd94606c12c0044da2a4ba3d5065a" +
                "&version=1.151.1" +
                "&/goods/scan/v2",
            raw,
        )
    }

    @Test
    fun `签名是 64 位小写 hex`() {
        val sign = PangSigner.sign("/goods/scan/v2", 1_796_819_889_436L, null, version)
        assertEquals(64, sign.length)
        assertTrue("应全为小写 hex", sign.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `路径不同则签名不同`() {
        val a = PangSigner.sign("/goods/scan/v2", 1_796_819_889_436L, null, version)
        val b = PangSigner.sign("/goods/normal/details", 1_796_819_889_436L, null, version)
        assertFalse("路径参与签名，不能相同", a == b)
    }

    @Test
    fun `时间戳不同则签名不同`() {
        val a = PangSigner.sign("/goods/scan/v2", 1_796_819_889_436L, null, version)
        val b = PangSigner.sign("/goods/scan/v2", 1_796_819_889_437L, null, version)
        assertFalse(a == b)
    }

    @Test
    fun `版本不同则签名不同`() {
        val a = PangSigner.sign("/goods/scan/v2", 1L, null, "1.151.1")
        val b = PangSigner.sign("/goods/scan/v2", 1L, null, "1.143.0")
        assertFalse(a == b)
    }

    /**
     * 固定输入 → 固定输出。
     *
     * 期望值由独立的 Node.js 参考实现算出（见 docs/protocol/pang-guai.md §3）。
     * 如果这条挂了，说明拼接规则被改动过 —— 先确认是不是有意的，
     * 再更新期望值，**不要**直接改断言让它变绿。
     */
    @Test
    fun `固定输入产出稳定签名`() {
        val sign = PangSigner.sign(
            path = "/goods/scan/v2",
            timestampMs = 1_700_000_000_000L,
            token = null,
            appVersion = "1.151.1",
        )
        assertEquals(
            "9c0abd74b0481310089d97b9194cbcfbbee3e490726b8089a9a3131890968ee0",
            sign,
        )
    }

    /** 已登录分支的固定向量。 */
    @Test
    fun `固定输入带 token 产出稳定签名`() {
        val sign = PangSigner.sign(
            path = "/goods/scan/v2",
            timestampMs = 1_700_000_000_000L,
            token = "759fd94606c12c0044da2a4ba3d5065a",
            appVersion = "1.151.1",
        )
        assertEquals(
            "35e6fae495a117f376d060f73f896f3b3c4cbaf9c84ed5a187da765da9d63db5",
            sign,
        )
    }
}
