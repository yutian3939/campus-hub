package dev.campushub.core.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用**实物照片解出来的真实二维码**做回归。
 * 这些串是本次调研时从宿舍三台机器上扫到的，不要随意改。
 */
class QrRouterTest {

    // ---- 实测原文 ----
    private val ujingQr = "https://q.ujing.com.cn/ucqrc/index.html?cd=774903240220119715"
    private val huiQr = "https://i.hnkzy.com/q/1/867926075577302"
    private val pangQr = "https://h5.qiekj.com/skip?SN=865403068317270"

    @Test
    fun `U净二维码识别为 UJING 且整体透传`() {
        val r = QrRouter.route(ujingQr)
        assertEquals(Vendor.UJING, r.vendor)
        // U净 的 scanWasherCode 要的是整条 URL，不是 cd 值
        assertEquals(ujingQr, r.payload)
    }

    @Test
    fun `慧生活二维码识别为 HUI798 并取出设备号`() {
        val r = QrRouter.route(huiQr)
        assertEquals(Vendor.HUI798, r.vendor)
        assertEquals("867926075577302", r.value)
    }

    @Test
    fun `胖乖二维码识别为 PANGGUAI 且字段名保留为 SN`() {
        val r = QrRouter.route(pangQr)
        assertEquals(Vendor.PANGGUAI, r.vendor)
        // ★ 必须是 SN 而不是 NQT：服务端按字段名查不同的库
        assertEquals("SN", r.field)
        assertEquals("865403068317270", r.value)
    }

    @Test
    fun `胖乖 NQT 形态也能识别`() {
        val qr = "https://h5.qiekj.com/skip?Company=qiekj&CommunicateType=1&Ver=4&NQT=c13d3b8d-1111-2222-3333-444455556666"
        val r = QrRouter.route(qr)
        assertEquals(Vendor.PANGGUAI, r.vendor)
        assertEquals("NQT", r.field)
        assertEquals("c13d3b8d-1111-2222-3333-444455556666", r.value)
    }

    @Test
    fun `SN 优先于 NQT`() {
        val qr = "https://h5.qiekj.com/skip?NQT=uuid-value&SN=865403068317270"
        val r = QrRouter.route(qr)
        assertEquals("SN", r.field)
        assertEquals("865403068317270", r.value)
    }

    @Test
    fun `未知域名不会被误判`() {
        val r = QrRouter.route("https://example.com/something?x=1")
        assertEquals(Vendor.UNKNOWN, r.vendor)
        assertNull(r.value)
    }

    @Test
    fun `裸设备号兜底为胖乖 IMEI`() {
        val r = QrRouter.route("865403068317270")
        assertEquals(Vendor.PANGGUAI, r.vendor)
        assertEquals("IMEI", r.field)
    }

    @Test
    fun `空串不崩`() {
        val r = QrRouter.route("   ")
        assertEquals(Vendor.UNKNOWN, r.vendor)
    }

    @Test
    fun `query 参数大小写不敏感`() {
        assertEquals("123", QrRouter.queryParam("https://a.com/x?sn=123", "SN"))
        assertEquals("123", QrRouter.queryParam("https://a.com/x?SN=123", "sn"))
    }

    @Test
    fun `URL 编码的值会解码`() {
        assertEquals("a b", QrRouter.queryParam("https://a.com/x?v=a%20b", "v"))
    }

    @Test
    fun `hash 片段不参与 query 解析`() {
        val v = QrRouter.queryParam("https://a.com/x?SN=1#/pages/index", "SN")
        assertEquals("1", v)
    }

    @Test
    fun `各家显示名正确`() {
        assertTrue(Vendor.UJING.displayName.contains("U净"))
        assertTrue(Vendor.HUI798.displayName.contains("798"))
        assertTrue(Vendor.PANGGUAI.displayName.contains("胖乖"))
    }
}
