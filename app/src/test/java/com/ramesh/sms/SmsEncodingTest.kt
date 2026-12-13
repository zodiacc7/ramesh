package com.ramesh.sms

import com.ramesh.sms.util.SmsEncoding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The counter under the compose field used to divide the typed length by 160 (or 70) no matter how
 * long the message was. These tests pin the two things that were wrong: the header room a
 * concatenated message loses (153 septets / 67 characters instead of 160 / 70), and the GSM-7
 * extension characters that are charged two septets.
 */
class SmsEncodingTest {

  // ---- plain GSM-7, single segment ----

  @Test
  fun emptyTextStillCostsOneSegment() {
    val plan = SmsEncoding.plan("")

    assertEquals(0, plan.units)
    assertEquals(1, plan.segments)
    assertEquals(160, plan.segmentCapacity)
    assertEquals(160, plan.remaining)
  }

  @Test
  fun asciiUsesOneSeptetPerCharacter() {
    val plan = SmsEncoding.plan("Hello World 123")

    assertFalse(plan.isUnicode)
    assertEquals(15, plan.units)
    assertEquals(1, plan.segments)
    assertEquals(145, plan.remaining)
  }

  @Test
  fun exactlyOneHundredSixtySeptetsStillFitOneSegment() {
    val plan = SmsEncoding.plan("a".repeat(160))

    assertFalse(plan.isUnicode)
    assertEquals(160, plan.units)
    assertEquals(1, plan.segments)
    assertEquals(0, plan.remaining)
  }

  @Test
  fun tabAndBacktickAreNotInGsm7() {
    assertTrue(SmsEncoding.plan("`").isUnicode)
    assertTrue(SmsEncoding.plan("\t").isUnicode)
    assertTrue(SmsEncoding.plan("emoji 😀 here").isUnicode)
  }

  @Test
  fun accentedLatinAndGreekCapitalsStayInGsm7() {
    val accents = SmsEncoding.plan("ÄÖÑÜ§àéèùìòÇØÅÆæß")
    val greek = SmsEncoding.plan("ΔΦΓΛΩΠΨΣΘΞ")

    assertFalse(accents.isUnicode)
    assertEquals(17, accents.units)
    assertFalse(greek.isUnicode)
    assertEquals(10, greek.units)
  }

  // ---- GSM-7 concatenated: 153 septets per segment, not 160 ----

  @Test
  fun secondGsm7SegmentHolds153Septets() {
    assertEquals(2, SmsEncoding.plan("a".repeat(161)).segments)
    assertEquals(2, SmsEncoding.plan("a".repeat(306)).segments)
    assertEquals(3, SmsEncoding.plan("a".repeat(307)).segments)
  }

  @Test
  fun gsm7BoundariesFollow153() {
    assertEquals(14, SmsEncoding.plan("a".repeat(14 * 153)).segments)
    assertEquals(15, SmsEncoding.plan("a".repeat(14 * 153 + 1)).segments)
    assertEquals(10, SmsEncoding.plan("a".repeat(1400)).segments)
  }

  @Test
  fun gsm7CapacityShownIsTheSegmentSize() {
    val single = SmsEncoding.plan("a".repeat(100))
    val split = SmsEncoding.plan("a".repeat(200))

    assertEquals(160, single.segmentCapacity)
    assertEquals(153, split.segmentCapacity)
    assertEquals(1, single.segments)
    assertEquals(2, split.segments)
    // 200 septets occupy two 153-septet slots: 306 - 200 left before a third message.
    assertEquals(106, split.remaining)
  }

  // ---- GSM-7 extension table: the escape costs a second septet ----

  @Test
  fun extensionCharactersCostTwoSeptets() {
    // 80 braces are exactly one segment; 81 of them no longer are.
    assertEquals(160, SmsEncoding.plan("{".repeat(80)).units)
    assertEquals(1, SmsEncoding.plan("{".repeat(80)).segments)
    assertEquals(162, SmsEncoding.plan("{".repeat(81)).units)
    assertEquals(2, SmsEncoding.plan("{".repeat(81)).segments)
  }

  @Test
  fun everyEscapedCharacterIsCounted() {
    val plan = SmsEncoding.plan("^{}[]~|€\\")

    assertFalse(plan.isUnicode)
    assertEquals(9, plan.characters)
    assertEquals(18, plan.units)
  }

