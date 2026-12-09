package dev.campushub.feature.pangguai.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
 * 字段类型按服务端真实返回定义（2026-12-09 校正）：
 * - `price` / `discountPrice` 等都是 **字符串**，不是数字。
 *   之前写成 Double 会导致整个列表反序列化失败 → 界面拿不到价格。
 * - `feature` 在吹风机上可能表示吹风口（左边的 1 号 / 右边 2 号）。
 */
@Serializable
data class Sku(
    val skuId: Long? = null,
    val name: String? = null,
    /** 口位标识，例如「左边1号吹风机」 */
    val feature: String? = null,
    /** 牌价（字符串），吹风机上通常是该口的最高价 */
    val price: String? = null,
    val vipDiscountPrice: String? = null,
    val discountPrice: String? = null,
    val vipDiscount: String? = null,
    val discount: String? = null,
    val unit: String? = null,
    /** 库存/售卖状态，吹风机实测 1 */
    val stockState: Int? = null,
    /**
     * 扩展属性，**本身是 JSON 字符串**。
     *
     * 吹风机的时长档位就藏在这里：
     * ```json
     * {"amount":{"min":"0","max":"30","step":"5","acquiescence":"10"},
     *  "perPrice":[{"specId":0,"price":"0.4","time":"2"}, ...]}
     * ```
     * 外层 price 只是最高价，真正可选的时长要读 perPrice。
     */
    val extAttr: String? = null,
) {
    /** 解析出来的时长档位，按时间**从长到短**（和官方一致）。 */
    val timeOptions: List<TimeOption>
        get() = runCatching {
            val root = Json.parseToJsonElement(extAttr ?: return emptyList()).jsonObject
            val arr = root["perPrice"]?.jsonArray ?: return emptyList()
            arr.mapNotNull { el ->
                val o = el.jsonObject
                val price = o["price"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                val time = o["time"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    ?: o["time"]?.jsonPrimitive?.intOrNull
                val specId = o["specId"]?.jsonPrimitive?.intOrNull
                if (price == null || time == null) null
                else TimeOption(
                    specId = specId,
                    minutes = time,
                    price = price,
                    enabled = o["status"]?.jsonPrimitive?.booleanOrNull ?: true,
                )
            }.sortedByDescending { it.minutes }
        }.getOrDefault(emptyList())

    val effectivePrice: Double?
        get() = parsePrice(discountPrice) ?: parsePrice(price)

    val displayPrice: Double?
        get() = parsePrice(price)

    val isDiscounted: Boolean
        get() {
            val p = parsePrice(price) ?: return false
            val d = parsePrice(discountPrice) ?: return false
            return d < p
        }

    private fun parsePrice(raw: String?): Double? =
        raw?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()
}

/** `extAttr.perPrice` 里的一项：选多少分钟、多少钱。 */
data class TimeOption(
    val specId: Int?,
    val minutes: Int,
    val price: Double,
    val enabled: Boolean,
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
