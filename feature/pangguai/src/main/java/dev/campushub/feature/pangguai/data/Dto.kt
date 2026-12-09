package dev.campushub.feature.pangguai.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * 服务端把布尔写成 0/1（甚至 "true"/"1"）。
 *
 * kotlinx.serialization 的 `coerceInputValues` **不能**把数字转成布尔，
 * 所以必须自己写。实测 `supportAppUserFinish` 就出现过这种形态。
 */
object LenientBoolean : KSerializer<Boolean> {
    override val descriptor = PrimitiveSerialDescriptor("LenientBoolean", PrimitiveKind.BOOLEAN)

    override fun deserialize(decoder: Decoder): Boolean {
        val d = decoder as? kotlinx.serialization.json.JsonDecoder
            ?: return decoder.decodeBoolean()
        return when (val e = d.decodeJsonElement()) {
            is kotlinx.serialization.json.JsonPrimitive -> when (e.content.lowercase()) {
                "true", "1" -> true
                "false", "0", "" -> false
                else -> e.content.toDoubleOrNull()?.let { it != 0.0 } ?: false
            }
            else -> false
        }
    }

    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
}

/**
 * 胖乖的响应外壳。
 *
 * 三家都长这样，但语义不同，所以只在各自 feature 内定义，不放进 core:net。
 */
@Serializable
data class PangEnvelope<T>(
    val code: Int = -1,
    val msg: String? = null,
    val data: T? = null,
    val t: Long? = null,
) {
    val isSuccess: Boolean get() = code == 0
}

// ---------------------------------------------------------------- 扫码 / 设备

/**
 * `/goods/scan/v2` 的返回。
 * 只关心路由需要的那几个字段，其余忽略。
 */
@Serializable
data class ScanResult(
    val id: String,
    /** 品类：00 洗衣 / 02 烘干 / 03 吹风 / 04 饮水 / 05 充电 / 08 淋浴 */
    val categoryCode: String? = null,
    val categoryName: String? = null,
    val shopId: Long? = null,
    val type: String? = null,
    val useModel: String? = null,
)

/**
 * `/goods/normal/details` 的设备详情。
 *
 * 字段名保持与服务端一致（下划线/驼峰混用的地方已逐个标注），
 * 避免映射层再引入一层命名转换的歧义。
 */
@Serializable
data class GoodsDetail(
    val goodsId: Long,
    val name: String? = null,
    val categoryCode: String? = null,
    val categoryName: String? = null,
    val orgId: Long? = null,
    val orgName: String? = null,
    val shopId: String? = null,
    val soldState: Int = 0,
    /** 可用支付渠道：1 支付宝 / 2 余额 / 3 微信 / 6 招行 */
    val payTypes: List<Int> = emptyList(),
    /** before=先付后用，after=先用后付 */
    val payment: String? = null,
    /** null 表示空闲；"2" 工作中；"7" 被预约；"4204" 离线；其余为故障 */
    val deviceErrorCode: String? = null,
    val deviceErrorMsg: String? = null,
    /** 剩余分钟数，>0 表示还在运行 */
    val remainTime: Int = 0,
    /** ★ 1 = 起机必须走本机蓝牙 */
    val isBluetooth: Int = 0,
    val isReserve: Int = 0,
    @Serializable(with = LenientBoolean::class)
    val supportAppUserFinish: Boolean = false,
    /** 业务线标识，启动接口 /trade/order/start 需要（实测吹风机为 101）。 */
    val tradeMain: Int = 0,
    val imei: String? = null,
    val deviceId: Long? = null,
    val machineId: String? = null,
    val communication: String? = null,
    val brandName: String? = null,
    val serviceTelephone: String? = null,
    @SerialName("extAttr") val extAttr: String? = null,
) {
    val isIdle: Boolean get() = deviceErrorCode.isNullOrEmpty()
    val isOffline: Boolean get() = deviceErrorCode == "4204"
    val needsBle: Boolean get() = isBluetooth == 1
}

// ---------------------------------------------------------------- SKU

/**
 * 吹风机的时长档位。
 *
 * 服务端返回结构在不同品类间不完全一致（`amount` 有时是对象有时是数组），
 * 所以这里用宽松类型 + 自己兜底，避免直接抛反序列化异常。
 */
@Serializable
data class Sku(
    val skuId: Long? = null,
    val name: String? = null,
    val price: Double? = null,
    /** 单位：分钟 / 次 */
    val unit: String? = null,
    val amount: SkuAmount? = null,
    val soldType: Int? = null,
)

@Serializable
data class SkuAmount(
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    val acquired: Double? = null,
)

// ---------------------------------------------------------------- 订单

@Serializable
data class TradeCreated(
    val tradeNo: String? = null,
    /** 有的接口叫 orderId，有的叫 id，两个都接 */
    val orderId: String? = null,
    val id: String? = null,
    val tradeType: Int? = null,
    val messageId: String? = null,
) {
    val effectiveOrderId: String get() = orderId ?: id.orEmpty()
}

@Serializable
data class PrePayParam(
    /** 原生支付串（支付宝 orderString / 微信 prepay / 云闪付等） */
    val prepayParam: String? = null,
    val payParam: String? = null,
    val orderNo: String? = null,
) {
    val effectiveParam: String get() = prepayParam ?: payParam.orEmpty()
}

@Serializable
data class OrderPayStatus(
    val paid: Boolean? = null,
    val payStatus: Int? = null,
    val orderId: String? = null,
) {
    val isPaid: Boolean get() = paid == true || payStatus == 1
}

@Serializable
data class OrderItem(
    val orderId: String? = null,
    val orderNo: String? = null,
    val goodsId: Long? = null,
    val goodsName: String? = null,
    val status: Int? = null,
    val createTime: String? = null,
    val amount: Double? = null,
    val remainTime: Int? = null,
) {
    /** 订单号：不同接口给的字段不同，做一个统一入口 */
    val effectiveOrderId: String get() = orderId ?: orderNo.orEmpty()
}

// ---------------------------------------------------------------- 登录

@Serializable
data class LoginResult(
    val token: String? = null,
    /** 新号会被要求先绑定微信/支付宝，此时 token 为 null */
    @SerialName("forcedBind") val forceBind: Boolean? = null,
    val forcedBindToken: String? = null,
    val newRegister: Boolean? = null,
) {
    val needsBind: Boolean get() = forceBind == true || token.isNullOrEmpty()
}
