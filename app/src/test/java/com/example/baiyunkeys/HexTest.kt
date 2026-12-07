package com.example.baiyunkeys

import com.example.baiyunkeys.core.Hex
import com.example.baiyunkeys.core.hexSlice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 断言逐条取自网页版 test/index.html 的「Hex 工具」一组。 */
class HexTest {

    @Test
    fun normalizePadsOddLength() {
        assertEquals("0ABC", Hex.normalize("abc"))
    }

    @Test
    fun normalizeDropsIllegalChars() {
        assertEquals("AABBCC", Hex.normalize("AA:BB-CC"))
    }

    @Test
    fun reversedPairsSwapsByteOrder() {
        assertEquals("CCBBAA", Hex.reversedPairs("AABBCC"))
    }

    @Test
    fun asciiEncodesLowByte() {
        assertEquals("4142", Hex.ascii("AB"))
    }

    @Test
    fun formatMacInsertsColons() {
        assertEquals("AA:BB:CC:DD:EE:FF", Hex.formatMac("aabbccddeeff"))
    }

    @Test
    fun formatMacLeavesUnusableInputAlone() {
        assertEquals("AA:BB", Hex.formatMac("aa:bb"))
    }

    @Test
    fun isValidMacAcceptsSixGroups() {
        assertTrue(Hex.isValidMac("AA:BB:CC:DD:EE:FF"))
    }

    @Test
    fun isValidMacRejectsMissingGroup() {
        assertFalse(Hex.isValidMac("AA:BB:CC:DD:EE"))
    }

    @Test
    fun isValidKeyAcceptsSixteenChars() {
        assertTrue(Hex.isValidKey("0123456789ABCDEF"))
    }

    @Test
    fun isValidKeyRejectsTooShort() {
        assertFalse(Hex.isValidKey("0123456789ABCD"))
    }

    @Test
    fun isValidKeyRejectsOddLength() {
        assertFalse(Hex.isValidKey("0123456789ABCDEFA"))
    }

    @Test
    fun hexSliceTakesByCharPosition() {
        assertEquals("45", "0123456789".hexSlice(4, 2))
    }

    @Test
    fun hexSliceClampsInsteadOfThrowing() {
        assertEquals("", "0123".hexSlice(9, 2))
        assertEquals("23", "0123".hexSlice(2, 8))
    }

    @Test
    fun byteAtReturnsZeroForNonHex() {
        assertEquals(0, Hex.byteAt("ZZ", 0))
    }

    @Test
    fun bytesAndHexRoundTrip() {
        val hex = "A5140500112233445566778899AA5A"
        assertEquals(hex, Hex.hexFromBytes(Hex.bytesFromHex(hex)))
    }
}
