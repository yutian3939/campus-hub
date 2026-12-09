package dev.campushub.feature.pangguai.data

import dev.campushub.feature.pangguai.data.PangClient.Companion.APP_VERSION
import kotlinx.serialization.json.Json

/**
 * 具体接口。
 *
 * 集中在这里，是为了让"胖乖改了什么"只需要改一个文件就能定位。
 * 每条都标注了是否需要登录、是否需要签名、是否会触发订单。
 */
class PangApi(private val client: PangClient) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    // ------------------------------------------------------------ 登录

    /** 发送短信验证码。需要签名（这是唯一带签名的登录相关接口）。 */
    suspend fun sendSmsCode(phone: String) =
        client.post(
            path = "/common/sms/sendCode",
            form = mapOf("phone" to phone, "template" to "reg"),
        ) { json.decodeFromString<Any>(it) }

    /**
     * 手机号 + 验证码换 token。
     *
     * 注意：已注册号不校验验证码；未注册号会返回 forceBind=true 且 token 为空。
     */
    suspend fun login(phone: String, verify: String) =
        client.post(
            path = "/user/reg",
            form = mapOf(
                "channel" to "android_app",
                "phone" to phone,
                "verify" to verify,
            ),
        ) { json.decodeFromString<LoginResult>(it) }

    // ------------------------------------------------------------ 扫码

    /**
     * 解析设备二维码。★ 需要正确签名，否则一律返回"版本过低"。
     *
     * @param field 二维码里的 key：SN / NQT / IMEI。**必须原样传**，
     *              服务端按字段名查不同的库，改名会返回 4000。
     */
    suspend fun scan(field: String, value: String) =
        client.post(path = "/goods/scan/v2", form = mapOf(field to value)) {
            json.decodeFromString<ScanResult>(it)
        }

    // ------------------------------------------------------------ 设备

    /** 设备详情。实测**不需要 token**，也不需要签名。 */
    suspend fun goodsDetail(goodsId: Long) =
        client.post(path = "/goods/normal/details", form = mapOf("goodsId" to goodsId.toString())) {
            json.decodeFromString<GoodsDetail>(it)
        }

    /** 时长档位。需要登录。 */
    suspend fun skus(goodsId: Long) =
        client.post(path = "/goods/normal/skus", form = mapOf("goodsId" to goodsId.toString())) {
            // 调试用：打印原始 JSON 以确认字段结构（不含 token）
            if (DEBUG_LOG_SKU) {
                android.util.Log.d("PangSku", "goodsId=$goodsId raw=$it")
            }
            json.decodeFromString<List<Sku>>(it)
        }

    // ------------------------------------------------------------ 下单

    /** 预结算，用于确认价格与可用优惠。不产生订单。 */
    suspend fun previewTrade(
        goodsId: Long,
        skuId: Long,
        minutes: Int,
        shopId: String?,
    ): String = client.postRaw(
        path = "/trade/preview/v2",
        form = buildMap {
            put("items", itemsJson(goodsId, skuId, minutes))
            put("promotions", "[]")
            put("isAutoSelectPromotion", "0")
            shopId?.let { put("shopId", it) }
        },
    )

    /**
     * 真正下单。**一旦成功订单就存在，不付款必须 /order/cancel。**
     *
     * `items` 的格式来自开源实现的实测（`Night-stars-1/wash`）：
     * 所有字段都是字符串，`amount` 恒为 "1" —— 时长由 skuId 决定，
     * 不需要再传分钟数。
     *
     * `promotions` 传空数组让服务端不套券，避免留下小额未支付单（→ code 2128）。
     */
    suspend fun createTrade(
        goodsId: Long,
        skuId: Long,
        minutes: Int,
        shopId: String?,
    ) = client.post(
        path = "/trade/create",
        form = buildMap {
            put("items", itemsJson(goodsId, skuId, minutes))
            put("promotions", "[]")
            shopId?.let { put("shopId", it) }
        },
    ) { json.decodeFromString<TradeCreated>(it) }

    // ------------------------------------------------------------ 支付

    /** 查设备真实可用的支付渠道。必须先查，否则会拿到空支付串。 */
    suspend fun availablePayTypes(
        goodsId: Long,
        shopId: String?,
        orgId: Long?,
        imei: String?,
        categoryCode: String?,
    ) = client.post(
        path = "/pay/ticket/getAvailablePayTypeList",
        form = buildMap {
            put("goodsId", goodsId.toString())
            shopId?.let { put("shopId", it) }
            orgId?.let { put("orgId", it.toString()) }
            imei?.let { put("imei", it) }
            categoryCode?.let { put("categoryCode", it) }
        },
    ) { json.decodeFromString<List<PayTypeOption>?>(it) ?: emptyList<PayTypeOption>() }

    /** 取支付参数（原生 orderString / prepay）。 */
    suspend fun prePay(orderNo: String, payType: Int) =
        client.post(
            path = "/pay/unify/prePay",
            form = mapOf(
                "orderNo" to orderNo,
                "payType" to payType.toString(),
                "returnPath" to "",
            ),
        ) { json.decodeFromString<PrePayParam>(it) }

    /** 余额直接扣款，零跳转。payType=2。 */
    suspend fun payByBalance(orderNo: String) =
        client.post(
            path = "/pay/unify/pay",
            form = mapOf("orderNo" to orderNo, "payType" to "2"),
        ) { json.decodeFromString<Any>(it) }

    /** 支付结果查询。 */
    suspend fun payStatus(orderNo: String, payType: Int) =
        client.post(
            path = "/order/pay_status",
            form = mapOf("orderNo" to orderNo, "payType" to payType.toString()),
        ) { json.decodeFromString<OrderPayStatus>(it) }

    // ------------------------------------------------------------ 启动

    /**
     * 云端启动设备。**这是主路径，绝大多数情况都能用。**
     *
     * 逆向自 `AfterPayUseAct` 的"点击启动"分支：
     * 只有「设备离线 且 isBluetooth==1 且 蓝牙未连接」时才中止并提示；
     * 其余情况（包括在线设备）全部走这里由服务端下发启动。
     *
     * 返回 messageId 后要轮询 [machineSync] 确认真的启动了。
     */
    suspend fun startOrder(
        shopId: String,
        goodsId: String,
        tradeMain: Int,
        orderNo: String,
    ) = client.post(
        path = "/trade/order/start",
        form = buildMap {
            put("shopId", shopId)
            put("goodsId", goodsId)
            put("tradeMain", tradeMain.toString())
            put("orderNo", orderNo)
        },
    ) { json.decodeFromString<TradeCreated>(it) }

    /** 兼容旧调用：按订单号启动。 */
    suspend fun startOrderByOrderNo(orderNo: String, payType: Int) =
        client.post(
            path = "/order/sync",
            form = mapOf("orderNo" to orderNo, "payType" to payType.toString()),
        ) { json.decodeFromString<TradeCreated>(it) }

    /** 轮询启动结果，返回 true 表示设备已启动。 */
    suspend fun machineSync(msgId: String) =
        client.post(path = "/machine/sync", form = mapOf("msgId" to msgId)) {
            it.trim().toBooleanStrictOrNull() ?: (it.contains("true"))
        }

    /** 设备是否已启动（离线兜底前用来判断状态）。 */
    suspend fun deviceStartStatus(orderNo: String) =
        client.post(
            path = "/machine/device_is_start",
            form = mapOf("orderNo" to orderNo),
        ) { json.decodeFromString<Any>(it) }

    /**
     * BLE 兜底：设备**离线**时才用得上。
     *
     * ⚠️ 返回的 bleCmd 格式尚未验证（见 docs/protocol/pang-guai.md §9）。
     * 在线设备不需要走这条路。
     */
    suspend fun encryptionCmd(orderNo: String) =
        client.post(
            path = "/machine/encryption/cmd",
            form = mapOf("orderNo" to orderNo),
        ) { json.decodeFromString<BleCmdResult>(it) }

    /** BLE 下发结果回报（仅离线兜底路径使用）。 */
    suspend fun reportBluetoothSuccess(orderNo: String, success: Boolean) =
        client.post(
            path = "/machine/bluetooth/report",
            form = mapOf(
                "orderNo" to orderNo,
                "status" to (if (success) "1" else "0"),
            ),
        ) { json.decodeFromString<Any>(it) }

    // ------------------------------------------------------------ 订单

    suspend fun orderDetail(orderId: String) =
        client.post(path = "/order/detail", form = mapOf("orderId" to orderId)) {
            json.decodeFromString<OrderItem>(it)
        }

    suspend fun orderList(page: Int = 1) =
        client.post(
            path = "/order/list",
            form = mapOf("page" to page.toString(), "pageSize" to "20"),
        ) { json.decodeFromString<List<OrderItem>>(it) }

    suspend fun cancelOrder(orderId: String) =
        client.post(path = "/order/cancel", form = mapOf("orderId" to orderId)) {
            json.decodeFromString<Any>(it)
        }

    // ------------------------------------------------------------ 工具

    /**
     * 拼 items 参数。
     *
     * 字段类型按服务端约定**全是字符串**：
     * ```
     * [{"amount":"5","goodsId":"123","num":"1","skuId":"456","soldType":"1"}]
     * ```
     *
     * `amount` 对吹风机表示**选多少分钟**（与 extAttr.perPrice[].time 对齐）。
     * 洗衣机是固定档位，传 "1" 即可 —— 那边由 skuId 完全决定价格。
     */
    private fun itemsJson(goodsId: Long, skuId: Long, minutes: Int): String =
        """[{"amount":"$minutes","goodsId":"$goodsId","num":"1","skuId":"$skuId","soldType":"1"}]"""

    companion object {
        /** 提前暴露版本号，供 UI 显示与诊断。 */
        val version: String get() = APP_VERSION

        /** 调试开关：打印 SKU 原始 JSON。上线前应为 false。 */
        var DEBUG_LOG_SKU = false
    }
}

/** 支付渠道选项。 */
@kotlinx.serialization.Serializable
data class PayTypeOption(
    val payType: Int? = null,
    val payTypeName: String? = null,
    val defaultFlag: Int? = null,
)

/** BLE 启动指令。字段名待真机验证。 */
@kotlinx.serialization.Serializable
data class BleCmdResult(
    val bleCmd: String? = null,
    val cmd: String? = null,
    val macAddress: String? = null,
) {
    val effectiveCmd: String get() = bleCmd ?: cmd.orEmpty()
}
