package dev.campushub.feature.pangguai.domain

import dev.campushub.core.net.ApiResult
import dev.campushub.feature.pangguai.data.GoodsDetail
import dev.campushub.feature.pangguai.data.OrderItem
import dev.campushub.feature.pangguai.data.PangApi
import dev.campushub.feature.pangguai.data.PayTypeOption
import dev.campushub.feature.pangguai.data.PrePayParam
import dev.campushub.feature.pangguai.data.Sku
import dev.campushub.feature.pangguai.data.TradeCreated

/**
 * 吹风机的领域操作。
 *
 * 这一层存在的意义：把"service 返回的一堆 code 和奇怪字段"翻译成
 * UI 能理解的稳定语义，并且把**会花钱、会产生订单**的操作单独标出来，
 * 避免 UI 层随手调用。
 */
interface PangRepository {

    // ---- 登录 ----
    suspend fun sendSmsCode(phone: String): ApiResult<Unit>
    suspend fun login(phone: String, verify: String): LoginOutcome

    // ---- 设备 ----
    /** 解析扫码得到的设备，返回可展示的模型。 */
    suspend fun resolveDevice(field: String, value: String): ApiResult<DeviceSnapshot>

    /** 拉时长档位。 */
    suspend fun loadSkus(goodsId: Long): ApiResult<List<Sku>>

    // ---- 交易（会花钱） ----
    /** 查可用支付渠道。 */
    suspend fun availablePayTypes(snapshot: DeviceSnapshot): ApiResult<List<PayTypeOption>>

    /**
     * 询价。走 `/trade/preview/v2`，**不产生订单**。
     *
     * 为什么要单独询价：吹风机的时长-价格表在 `extAttr.perPrice` 里是给
     * UI 展示用的，服务端真正算钱是按下单参数来的。实测预览会把
     * 各种 amount 都报成 SKU 牌价，所以最终是否按分钟计价必须
     * **以服务端报价为准**，不能拿本地表直接当账单。
     *
     * 返回 null 表示询价失败（此时退回本地价格表展示，并标注为「预估」）。
     */
    suspend fun quote(
        snapshot: DeviceSnapshot,
        skuId: Long,
        minutes: Int,
    ): Double?

    /** 下单。成功即产生真实订单。 */
    suspend fun createOrder(
        snapshot: DeviceSnapshot,
        skuId: Long,
        minutes: Int,
    ): ApiResult<TradeCreated>

    /** 余额直接支付。 */
    suspend fun payWithBalance(orderNo: String): ApiResult<Unit>

    /** 取支付宝/微信支付串。 */
    suspend fun prePay(orderNo: String, payType: Int): ApiResult<PrePayParam>

    /** 查支付结果。 */
    suspend fun pollPaid(orderNo: String, payType: Int): Boolean

    // ---- 启动 ----
    /**
     * 尝试启动。
     *
     * 设备 `isBluetooth == 1` 时返回 [StartOutcome.NeedsBle]，
     * 调用方必须引导用户靠近设备并用 BLE 下发。
     */
    suspend fun start(snapshot: DeviceSnapshot, orderNo: String, payType: Int): StartOutcome

    /** BLE 拿到指令后用这个回报结果。 */
    suspend fun reportBleResult(orderNo: String, success: Boolean): ApiResult<Unit>

    // ---- 订单 ----
    suspend fun recentOrders(): ApiResult<List<OrderItem>>
    suspend fun cancelOrder(orderId: String): ApiResult<Unit>
}

/** 登录结果的三种形态。 */
sealed interface LoginOutcome {
    /**
     * 登录成功。
     *
     * 带上 token 而不是只返回 Success —— 调用方需要把它交给
     * [PangRepository] 关联的凭据存储，否则后续请求不会带鉴权。
     */
    data class Success(val token: String) : LoginOutcome

    /** 新号需要先绑微信/支付宝，第三方无法代绑。 */
    data class NeedsBinding(val bindToken: String) : LoginOutcome

    data class Failed(val message: String) : LoginOutcome
}

/**
 * 设备的展示快照。
 * 把散落的字段收敛成 UI 只需要的几项，并保留原始对象供下单时取 shopId 等。
 */
data class DeviceSnapshot(
    val goodsId: Long,
    val name: String,
    val location: String?,
    val categoryName: String?,
    val state: DeviceState,
    /** 剩余分钟（仅 Busy 时有意义） */
    val remainMinutes: Int,
    val payTypes: List<Int>,
    /** ★ 是否需要 BLE 近场启动 */
    val needsBle: Boolean,
    /** tradeMain：启动接口要传的业务线标识 */
    val tradeMain: Int,
    val shopId: String?,
    val orgId: Long?,
    val imei: String?,
    val raw: GoodsDetail,
)

/** 设备状态，UI 只认这四种。 */
enum class DeviceState { Idle, Busy, Fault, Offline }

/** 启动结果。 */
sealed interface StartOutcome {
    data object Started : StartOutcome

    /** 需要用户走到设备旁做 BLE 下发。 */
    data object NeedsBle : StartOutcome

    data class Failed(val message: String) : StartOutcome
}

/**
 * 把服务端的 deviceErrorCode 映射成四种状态。
 *
 * 已知编码（实测 + 公开资料交叉验证）：
 * null/空 = 空闲，2 = 工作中，7 = 被预约，4204 = 离线，
 * 4107/4111 = 故障/停用，5023 = 休息中，-100 = 连接超时。
 */
fun GoodsDetail.toState(): DeviceState = when {
    deviceErrorCode.isNullOrBlank() -> {
        if (remainTime > 0) DeviceState.Busy else DeviceState.Idle
    }
    deviceErrorCode == "2" -> DeviceState.Busy
    deviceErrorCode == "7" -> DeviceState.Busy
    deviceErrorCode == "4204" -> DeviceState.Offline
    deviceErrorCode == "-100" -> DeviceState.Offline
    else -> DeviceState.Fault
}

fun GoodsDetail.toSnapshot(): DeviceSnapshot = DeviceSnapshot(
    goodsId = goodsId,
    name = name.orEmpty().ifBlank { "未命名设备" },
    location = orgName,
    categoryName = categoryName,
    state = toState(),
    remainMinutes = remainTime,
    payTypes = payTypes,
    // isBluetooth 表示"离线时可走蓝牙兜底"，不代表在线时也要蓝牙
    needsBle = needsBle,
    tradeMain = tradeMain,
    shopId = shopId,
    orgId = orgId,
    imei = imei,
    raw = this,
)
