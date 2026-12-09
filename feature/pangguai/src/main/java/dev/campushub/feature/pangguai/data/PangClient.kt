package dev.campushub.feature.pangguai.data

import dev.campushub.core.net.ApiResult
import dev.campushub.core.net.HttpLog
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 胖乖生活的 HTTP 客户端。
 *
 * 只做三件事：拼请求、挂签名、把响应解成 [ApiResult]。
 * 不含任何业务判断 —— 那些在 Repository 里。
 *
 * 关于 token 的两个细节（都踩过坑）：
 * - 签名串里空 token 要**整段省略**，见 [PangSigner]
 * - 请求体里也要带一份 token，服务端优先读 body
 */
class PangClient(
    private val baseUrl: String = BASE_URL,
    private val appVersion: String = APP_VERSION,
    private val tokenProvider: () -> String? = { null },
    private val userAgentProvider: () -> String = { defaultUserAgent(appVersion) },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val httpClient: OkHttpClient = defaultClient(),
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    /**
     * 发一个表单 POST，返回原始响应文本。
     *
     * 网络异常以 [IOException] 抛出，由 [PangRepository] 统一收敛成
     * [ApiResult.NetError]，避免每处调用都写 try-catch。
     */
    suspend fun postRaw(path: String, form: Map<String, String> = emptyMap()): String {
        val token = tokenProvider()
        val timestamp = clock()
        val sign = PangSigner.sign(
            path = path,
            timestampMs = timestamp,
            token = token,
            appVersion = appVersion,
        )

        val bodyBuilder = FormBody.Builder()
        form.forEach { (k, v) -> bodyBuilder.add(k, v) }
        // body 里补一份 token（空 token 不补，与签名规则保持一致）
        if (!token.isNullOrEmpty() && !form.containsKey("token")) {
            bodyBuilder.add("token", token)
        }

        val request = Request.Builder()
            .url((baseUrl.trimEnd('/') + path).toHttpUrl())
            .post(bodyBuilder.build())
            .header("sign", sign)
            .header("timestamp", timestamp.toString())
            .header("Version", appVersion)
            .header("channel", PangSigner.CHANNEL)
            .header("phoneBrand", "Android")
            .header("User-Agent", userAgentProvider())
            .apply { if (!token.isNullOrEmpty()) header("Authorization", token) }
            .build()

        return execute(request)
    }

    /** 发请求并反序列化成 [T]，失败收敛成 [ApiResult]。 */
    suspend fun <T> post(
        path: String,
        form: Map<String, String> = emptyMap(),
        deserializer: (String) -> T,
    ): ApiResult<T> = try {
        val raw = postRaw(path, form)
        parseEnvelope(raw) { deserializer(it) }
    } catch (e: IOException) {
        ApiResult.NetError(e)
    } catch (e: kotlinx.serialization.SerializationException) {
        ApiResult.NetError(e)
    }

    /**
     * 解析 {code,msg,data} 外壳。
     *
     * 单独抽成非 inline 的普通泛型函数 —— 之前写成 `inline reified`
     * 会因为没有 reified 类型参数而无法在类内部访问私有成员。
     */
    fun <T> parseEnvelope(raw: String, deserializer: (String) -> T): ApiResult<T> =
        try {
            val shell = json.decodeFromString(EnvelopeShell.serializer(), raw)
            if (shell.code == 0) {
                val payload = shell.data
                if (payload == null || payload.toString() == "null") {
                    ApiResult.ApiError(shell.code, shell.msg ?: "返回数据为空", raw)
                } else {
                    ApiResult.Ok(deserializer(payload.toString()))
                }
            } else {
                ApiResult.ApiError(shell.code, shell.msg ?: "未知错误", raw)
            }
        } catch (e: Exception) {
            ApiResult.NetError(e)
        }

    private suspend fun execute(request: Request): String =
        suspendCancellableCoroutine { cont ->
            val call = httpClient.newCall(request)
            cont.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val text = it.body?.string().orEmpty()
                        if (!cont.isActive) return
                        if (it.isSuccessful) {
                            cont.resume(text)
                        } else {
                            cont.resumeWithException(
                                IOException("HTTP ${it.code}: ${text.take(200)}"),
                            )
                        }
                    }
                }
            })
        }

    companion object {
        const val BASE_URL = "https://userapi.qiekj.com"

        /** 与 header `Version` 必须一致，见 [PangSigner] 的说明。 */
        const val APP_VERSION = "1.151.1"

        fun defaultUserAgent(version: String): String =
            "QEUser/$version (com.qiekj.user; build:402; Android 13; " +
                "userChannel:android_app; version:$version) OkHttp/4.12.0"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(java.time.Duration.ofSeconds(20))
            .addInterceptor(HttpLog.interceptor())
            .build()
    }
}

/**
 * 只描述外壳的 data 字段，内容原样保留为 JsonElement，
 * 以便同一次响应按不同 DTO 解析（服务端不同接口复用同一 code 语义）。
 */
@kotlinx.serialization.Serializable
internal data class EnvelopeShell(
    val code: Int = -1,
    val msg: String? = null,
    val data: kotlinx.serialization.json.JsonElement? = null,
    val t: Long? = null,
)
