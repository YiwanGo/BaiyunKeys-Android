package com.example.baiyunkeys

import com.example.baiyunkeys.core.FetchMethod
import com.example.baiyunkeys.core.Prefs
import com.example.baiyunkeys.core.Theme
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 默认值和夹值区间必须和 iOS `AppStore` / 网页 `DEFAULT_PREFS` 对得上。 */
class PrefsTest {

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun defaultsMatchOtherPlatforms() {
        val prefs = Prefs()

        assertTrue(prefs.hideSensitive)
        assertTrue(prefs.haptics)
        assertFalse(prefs.quickUnlock)
        assertFalse(prefs.unlockOnResume)
        assertFalse(prefs.autoUnlockOnForeground)
        assertTrue(prefs.autoRetry)
        assertEquals(5, prefs.autoRetryCount)
        assertEquals(10, prefs.scanTimeout)
        assertEquals(Theme.AUTO, prefs.theme)
        assertTrue(prefs.saveHistory)
        assertTrue(prefs.showLogsExpanded)
        assertTrue(prefs.showHistoryExpanded)
        assertFalse(prefs.requireBiometric)
        assertTrue(prefs.autoCheckUpdate)
        assertEquals(0L, prefs.lastUpdateCheckAt)
        assertFalse(prefs.updateBadge)
        assertFalse(prefs.elderMode)
        assertFalse(prefs.showAutoFetch)
        assertEquals(0L, prefs.showAutoFetchAt)
        assertEquals(FetchMethod.OPENID, prefs.fetchMethod)
        assertEquals("", prefs.openId)
    }

    @Test
    fun clampsRetryCountIntoRange() {
        assertEquals(1, Prefs(autoRetryCount = 0).clamped().autoRetryCount)
        assertEquals(1, Prefs(autoRetryCount = -5).clamped().autoRetryCount)
        assertEquals(20, Prefs(autoRetryCount = 99).clamped().autoRetryCount)
        assertEquals(7, Prefs(autoRetryCount = 7).clamped().autoRetryCount)
    }

    @Test
    fun clampsScanTimeoutIntoRange() {
        assertEquals(3, Prefs(scanTimeout = 1).clamped().scanTimeout)
        assertEquals(60, Prefs(scanTimeout = 600).clamped().scanTimeout)
        assertEquals(15, Prefs(scanTimeout = 15).clamped().scanTimeout)
    }

    @Test
    fun clampsTrimsOpenIdAndFloorsTimestamp() {
        val cleaned = Prefs(openId = "  abc123  ", showAutoFetchAt = -1).clamped()

        assertEquals("abc123", cleaned.openId)
        assertEquals(0L, cleaned.showAutoFetchAt)
    }

    @Test
    fun maxAttemptsHonoursAutoRetrySwitch() {
        assertEquals(5, Prefs().maxAttempts)
        assertEquals(1, Prefs(autoRetry = false, autoRetryCount = 9).maxAttempts)
        assertEquals(9, Prefs(autoRetryCount = 9).maxAttempts)
    }

    @Test
    fun scanTimeoutConvertsToMillis() {
        assertEquals(10_000L, Prefs().scanTimeoutMs)
        assertEquals(30_000L, Prefs(scanTimeout = 30).scanTimeoutMs)
    }

    @Test
    fun autoFetchNeverExpiresWhileHidden() {
        val now = 10L * Prefs.AUTO_FETCH_TTL_MS
        assertFalse(Prefs(showAutoFetch = false, showAutoFetchAt = 1).autoFetchExpired(now))
        assertFalse(Prefs(showAutoFetch = true, showAutoFetchAt = 0).autoFetchExpired(now))
    }

    @Test
    fun autoFetchExpiresAfterTtl() {
        val openedAt = 1_000_000L
        val prefs = Prefs(showAutoFetch = true, showAutoFetchAt = openedAt)

        assertFalse(prefs.autoFetchExpired(openedAt + Prefs.AUTO_FETCH_TTL_MS))
        assertTrue(prefs.autoFetchExpired(openedAt + Prefs.AUTO_FETCH_TTL_MS + 1))
    }

    /** 序列化名要和网页的 localStorage 值一致，方便以后真要互导。 */
    @Test
    fun enumsSerialiseWithWebNames() {
        val encoded = json.encodeToString(Prefs.serializer(), Prefs())

        assertTrue(encoded.contains("\"theme\":\"auto\""))
        assertTrue(encoded.contains("\"fetchMethod\":\"openid\""))
        assertTrue(
            json.encodeToString(Prefs.serializer(), Prefs(theme = Theme.DARK))
                .contains("\"theme\":\"dark\"")
        )
        assertTrue(
            json.encodeToString(Prefs.serializer(), Prefs(fetchMethod = FetchMethod.OPENID))
                .contains("\"fetchMethod\":\"openid\"")
        )
    }

    @Test
    fun serialisationRoundTrips() {
        val original = Prefs(
            hideSensitive = false,
            autoRetryCount = 12,
            scanTimeout = 45,
            theme = Theme.LIGHT,
            fetchMethod = FetchMethod.OPENID,
            openId = "abc",
            elderMode = true,
        )
        val decoded = json.decodeFromString(Prefs.serializer(), json.encodeToString(Prefs.serializer(), original))

        assertEquals(original, decoded)
    }

    /** 旧版本存下来的 JSON 缺字段时，必须回落到默认值而不是解析失败。 */
    @Test
    fun decodesPartialJsonUsingDefaults()  {
        val decoded = json.decodeFromString(Prefs.serializer(), """{"autoRetryCount":99}""").clamped()

        assertEquals(20, decoded.autoRetryCount)
        assertEquals(10, decoded.scanTimeout)
        assertTrue(decoded.hideSensitive)
        assertEquals(Theme.AUTO, decoded.theme)
    }

    /** 未来版本多出来的字段不能把老版本读崩。 */
    @Test
    fun ignoresUnknownKeys() {
        val decoded = json.decodeFromString(
            Prefs.serializer(),
            """{"scanTimeout":20,"somethingFromTheFuture":true}""",
        )

        assertEquals(20, decoded.scanTimeout)
    }
}
