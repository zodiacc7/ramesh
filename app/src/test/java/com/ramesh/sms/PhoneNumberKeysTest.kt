package com.ramesh.sms

import com.ramesh.sms.data.util.PhoneNumberKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberKeysTest {

    @Test
    fun iranianMobileFormatsShareLookupKeys() {
        val plus = PhoneNumberKeys.keys("+98 912 123 4567")
        val trunk = PhoneNumberKeys.keys("09121234567")
        val national = PhoneNumberKeys.keys("9121234567")

        assertTrue(plus.contains("989121234567"))
        assertTrue(plus.contains("09121234567"))
        assertTrue(plus.contains("9121234567"))
        assertTrue(trunk.intersect(plus).isNotEmpty())
        assertTrue(national.intersect(plus).isNotEmpty())
    }

    @Test
    fun lookupMatchesStoredContactAcrossFormats() {
        val map = mutableMapOf<String, String>()
        PhoneNumberKeys.keys("09121234567").forEach { key ->
            map.putIfAbsent(key, "Ali")
        }

        assertEquals("Ali", PhoneNumberKeys.lookup(map, "+989121234567"))
        assertEquals("Ali", PhoneNumberKeys.lookup(map, "9121234567"))
    }

    @Test
    fun canonicalUnifiesIranianMobileFormats() {
        val expected = "989121234567"
        assertEquals(expected, PhoneNumberKeys.canonical("+989121234567"))
        assertEquals(expected, PhoneNumberKeys.canonical("09121234567"))
        assertEquals(expected, PhoneNumberKeys.canonical("9121234567"))
    }

    @Test
    fun internationalDoubleZeroPrefixMatchesPlusAndLocalIranianFormats() {
        val international = PhoneNumberKeys.keys("0098 912 123 4567")
        val plus = PhoneNumberKeys.keys("+98 912 123 4567")
        val local = PhoneNumberKeys.keys("09121234567")

        assertEquals(PhoneNumberKeys.canonical("+989121234567"), PhoneNumberKeys.canonical("00989121234567"))
        assertTrue(international.intersect(plus).isNotEmpty())
        assertTrue(international.intersect(local).isNotEmpty())

        val contacts = PhoneNumberKeys.keys("00989121234567").associateWith { "Ali" }
        assertEquals("Ali", PhoneNumberKeys.lookup(contacts, "+989121234567"))
        assertEquals("Ali", PhoneNumberKeys.lookup(contacts, "09121234567"))
    }

    @Test
    fun canonicalKeepsShortcodeAndAlphanumeric() {
        assertEquals("10001234", PhoneNumberKeys.canonical("1000-1234"))
        assertEquals("Snapp", PhoneNumberKeys.canonical(" Snapp "))
    }

    @Test
    fun toLatinDigitsConvertsPersianAndArabicDigits() {
        assertEquals("09121234567", PhoneNumberKeys.toLatinDigits("۰۹۱۲۱۲۳۴۵۶۷"))
        assertEquals("09121234567", PhoneNumberKeys.toLatinDigits("٠٩١٢١٢٣٤٥٦٧"))
        assertEquals("989121234567", PhoneNumberKeys.canonical("۰۹۱۲۱۲۳۴۵۶۷"))
    }

    @Test
    fun sanitizeAddressCleansSymbolsAndKeepsPlus() {
        assertEquals("+989121234567", PhoneNumberKeys.sanitizeAddress("+98 (912) 123-4567"))
        assertEquals("09121234567", PhoneNumberKeys.sanitizeAddress("۰۹۱۲ ۱۲۳ ۴۵۶۷"))
        assertEquals("BankMelli", PhoneNumberKeys.sanitizeAddress(" BankMelli "))
    }

    @Test
    fun callingCodeKnowsTheCountriesWeNeed() {
        assertEquals("98", PhoneNumberKeys.callingCode("ir"))
        assertEquals("98", PhoneNumberKeys.callingCode(" IR "))
        assertEquals("49", PhoneNumberKeys.callingCode("de"))
        assertEquals("", PhoneNumberKeys.callingCode("zz"))
        assertEquals("", PhoneNumberKeys.callingCode(null))
    }

    @Test
    fun isolateDirectionWrapsOnlyNonEmptyText() {
        assertEquals("", PhoneNumberKeys.isolateDirection(""))
        val wrapped = PhoneNumberKeys.isolateDirection("+989121234567")
        assertEquals('\u2066' + "+989121234567" + '\u2069', wrapped)
        // The payload survives: whatever strips or matches the number still finds it.
        assertEquals("+989121234567", wrapped.substring(1, wrapped.length - 1))
    }
}
