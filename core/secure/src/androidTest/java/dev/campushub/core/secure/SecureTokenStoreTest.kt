package dev.campushub.core.secure

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Keystore 相关行为只能真机验证（JVM 上没有 AndroidKeyStore）。
 *
 * 这些用例存在的原因很具体：Android 13 起禁止调用方自带 IV，
 * 代码里传 GCMParameterSpec 会在 `Cipher.init` 抛
 * `InvalidAlgorithmParameterException: Caller-provided IV not permitted`，
 * 表现是「点登录直接闪退」。编译期完全看不出来。
 *
 * 跑法：./gradlew :core:secure:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class SecureTokenStoreTest {

    private lateinit var store: SecureTokenStore

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        store = SecureTokenStore(ctx)
        store.clearAll()
    }

    @After
    fun tearDown() {
        store.clearAll()
    }

    @Test
    fun 加密解密往返一致() {
        val saved = store.save("k1", "token-abc-123")
        assertTrue(
            "保存失败：${saved.exceptionOrNull()}",
            saved.isSuccess,
        )
        assertEquals("token-abc-123", store.read("k1"))
    }

    @Test
    fun 中文与特殊字符也能往返() {
        val value = "中文 token+符号/=?&特殊字符"
        assertTrue(store.save("k2", value).isSuccess)
        assertEquals(value, store.read("k2"))
    }

    @Test
    fun 空值等同删除() {
        assertTrue(store.save("k3", "xxx").isSuccess)
        assertTrue(store.save("k3", "").isSuccess)
        assertNull(store.read("k3"))
    }

    @Test
    fun 同一明文两次加密结果不同() {
        // 若相同说明 IV 被复用，GCM 下这是严重安全问题
        assertTrue(store.save("k4", "same-value").isSuccess)
        val first = store.read("k4")
        assertTrue(store.save("k4", "same-value").isSuccess)
        val second = store.read("k4")
        assertEquals("same-value", first)
        assertEquals("same-value", second)

        // 直接比较底层密文
        val prefs = InstrumentationRegistry.getInstrumentation()
            .targetContext.getSharedPreferences("campushub_secure", 0)
        assertTrue(store.save("k5", "same-value").isSuccess)
        val c1 = prefs.getString("k5", null)
        assertTrue(store.save("k5", "same-value").isSuccess)
        val c2 = prefs.getString("k5", null)
        assertNotEquals("IV 不能复用", c1, c2)
    }

    @Test
    fun 损坏的密文不会抛异常() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.getSharedPreferences("campushub_secure", 0)
            .edit().putString("k6", "这不是合法的密文格式").commit()
        assertNull("坏数据应当被当作未登录", store.read("k6"))
    }

    @Test
    fun 自检通过() {
        val r = store.selfTest()
        assertTrue("自检失败：${r.exceptionOrNull()}", r.isSuccess)
    }
}
