package dev.campushub.core.net

/**
 * 统一的请求结果。
 *
 * 三家的 code 语义各不相同（有的 0 是成功，有的 200，有的用负数表示鉴权失败），
 * 所以这里只保留「成功 / 业务错误 / 网络错误」三种形态，
 * 具体 code 到语义的映射由各 feature 自己做。
 */
sealed interface ApiResult<out T> {

    data class Ok<T>(val data: T) : ApiResult<T>

    /**
     * 服务端明确返回了业务错误（HTTP 200 但 code 非成功）。
     * [raw] 保留原始响应，便于排查"伪装错误"（如胖乖把签名失败说成"版本过低"）。
     */
    data class ApiError(
        val code: Int,
        val message: String,
        val raw: String? = null,
    ) : ApiResult<Nothing>

    /** 网络层失败：DNS、超时、TLS、连接被拒等。 */
    data class NetError(val cause: Throwable) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(transform(data))
    is ApiResult.ApiError -> this
    is ApiResult.NetError -> this
}

/** 只有成功才执行，返回 null 表示失败。 */
inline fun <T, R> ApiResult<T>.mapOrNull(transform: (T) -> R): R? = when (this) {
    is ApiResult.Ok -> transform(data)
    else -> null
}

fun <T> ApiResult<T>.getOrNull(): T? = (this as? ApiResult.Ok)?.data

/**
 * 把异常收敛成 NetError。
 * 注意：不吞 CancellationException，否则协程取消会失效。
 */
fun Throwable.asNetError(): ApiResult.NetError =
    ApiResult.NetError(this)
