package dev.campushub.feature.pangguai.data

import java.security.MessageDigest

/**
 * 胖乖生活的请求签名。
 *
 * 算法（逆向自 `com.qiekj.user.http.interceptor.HeadInterceptor`）：
 *
 * ```
 * raw = "appSecret=" + secret
 *     + "&channel=android_app"
 *     + "&timestamp=" + timestampMs      // 13 位毫秒
 *     + [ "&token=" + token ]            // ★ 仅当 token 非空时才追加
 *     + "&version=" + appVersion
 *     + "&" + path                       // 带前导斜杠，如 "/goods/scan/v2"
 * sign = SHA-256(raw) 的小写 hex
 * ```
 *
 * ## 两个必须小心的地方
 *
 * 1. **未登录时空 token 必须整段省略 `&token=`**。
 *    写成 `&token=&` 会签名不通过，而服务端会把它伪装成
 *    `{"code":-1,"msg":"版本过低，请升级APP后再使用"}` —— 和版本号毫无关系。
 *
 * 2. **`version` 必须和请求头 `Version` 完全一致**，不一致同样报"版本过低"。
 *
 * 这两点都有单测守着（见 `PangSignerTest`）。
 */
object PangSigner {

    /** 硬编码在客户端里的密钥，base64 解码后的明文。 */
    const val APP_SECRET: String = "nFU9pbG8YQoAe1kFh+E7eyrdlSLglwEJeA0wwHB1j5o="

    /** base64 原始常量，留作对照与自检。 */
    const val APP_SECRET_B64: String = "bkZVOXBiRzhZUW9BZTFrRmgrRTdleXJkbFNMZ2x3RUplQTB3d0hCMWo1bz0="

    const val CHANNEL: String = "android_app"

    /**
     * 构造参与签名的原始串。
     *
     * 单独抽出来是为了让单测可以直接断言这个串 —— 出问题时能一眼看出
     * 是拼接错了还是 hash 错了。
     */
    fun buildRawString(
        path: String,
        timestampMs: Long,
        token: String?,
        appVersion: String,
        secret: String = APP_SECRET,
    ): String = buildString {
        append("appSecret=").append(secret)
        append("&channel=").append(CHANNEL)
        append("&timestamp=").append(timestampMs)
        // ★ 空 token 整段不加
        if (!token.isNullOrEmpty()) {
            append("&token=").append(token)
        }
        append("&version=").append(appVersion)
        append("&").append(path)
    }

    /** 计算签名。 */
    fun sign(
        path: String,
        timestampMs: Long,
        token: String?,
        appVersion: String,
        secret: String = APP_SECRET,
    ): String = sha256Hex(buildRawString(path, timestampMs, token, appVersion, secret))

    /** 传入已拼好的原始串直接算 hash，供单测使用。 */
    fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                if (v < 0x10) append('0')
                append(v.toString(16))
            }
        }
    }

    /** 自检：base64 常量解码后应与明文一致。 */
    fun verifySecretConsistency(): Boolean {
        val decoded = String(
            java.util.Base64.getDecoder().decode(APP_SECRET_B64),
            Charsets.UTF_8,
        )
        return decoded == APP_SECRET
    }
}
