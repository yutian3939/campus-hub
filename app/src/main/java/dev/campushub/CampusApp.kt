package dev.campushub

import android.app.Application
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

    /** 胖乖的登录态。单 token 制，只存一份。 */
    var pangToken: String?
        get() = tokenStore.read(KEY_PANG_TOKEN)
        set(value) {
            if (value.isNullOrEmpty()) tokenStore.clear(KEY_PANG_TOKEN)
            else tokenStore.save(KEY_PANG_TOKEN, value)
        }

    val pangRepository: PangRepository by lazy {
        val client = PangClient(tokenProvider = { pangToken })
        PangRepositoryImpl(
            api = PangApi(client),
            // 登录成功立刻落盘，否则下一个请求就不带鉴权了
            onToken = { pangToken = it },
        )
    }

    private companion object {
        const val KEY_PANG_TOKEN = "pang_token"
    }
}
