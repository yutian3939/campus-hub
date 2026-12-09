package dev.campushub.feature.pangguai.domain

import dev.campushub.core.net.ApiResult
import dev.campushub.core.net.getOrNull
import dev.campushub.core.net.map
import dev.campushub.feature.pangguai.data.GoodsDetail
import dev.campushub.feature.pangguai.data.OrderItem
import dev.campushub.feature.pangguai.data.PangApi
import dev.campushub.feature.pangguai.data.PayTypeOption
import dev.campushub.feature.pangguai.data.PrePayParam
import dev.campushub.feature.pangguai.data.Sku
import dev.campushub.feature.pangguai.data.TradeCreated
import kotlinx.coroutines.delay

/**
 * [PangRepository] 的真实实现。
 *
 * 设计取舍：宁可多返回一次 [ApiResult.NetError]，也不在这里"猜"成功。
 * 因为这个 App 会真的花钱 —— 假成功比报错危险得多。
 */
class PangRepositoryImpl(
    private val api: PangApi,
    /** 登录成功后回调，用于把 token 交给 Keystore 存储。 */
    private val onToken: (String) -> Unit = {},
    /** 注入以便测试；生产环境用真实 delay。 */
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) : PangRepository {

    override suspend fun sendSmsCode(phone: String): ApiResult<Unit> =
        api.sendSmsCode(phone).map { }

    override suspend fun login(phone: String, verify: String): LoginOutcome {
        val r = api.login(phone, verify)
        return when (r) {
            is ApiResult.Ok -> {
                val body = r.data
                when {
                    !body.token.isNullOrEmpty() -> {
                        onToken(body.token)
                        LoginOutcome.Success(body.token)
                    }
                    body.forceBind == true ->
                        LoginOutcome.NeedsBinding(body.forcedBindToken.orEmpty())
                    else -> LoginOutcome.Failed("登录返回了空 token")
                }
            }
            is ApiResult.ApiError -> LoginOutcome.Failed(r.message)
            is ApiResult.NetError -> LoginOutcome.Failed(
                r.cause.message ?: "网络错误",
            )
        }
    }

    override suspend fun resolveDevice(field: String, value: String): ApiResult<DeviceSnapshot> {
        // 第一步：扫码解析出 goodsId
        val scan = api.scan(field, value)
        if (scan !is ApiResult.Ok) return scan.propagate()

        val goodsId = scan.data.id.toLongOrNull()
            ?: return ApiResult.ApiError(-1, "扫码结果里没有有效的设备 ID")

        // 第二步：拉详情（实测这一步不需要 token）
        val detail = api.goodsDetail(goodsId)
        if (detail !is ApiResult.Ok) return detail.propagate()

        return ApiResult.Ok(detail.data.toSnapshot())
    }

    override suspend fun loadSkus(goodsId: Long): ApiResult<List<Sku>> =
        api.skus(goodsId).map { it }

    override suspend fun availablePayTypes(snapshot: DeviceSnapshot): ApiResult<List<PayTypeOption>> =
        api.availablePayTypes(
            goodsId = snapshot.goodsId,
            shopId = snapshot.shopId,
            orgId = snapshot.orgId,
            imei = snapshot.imei,
            categoryCode = snapshot.raw.categoryCode,
        ).map { it.ifEmpty { DEFAULT_PAY_TYPES } }

    /**
     * 询价。解析 preview 响应里的 `realPrice`。
     *
     * 只做一件事：告诉 UI「按当前选择，服务端认为要收多少钱」。
     * 解析不出来就返回 null，由 UI 退回本地价格表并标注为预估。
     */
    override suspend fun quote(
        snapshot: DeviceSnapshot,
        skuId: Long,
        minutes: Int,
    ): Double? = runCatching {
        val raw = api.previewTrade(
            goodsId = snapshot.goodsId,
            skuId = skuId,
            minutes = minutes,
            shopId = snapshot.shopId,
        )
        Regex("\"realPrice\":\"([0-9.]+)\"").find(raw)
            ?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }.getOrNull()

    override suspend fun createOrder(
        snapshot: DeviceSnapshot,
        skuId: Long,
        minutes: Int,
    ): ApiResult<TradeCreated> = api.createTrade(
        goodsId = snapshot.goodsId,
        skuId = skuId,
        minutes = minutes,
        shopId = snapshot.shopId,
    )

    override suspend fun payWithBalance(orderNo: String): ApiResult<Unit> =
        api.payByBalance(orderNo).map { }

    override suspend fun prePay(orderNo: String, payType: Int): ApiResult<PrePayParam> =
        api.prePay(orderNo, payType)

    /**
     * 轮询支付结果。
     *
     * 支付宝/微信用的是外部 App 支付，回到本 App 时支付可能还没落账，
     * 所以必须轮询而不是只看一次。
     */
    override suspend fun pollPaid(orderNo: String, payType: Int): Boolean {
        repeat(PAY_POLL_TIMES) { i ->
            val r = api.payStatus(orderNo, payType)
            if (r is ApiResult.Ok && r.data.isPaid) return true
            sleeper(PAY_POLL_INTERVAL_MS * (1 + i / 3))  // 轻微退避，别把服务端打烦
        }
        return false
    }

    /**
     * 启动设备。
     *
     * ## 关键语义（2026-12-09 修正）
     *
     * 之前误以为 `isBluetooth=1` 就必须走蓝牙 —— **是错的**。
     * 反编译 `AfterPayUseAct` 的"点击启动"分支：
     *
     * ```kotlin
     * if (mOffline == true) {                 // 只有离线才检查蓝牙
     *     if (isBluetooth == 1) {
     *         if (!BleHelper.isConnected()) { toast(...); return }
     *     }
     * }
     * popShop(...)   // 在线设备一律云端启动
     * ```
     *
     * 所以主路径是 [start] 走云端；只有设备离线时才需要 [StartOutcome.NeedsBle]
     * 让用户靠近机器用蓝牙兜底。
     */
    override suspend fun start(
        snapshot: DeviceSnapshot,
        orderNo: String,
        payType: Int,
    ): StartOutcome {
        // 设备离线 + 走蓝牙方案的机器，才需要近场兜底
        if (snapshot.state == DeviceState.Offline && snapshot.needsBle) {
            return StartOutcome.NeedsBle
        }

        val shopId = snapshot.shopId
        val goodsId = snapshot.goodsId.toString()
        if (shopId.isNullOrBlank()) {
            return StartOutcome.Failed("设备信息里缺少 shopId，无法发起启动")
        }

        val r = api.startOrder(
            shopId = shopId,
            goodsId = goodsId,
            tradeMain = snapshot.tradeMain,
            orderNo = orderNo,
        )
        if (r !is ApiResult.Ok) {
            return StartOutcome.Failed(
                (r as? ApiResult.ApiError)?.message ?: "启动请求失败",
            )
        }

        val msgId = r.data.messageId
        // 有些返回直接给状态而不给 messageId，此时以"有 orderId"视为已下发
        if (msgId.isNullOrBlank()) {
            return if (!r.data.effectiveOrderId.isNullOrBlank()) {
                StartOutcome.Started
            } else {
                StartOutcome.Failed("启动返回里既没有 messageId 也没有订单号")
            }
        }

        // 服务端异步下发，轮询确认
        repeat(START_POLL_TIMES) {
            val ok = api.machineSync(msgId)
            if (ok is ApiResult.Ok && ok.data) return StartOutcome.Started
            sleeper(START_POLL_INTERVAL_MS)
        }
        return StartOutcome.Failed("设备未在规定时间内响应")
    }

    override suspend fun reportBleResult(orderNo: String, success: Boolean): ApiResult<Unit> =
        api.reportBluetoothSuccess(orderNo, success).map { }

    override suspend fun recentOrders(): ApiResult<List<OrderItem>> =
        api.orderList().map { it }

    override suspend fun cancelOrder(orderId: String): ApiResult<Unit> =
        api.cancelOrder(orderId).map { }

    /** 把失败结果原样透传（保持 NetError 携带的原因不丢）。 */
    private fun <T> ApiResult<*>.propagate(): ApiResult<T> = when (this) {
        is ApiResult.ApiError -> this
        is ApiResult.NetError -> this
        is ApiResult.Ok -> ApiResult.ApiError(-1, "意外的成功结果")
    }

    private companion object {
        const val PAY_POLL_TIMES = 6
        const val PAY_POLL_INTERVAL_MS = 1500L
        const val START_POLL_TIMES = 15
        const val START_POLL_INTERVAL_MS = 1000L

        /** 服务端没返回可用渠道时的兜底（实测常见组合）。 */
        val DEFAULT_PAY_TYPES = listOf(
            PayTypeOption(payType = 1, payTypeName = "支付宝", defaultFlag = 1),
            PayTypeOption(payType = 2, payTypeName = "余额", defaultFlag = 0),
        )
    }
}
