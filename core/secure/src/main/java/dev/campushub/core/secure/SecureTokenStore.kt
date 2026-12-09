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
 * - 每次加密都生成新 IV（GCM 复用的后果是灾难性的）
 *
 * 注意：**不要**把这里换成 SharedPreferences 明文存 token。
 * 参考的若干开源实现都犯了这个问题，结果是 root 设备上直接可读。
 */
class SecureTokenStore(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(key: String, value: String) {
        if (value.isEmpty()) {
            prefs.edit().remove(key).apply()
            return
        }
        val iv = ByteArray(IV_SIZE).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        val ct = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) +
            ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        prefs.edit().putString(key, encoded).apply()
    }

    fun read(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return try {
            val parts = stored.split(":", limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (e: Exception) {
            // 密钥被清除（如恢复出厂/换机）时解密会失败，当作未登录处理
            prefs.edit().remove(key).apply()
            null
        }
    }

    fun clear(key: String) = prefs.edit().remove(key).apply()

    fun clearAll() = prefs.edit().clear().apply()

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
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "campushub_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_BITS = 128
        const val PREFS_NAME = "campushub_secure"
    }
}
