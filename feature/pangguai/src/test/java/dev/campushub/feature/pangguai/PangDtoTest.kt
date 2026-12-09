package dev.campushub.feature.pangguai

import dev.campushub.feature.pangguai.data.GoodsDetail
import dev.campushub.feature.pangguai.data.ScanResult
import dev.campushub.feature.pangguai.data.Sku
import dev.campushub.feature.pangguai.domain.DeviceState
import dev.campushub.feature.pangguai.domain.toSnapshot
import dev.campushub.feature.pangguai.domain.toState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DTO 解析回归。
 *
 * 样本是**实测真实响应**（2026-12-09 从宿舍那台吹风机拿到的），
 * 服务端加字段、改类型都会在这里先炸，而不是等用户扫码时才炸。
 */
class PangDtoTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /** 先剥掉 {code,msg,data} 外壳，把 data 交给具体 DTO。 */
    private inline fun <reified T> decodeData(envelope: String): T {
        val root = json.parseToJsonElement(envelope).jsonObject
        return json.decodeFromString(root["data"].toString())
    }

    /** 真实的 scan/v2 响应（SN 形态）。 */
    private val scanResponse = """
        {"code":0,"msg":"成功","data":{
          "id":"1100689508","shopId":200082921,
          "categoryCode":"03","categoryName":"吹风机",
          "type":"goods","shopCanReserve":false,"shopWhitelist":null,
          "mpPositionType":0,"shopType":1,
          "jumpToAlipayFlag":false,"jumpToAlipayFlag2":false,
          "scanJumpType":null,"jumpToDevicePageFlag":false,
          "forceJumpToDevicePage":false,"useModel":"share"
        },"t":1796819889436}
    """.trimIndent()

    /** 真实的 goods/normal/details 响应。 */
    private val detailResponse = """
        {"code":0,"msg":"成功","data":{
          "goodsId":1100689508,"name":"4楼右边",
          "categoryCode":"03","subCategoryId":158943,
          "orgId":200082921,"orgName":"南四栋","orgAttribute":0,
          "positionId":0,"soldState":1,"stockType":101,
          "payTypes":[1,2,6],"createTime":"2023-08-28 16:15:08",
          "userShowUseWaterDetail":false,"deviceId":51288907,
          "communication":"serial","brandName":"武汉科技大学吹风机",
          "brandLogo":"","brandExposure":"","serviceTelephone":"18108678878",
          "isReserve":1,"remainTime":0,"isBluetooth":1,"payment":"before",
          "imei":"865403068317270",
          "machineId":"202308281615089880000215450428183",
          "shopId":"202308281610570000015450476602",
          "deviceErrorCode":null,"deviceErrorMsg":null,
          "extAttr":"{\"version\": \"2\", \"cardSupport\": false}",
          "extAttrObj":null,"payModel":0,
          "supportAppUserFinish":false,"tradeMain":101,
          "announcementContent":null,"newOpenRules":[]
        },"t":1796819889436}
    """.trimIndent()

    @Test
    fun `解析扫码结果`() {
        val r = decodeData<ScanResult>(scanResponse)
        assertEquals("1100689508", r.id)
        assertEquals("03", r.categoryCode)
        assertEquals("吹风机", r.categoryName)
    }

    @Test
    fun `解析设备详情`() {
        val d = decodeData<GoodsDetail>(detailResponse)
        assertEquals(1100689508L, d.goodsId)
        assertEquals("4楼右边", d.name)
        assertEquals("南四栋", d.orgName)
        assertEquals(listOf(1, 2, 6), d.payTypes)
        assertEquals("before", d.payment)
        assertEquals("865403068317270", d.imei)
        assertEquals(0, d.remainTime)
    }

    @Test
    fun `isBluetooth 1 必须识别出来`() {
        val d = decodeData<GoodsDetail>(detailResponse)
        assertEquals(1, d.isBluetooth)
        assertTrue("这台吹风机必须走 BLE", d.needsBle)
    }

    @Test
    fun `deviceErrorCode 为 null 时空闲`() {
        val d = decodeData<GoodsDetail>(detailResponse)
        assertEquals(DeviceState.Idle, d.toState())
        assertTrue(d.isIdle)
    }

    @Test
    fun `运行中按 remainTime 判断`() {
        val d = decodeData<GoodsDetail>(detailResponse).copy(remainTime = 12)
        assertEquals(DeviceState.Busy, d.toState())
    }

    @Test
    fun `状态码 2 为忙`() {
        val d = decodeData<GoodsDetail>(detailResponse).copy(deviceErrorCode = "2")
        assertEquals(DeviceState.Busy, d.toState())
    }

    @Test
    fun `状态码 4204 为离线`() {
        val d = decodeData<GoodsDetail>(detailResponse).copy(deviceErrorCode = "4204")
        assertEquals(DeviceState.Offline, d.toState())
        assertTrue(d.isOffline)
    }

    @Test
    fun `未知错误码按故障处理`() {
        val d = decodeData<GoodsDetail>(detailResponse).copy(deviceErrorCode = "4107")
        assertEquals(DeviceState.Fault, d.toState())
    }

    @Test
    fun `快照保留下单需要的字段`() {
        val snap = decodeData<GoodsDetail>(detailResponse).toSnapshot()
        assertEquals(1100689508L, snap.goodsId)
        assertEquals("202308281610570000015450476602", snap.shopId)
        assertEquals(200082921L, snap.orgId)
        assertEquals("865403068317270", snap.imei)
        assertTrue(snap.needsBle)
        assertEquals(DeviceState.Idle, snap.state)
    }

    @Test
    fun `服务端多返回未知字段不会炸`() {
        val withExtra = detailResponse.replace(
            "\"goodsId\":1100689508",
            "\"goodsId\":1100689508,\"someNewField\":{\"a\":1}",
        )
        val d = decodeData<GoodsDetail>(withExtra)
        assertEquals(1100689508L, d.goodsId)
    }

    @Test
    fun `布尔字段被服务端返回 0 1 也能解`() {
        // supportAppUserFinish 实测是布尔，但保守起见 coerce 已开
        val alt = detailResponse.replace("\"supportAppUserFinish\":false", "\"supportAppUserFinish\":0")
        val d = decodeData<GoodsDetail>(alt)
        assertFalse(d.supportAppUserFinish)
    }

    // ---------------------------------------------------------------- SKU

    /**
     * SKU 样本：字段类型按服务端真实返回（price 是**字符串**）。
     *
     * 之前把 price 写成 Double，整个列表反序列化失败 → 界面拿不到价格，
     * 只能退化成硬编码的假时长。这个用例专门守住类型。
     */
    private val skusResponse = """
        {"code":0,"msg":"成功","data":[
          {"skuId":1054263880,"name":"左边1号","feature":"左边1号吹风机",
           "price":"1.00","discountPrice":"1.00","unit":"1","stockState":1,
           "extAttr":"{\"cardSupport\":false,\"amount\":{\"min\":\"0\",\"max\":\"30\",\"step\":\"5\",\"acquiescence\":\"10\"},\"perPrice\":[{\"specId\":0,\"price\":\"0.4\",\"time\":\"2\",\"status\":true},{\"specId\":1,\"price\":\"0.6\",\"time\":\"3\",\"status\":true},{\"specId\":2,\"price\":\"0.8\",\"time\":\"4\",\"status\":true},{\"specId\":3,\"price\":\"1\",\"time\":\"5\",\"status\":true}],\"version\":2}"},
          {"skuId":1054263881,"name":"右边2号","feature":"右边2号吹风机",
           "price":"1.00","discountPrice":"1.00","unit":"1","stockState":1,
           "extAttr":"{\"perPrice\":[{\"specId\":0,\"price\":\"0.4\",\"time\":\"2\",\"status\":true},{\"specId\":3,\"price\":\"1\",\"time\":\"5\",\"status\":true}]}"}
        ],"t":1796819889436}
    """.trimIndent()

    @Test
    fun `解析 SKU 列表`() {
        val list = decodeData<List<Sku>>(skusResponse)
        assertEquals(2, list.size)
        assertEquals("左边1号", list[0].name)
        assertEquals("左边1号吹风机", list[0].feature)
        assertEquals(1054263880L, list[0].skuId)
    }

    @Test
    fun `price 是字符串也能拿到数值`() {
        val list = decodeData<List<Sku>>(skusResponse)
        assertEquals(1.0, list[0].effectivePrice!!, 0.001)
    }

    @Test
    fun `从 extAttr 解析出时长档位`() {
        val list = decodeData<List<Sku>>(skusResponse)
        val opts = list[0].timeOptions
        assertEquals(4, opts.size)
        // 按时间从长到短，和官方展示顺序一致
        assertEquals(listOf(5, 4, 3, 2), opts.map { it.minutes })
        assertEquals(listOf(1.0, 0.8, 0.6, 0.4), opts.map { it.price })
    }

    @Test
    fun `不同口位的档位各自独立`() {
        val list = decodeData<List<Sku>>(skusResponse)
        assertEquals(4, list[0].timeOptions.size)
        assertEquals(2, list[1].timeOptions.size)
    }

    @Test
    fun `feature 用于区分吹风口`() {
        val list = decodeData<List<Sku>>(skusResponse)
        assertEquals(listOf("左边1号吹风机", "右边2号吹风机"), list.map { it.feature })
    }

    @Test
    fun `extAttr 缺失或损坏时不崩`() {
        val broken = """{"code":0,"data":[{"skuId":1,"name":"5分钟"}]}"""
        val list = decodeData<List<Sku>>(broken)
        assertEquals(null, list[0].effectivePrice)
        assertTrue("没有 extAttr 应返回空档位", list[0].timeOptions.isEmpty())

        val bad = """{"code":0,"data":[{"skuId":2,"name":"x","extAttr":"not-json"}]}"""
        assertTrue(decodeData<List<Sku>>(bad)[0].timeOptions.isEmpty())
    }
}
