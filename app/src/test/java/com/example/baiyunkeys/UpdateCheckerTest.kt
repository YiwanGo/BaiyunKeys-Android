package com.example.baiyunkeys

import com.example.baiyunkeys.core.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 版本比较错了的后果是「明明有新版却不提示」或者「天天提示已经是最新」。 */
class UpdateCheckerTest {

    @Test
    fun detectsNewerPatch() {
        assertTrue(UpdateChecker.isNewer("1.6.10", "1.6.9"))
        assertTrue(UpdateChecker.isNewer("1.7.0", "1.6.9"))
        assertTrue(UpdateChecker.isNewer("2.0.0", "1.9.9"))
    }

    @Test
    fun sameVersionIsNotNewer() {
        assertFalse(UpdateChecker.isNewer("1.7.0", "1.7.0"))
        assertFalse(UpdateChecker.isNewer("v1.7.0", "1.7.0"))
        assertFalse(UpdateChecker.isNewer("1.7.0", "v1.7.0"))
    }

    @Test
    fun olderVersionIsNotNewer() {
        assertFalse(UpdateChecker.isNewer("1.6.9", "1.7.0"))
        assertFalse(UpdateChecker.isNewer("1.9.9", "2.0.0"))
    }

    /** 缺的段按 0 算，所以 1.7 和 1.7.0 是同一个版本。 */
    @Test
    fun missingSegmentsCountAsZero() {
        assertFalse(UpdateChecker.isNewer("1.7", "1.7.0"))
        assertFalse(UpdateChecker.isNewer("1.7.0", "1.7"))
        assertTrue(UpdateChecker.isNewer("1.7.1", "1.7"))
        assertTrue(UpdateChecker.isNewer("2", "1.9.9"))
    }

    /** 数字段按数值比，不是按字符串 —— "10" 要大于 "9"。 */
    @Test
    fun comparesNumericallyNotLexically() {
        assertTrue(UpdateChecker.isNewer("1.10.0", "1.9.0"))
        assertFalse(UpdateChecker.isNewer("1.9.0", "1.10.0"))
    }

    @Test
    fun parsesVersionStrippingPrefixAndSuffix() {
        assertEquals(listOf(1, 7, 0), UpdateChecker.parseVersion("v1.7.0"))
        assertEquals(listOf(1, 7, 0), UpdateChecker.parseVersion("V1.7.0"))
        assertEquals(listOf(1, 7, 0), UpdateChecker.parseVersion("  1.7.0  "))
        assertEquals(listOf(1, 7, 0), UpdateChecker.parseVersion("1.7.0-beta"))
        assertEquals(listOf(0, 1, 0), UpdateChecker.parseVersion("v0.1.0"))
    }

    /**
     * 已知局限，和 iOS 的 `parseVersion` 行为一致：
     * `-beta.3` 里的 `.3` 会被当成第四段，于是 `1.7.0-beta.3` 被判定为比 `1.7.0` **新**。
     * 按 SemVer 预发布版应该更旧。
     *
     * 实际碰不到：GitHub 的 latest release 接口本来就不返回 draft 和 prerelease。
     * 真要修得改 parseVersion 的契约，两端一起改，否则三端提示不一致。
     */
    @Test
    fun preReleaseSuffixWithDotIsTreatedAsExtraSegment() {
        assertEquals(listOf(1, 7, 0, 3), UpdateChecker.parseVersion("1.7.0-beta.3"))
        assertTrue(UpdateChecker.isNewer("1.7.0-beta.3", "1.7.0"))
    }

    @Test
    fun parsesGarbageAsEmpty() {
        assertEquals(emptyList<Int>(), UpdateChecker.parseVersion(""))
        assertEquals(emptyList<Int>(), UpdateChecker.parseVersion("nightly"))
        assertFalse(UpdateChecker.isNewer("nightly", "0.1.0"))
    }

    /** 指向安卓自己的仓库，不是 iOS 那个。 */
    @Test
    fun pointsAtAndroidRepository() {
        assertEquals("YiwanGo/BaiyunKeys-Android", UpdateChecker.REPOSITORY)
    }
}