  // ---- UCS-2 (Persian): 70 characters, then 67 ----

  @Test
  fun persianSwitchesToUnicode() {
    val plan = SmsEncoding.plan("سلام دنیا")

    assertTrue(plan.isUnicode)
    assertEquals(9, plan.units)
    assertEquals(1, plan.segments)
    assertEquals(70, plan.segmentCapacity)
    assertEquals(61, plan.remaining)
  }

  @Test
  fun exactlySeventyUnicodeCharactersFitOneSegment() {
    val plan = SmsEncoding.plan("ی".repeat(70))

    assertTrue(plan.isUnicode)
    assertEquals(70, plan.units)
    assertEquals(1, plan.segments)
    assertEquals(0, plan.remaining)
  }

  @Test
  fun secondUnicodeSegmentHolds67Characters() {
    assertEquals(2, SmsEncoding.plan("ی".repeat(71)).segments)
    assertEquals(2, SmsEncoding.plan("ی".repeat(134)).segments)
    assertEquals(3, SmsEncoding.plan("ی".repeat(135)).segments)
    assertEquals(67, SmsEncoding.plan("ی".repeat(71)).segmentCapacity)
  }

  @Test
  fun longPersianMessageCostsThreeSegments() {
    val plan = SmsEncoding.plan("ی".repeat(160))

    assertTrue(plan.isUnicode)
    assertEquals(3, plan.segments)
    assertEquals(67, plan.segmentCapacity)
  }

  @Test
  fun mixedPersianAndLatinCountsEverythingAsUnicode() {
    // The digits do not rescue the message back into GSM-7: one unsupported character is enough.
    val plan = SmsEncoding.plan("کد 12345 است")

    assertTrue(plan.isUnicode)
    assertEquals(12, plan.units)
    assertEquals(1, plan.segments)
  }

  @Test
  fun onePersianLetterInALongLatinMessageMakesItAllUnicode() {
    val plan = SmsEncoding.plan("a".repeat(150) + "ی")

    assertTrue(plan.isUnicode)
    assertEquals(151, plan.units)
    assertEquals(3, plan.segments)
  }

  @Test
  fun zeroWidthJoinerCountsAsACharacter() {
    // "می‌رم" — the ZWNJ is invisible but it does occupy a slot.
    val plan = SmsEncoding.plan("می\u200Cرم")

    assertTrue(plan.isUnicode)
    assertEquals(5, plan.units)
  }

  @Test
  fun astralCharactersUseTwoUnicodeUnits() {
    val plan = SmsEncoding.plan("😀")

    assertTrue(plan.isUnicode)
    assertEquals(2, plan.units)
    assertEquals(1, plan.segments)
  }

  // ---- what the counter has to keep promising ----

  @Test
  fun typicalPersianOtpSmsStaysOneSegment() {
    val otp = "کد تأیید شما 123456 است. این کد را در اختیار دیگران قرار ندهید."

    assertEquals(1, SmsEncoding.plan(otp).segments)
  }

  @Test
  fun addingACharacterNeverBuysFewerSegments() {
    var lastGsm = 0
    var lastPersian = 0
    for (length in 1..700) {
      val gsm = SmsEncoding.plan("a".repeat(length)).segments
      val persian = SmsEncoding.plan("ی".repeat(length)).segments
      assertTrue("gsm7 went backwards at $length", gsm >= lastGsm)
      assertTrue("ucs2 went backwards at $length", persian >= lastPersian)
      lastGsm = gsm
      lastPersian = persian
    }
    // Seven hundred latin characters cost five messages: 160 only pays for the first one, every
    // later slot is 153 because the concatenation header lives inside the payload.
    assertEquals(5, SmsEncoding.plan("a".repeat(700)).segments)
  }

  @Test
  fun segmentCountMatchesCapacityTimesSegments() {
    for (length in 0..1000) {
      val plan = SmsEncoding.plan("ی".repeat(length))
      val capacity = if (plan.segments == 1) 70 else 67
      assertTrue(
        "length $length reported as ${plan.segments} segments",
        plan.units <= plan.segments * capacity &&
            (plan.segments == 1 || plan.units > (plan.segments - 1) * capacity),
      )
    }
  }
}
