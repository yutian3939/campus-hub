package dev.campushub

import android.app.Application
import android.content.Context
import dev.campushub.core.secure.SecureTokenStore
import dev.campushub.feature.pangguai.data.PangApi
import dev.campushub.feature.pangguai.data.PangClient
import dev.campushub.feature.pangguai.domain.PangRepository
import dev.campushub.feature.pangguai.domain.PangRepositoryImpl

/**
 * 极简依赖容器。
 *
 * 不引 Hilt：模块就几个，编译期收益抵不过 KAPT/KSP 的复杂度。
 * 需要替换实现（测试、fake 数据）时直接换这里的一行。
 */
class CampusApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(app: Application) {

    private val tokenStore = SecureTokenStore(app)

    /**
     * 胖乖的登录态。单 token 制，只存一份。
     *
     * 注意：这里故意做成"每次都从加密存储读"，而不是内存缓存 ——
     * 因为服务端会顶掉旧 token，缓存反而容易拿到失效值。
     */
    var pangToken: String?
        get() = tokenStore.read(KEY_PANG_TOKEN)
        set(value) {
            if (value.isNullOrEmpty()) tokenStore.clear(KEY_PANG_TOKEN)
            else tokenStore.save(KEY_PANG_TOKEN, value)
        }

    /** 是否已保存登录态（决定启动时进登录页还是首页）。 */
    val hasPangSession: Boolean get() = !pangToken.isNullOrEmpty()

    val pangRepository: PangRepository by lazy {
        val client = PangClient(tokenProvider = { pangToken })
        PangRepositoryImpl(
            api = PangApi(client),
            // 登录成功立刻落盘，否则下一个请求就不带鉴权了
            onToken = { pangToken = it },
        )
    }

    fun logoutPang() {
        tokenStore.clear(KEY_PANG_TOKEN)
    }

    private companion object {
        const val KEY_PANG_TOKEN = "pang_token"

        /**
         * 仅供 scripts 或 adb 调试使用，正式流程走短信验证码。
         * 用 adb 写入：
         *   adb shell am start -n dev.campushub.debug/dev.campushub.MainActivity \
         *     --es pang_token <token>
         */
        const val EXTRA_DEBUG_TOKEN = "pang_token"
    }
}
