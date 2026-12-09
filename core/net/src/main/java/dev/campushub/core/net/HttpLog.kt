package dev.campushub.core.net

import okhttp3.logging.HttpLoggingInterceptor

/**
 * 统一日志脱敏。
 *
 * 规矩：token / 手机号 / 设备串号 / 订单号 一律不进日志。
 * 这里的实现**不打印 body**，只打印 method / url / 状态 / 耗时，
 * 且 URL 里的 query 会被打码。
 *
 * 需要看完整请求时，只在 debug 构建里用 [verbose]，且必须自行确认
 * 当前账号是测试账号。
 */
object HttpLog {

    private val SENSITIVE_QUERY =
        setOf("token", "accesstoken", "authorization", "sign", "timestamp",
            "phone", "mobile", "verify", "orderid", "orderno", "tradeno",
            "sn", "nqt", "imei", "deviceid")

    /** 保留前 4 与后 2，太短则整体打码。 */
    fun mask(value: String?): String {
        if (value.isNullOrEmpty()) return "****"
        if (value.length <= 6) return "****"
        return value.take(4) + "****" + value.takeLast(2)
    }

    /** 把 URL 中的敏感 query 参数替换掉。 */
    fun maskUrl(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return url
        val base = url.substring(0, q)
        val query = url.substring(q + 1)
        val masked = query.split('&').joinToString("&") { pair ->
            val eq = pair.indexOf('=')
            if (eq < 0) return@joinToString pair
            val key = pair.substring(0, eq)
            if (key.lowercase() in SENSITIVE_QUERY) "$key=****" else pair
        }
        return "$base?$masked"
    }

    /**
     * 给 okhttp 用。默认 [HttpLoggingInterceptor.Level.BASIC]：
     * 只有箭头和 URL，不碰 header 和 body。
     */
    fun interceptor(verbose: Boolean = false): HttpLoggingInterceptor =
        HttpLoggingInterceptor { message ->
            // 统一走这里，将来接崩溃上报时也只需要改这一处
            println("[http] ${maskUrl(message)}")
        }.apply {
            level = if (verbose) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.BASIC
            }
        }
}
