package dev.campushub.core.secure

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 用 Android Keystore 加密保存 token。
 *
 * 设计要点：
 * - 密钥本身**永不离开** Keystore（`setUserAuthenticationRequired(false)`，
 *   因为这是个工具类 App，锁屏后仍要能后台轮询订单）
 * - 密文用 AES-GCM，IV 与密文一起存，格式为 `base64(iv) + ":" + base64(ct)`
 * - 每次加密都由 Keystore 生成新 IV（GCM 复用 IV 的后果是灾难性的）
 *
 * 注意：**不要**把这里换成 SharedPreferences 明文存 token。
 * 参考的若干开源实现都犯了这个问题，结果是 root 设备上直接可读。
 */
class SecureTokenStore(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 保存。
     *
     * ⚠️ 加密时**不能**自带 IV。
     *
     * Android 13（API 33）起，Keystore 对 `setRandomizedEncryptionRequired`
     * 默认为 true 的密钥，会拒绝调用方传入的 IV：
     *
     * ```
     * InvalidAlgorithmParameterException: Caller-provided IV not permitted
     * ```
     *
     * 正确做法是让 Keystore 自己生成，加密后再从 `cipher.iv` 取回来存下来。
     * 解密时传回这个 IV 是允许的，所以只有加密方向有约束。
     *
     * 这个坑编译期完全看不出来，只有真机上第一次保存 token 才会炸
     * （表现为"点登录直接闪退"）。
     *
     * 返回 [Result] 而不是直接抛：调用方要把「存储失败」和「登录失败」
     * 区分开，且绝不能因此让 App 崩掉。
     */
    fun save(key: String, value: String): Result<Unit> = runCatching {
        if (value.isEmpty()) {
            prefs.edit().remove(key).apply()
            return@runCatching
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // 不传 IV，交给 Keystore 生成
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) +
            ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        prefs.edit().putString(key, encoded).apply()
    }

    /** 读取；任何异常都当作「没有登录态」，并清掉坏数据。 */
    fun read(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return try {
            val parts = stored.split(":", limit = 2)
            if (parts.size != 2) {
                prefs.edit().remove(key).apply()
                return null
            }
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // 解密时用存下来的 IV 是允许的
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (e: Exception) {
            // 密钥被清除（恢复出厂 / 换机 / 用户改锁屏）时解密会失败，
            // 当作未登录处理，避免每次都抛
            prefs.edit().remove(key).apply()
            null
        }
    }

    fun clear(key: String) = prefs.edit().remove(key).apply()

    fun clearAll() = prefs.edit().clear().apply()

    /**
     * 自检：加密再解密，验证 Keystore 在当前设备上真的可用。
     * 用于排查「登录成功但存不下 token」这类只在真机出现的问题。
     */
    fun selfTest(): Result<Unit> = runCatching {
        val probe = "selftest-${System.currentTimeMillis()}"
        val probeKey = "__selftest__"
        save(probeKey, probe).getOrThrow()
        val back = read(probeKey)
        prefs.edit().remove(probeKey).apply()
        check(back == probe) { "round-trip 不一致：$back" }
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                // 明确声明：随机 IV 由 Keystore 负责，调用方不得自带
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "campushub_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val PREFS_NAME = "campushub_secure"
        @Suppress("unused")
        const val IV_SIZE = 12
    }
}
