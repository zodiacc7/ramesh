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
    fun hidingTheCountryCodeOnlyShortensLocalNumbers() {
        assertEquals("09121234567", PhoneNumberKeys.toDisplayNumber("+989121234567", "98", false))
        assertEquals("09121234567", PhoneNumberKeys.toDisplayNumber("00989121234567", "98", false))
        // A foreign number would be undialable without its code, so it stays as written.
        assertEquals("+4915123456789", PhoneNumberKeys.toDisplayNumber("+4915123456789", "98", false))
        // Already local, spaces kept, letters untouched.
        assertEquals("0912 123 4567", PhoneNumberKeys.toDisplayNumber("0912 123 4567", "98", false))
        assertEquals("BankMelli", PhoneNumberKeys.toDisplayNumber("BankMelli", "98", false))
        assertEquals("91000", PhoneNumberKeys.toDisplayNumber("91000", "98", false))
    }

    @Test
    fun showingTheCountryCodeChangesNothing() {
        assertEquals("+989121234567", PhoneNumberKeys.toDisplayNumber("+989121234567", "98", true))
        assertEquals("+989121234567", PhoneNumberKeys.toDisplayNumber("+989121234567", "", true))
        // No SIM country known: nothing may be guessed away.
        assertEquals("+989121234567", PhoneNumberKeys.toDisplayNumber("+989121234567", "", false))
    }

    @Test
    fun persianDigitsAreFormattedToo() {
        // The provider can hand back a number written with Persian digits.
        assertEquals("09121234567", PhoneNumberKeys.toDisplayNumber("+۹۸۹۱۲۱۲۳۴۵۶۷", "98", false))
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
