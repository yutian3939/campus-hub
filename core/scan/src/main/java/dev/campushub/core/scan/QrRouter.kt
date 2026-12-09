package dev.campushub.core.scan

/**
 * 二维码归属。
 *
 * 三家的设备码都是普通 URL（无签名无加密），所以本地按域名判归属即可，
 * 离线可用。域名清单来自实物扫描，见 docs/protocol/。
 */
enum class Vendor(val displayName: String) {
    UJING("U净"),
    HUI798("慧生活798"),
    PANGGUAI("胖乖生活"),
    UNKNOWN("未识别"),
}

/**
 * 解析结果。
 *
 * [field] / [value] 是针对胖乖的：它的 `/goods/scan/v2` 要求
 * **原样把二维码里的 key 传回去**（SN/NQT/IMEI 不能改名）。
 */
data class ScannedCode(
    val vendor: Vendor,
    val raw: String,
    /** 设备标识字段名，如 "SN"；U净 不需要，固定 null */
    val field: String? = null,
    /** 设备标识值 */
    val value: String? = null,
    /** 可以直接交给对应 feature 的完整 URL（U净 需要整条原文） */
    val payload: String = raw,
)

object QrRouter {

    /** 域名 → 归属。顺序无关，用的是 contains。 */
    private val HOST_RULES: List<Pair<String, Vendor>> = listOf(
        "ujing.com.cn" to Vendor.UJING,
        "littleswan.com" to Vendor.UJING,
        "hnkzy.com" to Vendor.HUI798,
        "ilife798.com" to Vendor.HUI798,
        "qiekj.com" to Vendor.PANGGUAI,
    )

    /** 胖乖二维码支持的 key，按服务端优先级排列。 */
    private val PANG_FIELDS = listOf("SN", "NQT", "IMEI")

    fun route(raw: String): ScannedCode {
        val text = raw.trim()
        if (text.isEmpty()) return ScannedCode(Vendor.UNKNOWN, raw)

        val vendor = HOST_RULES.firstOrNull { (host, _) -> text.contains(host, ignoreCase = true) }
            ?.second ?: Vendor.UNKNOWN

        return when (vendor) {
            // U净：整条 URL 原样上传，不解析
            Vendor.UJING -> ScannedCode(
                vendor = vendor,
                raw = text,
                payload = text,
            )

            // 慧生活：短链的设备号在**路径**里（/q/1/<id>），长链在 query 里（?id=）
            Vendor.HUI798 -> ScannedCode(
                vendor = vendor,
                raw = text,
                field = "id",
                value = huiDeviceId(text),
                payload = text,
            )

            // 胖乖：按 SN → NQT → IMEI 顺序取第一个非空，字段名必须原样保留
            Vendor.PANGGUAI -> {
                val hit = PANG_FIELDS.firstNotNullOfOrNull { key ->
                    queryParam(text, key)?.takeIf { it.isNotBlank() }?.let { key to it }
                }
                ScannedCode(
                    vendor = vendor,
                    raw = text,
                    field = hit?.first,
                    value = hit?.second,
                    payload = text,
                )
            }

            Vendor.UNKNOWN -> {
                // 兜底：可能是纯串号（部分中卡机器印的就是裸数字）
                if (text.all { it.isDigit() } && text.length in 10..24) {
                    ScannedCode(
                        vendor = Vendor.PANGGUAI,
                        raw = text,
                        field = "IMEI",
                        value = text,
                        payload = text,
                    )
                } else {
                    ScannedCode(Vendor.UNKNOWN, text)
                }
            }
        }
    }

    /**
     * 慧生活的设备号有两种位置：
     * - 短链：`https://i.hnkzy.com/q/1/867926075577302`  → 在路径最后一段
     * - 长链：`https://cloud.hnkzy.com/h5/index.html?atype=1&id=867926075577302` → 在 query
     *
     * 先看 query（明确写了 id 就是 id），没有再退回路径末段。
     */
    internal fun huiDeviceId(url: String): String? {
        queryParam(url, "id")?.takeIf { it.isNotBlank() }?.let { return it }
        val path = url.substringAfter("://", url).substringBefore('?').substringBefore('#')
        val last = path.trimEnd('/').substringAfterLast('/')
        return last.takeIf { it.isNotBlank() && it.all { c -> c.isDigit() } }
    }

    /**
     * 从 URL 里取 query 参数。
     * 手写而不是用 Uri，因为要以 JVM 单测的方式跑（Uri 是 Android 类）。
     */
    internal fun queryParam(url: String, key: String): String? {
        val q = url.indexOf('?')
        if (q < 0) return null
        val query = url.substring(q + 1).substringBefore('#')
        return query.split('&').firstNotNullOfOrNull { pair ->
            val eq = pair.indexOf('=')
            if (eq < 0) {
                if (pair.equals(key, ignoreCase = true)) "" else null
            } else {
                val k = pair.substring(0, eq)
                if (k.equals(key, ignoreCase = true)) {
                    decode(pair.substring(eq + 1))
                } else {
                    null
                }
            }
        }
    }

    private fun decode(s: String): String = try {
        java.net.URLDecoder.decode(s, "UTF-8")
    } catch (e: Exception) {
        s
    }
}
