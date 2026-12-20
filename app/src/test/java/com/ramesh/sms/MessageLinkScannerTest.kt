package com.ramesh.sms

import com.ramesh.sms.data.util.MessageLinkScanner
import com.ramesh.sms.data.util.MessageSpan
import com.ramesh.sms.data.util.findOtpHighlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The spans the bubble menu turns into tappable links, and the code range it highlights. */
class MessageLinkScannerTest {

    private fun spans(body: String) = MessageLinkScanner.scan(body)

    @Test
    fun `a url is tappable and keeps its own text`() {
        val body = "مشاهدهٔ قبض: https://bill.example.ir/pay?id=42"
        val span = spans(body).single { it.kind == MessageSpan.Kind.URL }

        assertEquals("https://bill.example.ir/pay?id=42", span.value)
        assertEquals("https://bill.example.ir/pay?id=42", body.substring(span.start, span.end))
    }

    @Test
    fun `trailing sentence punctuation is not part of the link`() {
        val body = "برای جزئیات به https://adliran-sana.xyz/app مراجعه کنید."
        val span = spans(body).single { it.kind == MessageSpan.Kind.URL }

        assertEquals("https://adliran-sana.xyz/app", span.value)
    }

    @Test
    fun `a bare www host is promoted to https`() {
        val span = spans("سایت ما www.ramesh.ir").single { it.kind == MessageSpan.Kind.URL }

        assertEquals("https://www.ramesh.ir", span.value)
    }

    @Test
    fun `a full mobile number becomes a dialable span`() {
        val body = "تماس با پشتیبانی: ۰۹۱۲ ۱۲۳ ۴۵۶۷"
        val span = spans(body).single { it.kind == MessageSpan.Kind.PHONE }

        assertEquals("09121234567", span.value)
    }

    @Test
    fun `an international number keeps its plus`() {
        val span = spans("Call +98 912 123 4567 now").single { it.kind == MessageSpan.Kind.PHONE }

        assertEquals("+989121234567", span.value)
    }

    @Test
    fun `short codes and amounts are not phone numbers`() {
        assertTrue(spans("موجودی: 500000 تومان").none { it.kind == MessageSpan.Kind.PHONE })
        assertTrue(spans("از شمارهٔ 1000").none { it.kind == MessageSpan.Kind.PHONE })
    }

    @Test
    fun `a card number is not dialed`() {
        assertTrue(spans("کارت 6037 9977 1234 5678").none { it.kind == MessageSpan.Kind.PHONE })
    }

    @Test
    fun `a jalali date is recognised`() {
        val span = spans("جلسه 1404/03/23 ساعت ۱۰").single { it.kind == MessageSpan.Kind.DATE }

        assertEquals("1404/03/23", span.value)
    }

    @Test
    fun `a date inside a url does not become a date span`() {
        val found = spans("https://example.com/1404/03/23/report")

        assertEquals(1, found.size)
        assertEquals(MessageSpan.Kind.URL, found.single().kind)
    }

    @Test
    fun `a phone-looking tail of a url does not become a phone span`() {
        val found = spans("https://t.me/joinchat/9891212345")

        assertEquals(1, found.size)
        assertEquals(MessageSpan.Kind.URL, found.single().kind)
    }

    @Test
    fun `spans are sorted and do not overlap`() {
        val found = spans("کد ۱۲۳۴۵۶ را به 09121234567 بدهید یا به https://x.ir/1404/03/23 بروید")

        assertEquals(found.sortedBy { it.start }, found)
        found.zipWithNext().forEach { (a, b) ->
            assertTrue("span ${a.start}..${a.end} overlaps ${b.start}..${b.end}", a.end <= b.start)
        }
    }

    @Test
    fun `a blank body has no spans`() {
        assertTrue(spans("   ").isEmpty())
    }

    @Test
    fun `the otp highlight points at the code inside the body`() {
        val body = "رمز پویا: ۴۸۲۹۱۳\nمبلغ: ۵۰۰۰۰ تومان"
        val highlight = findOtpHighlight(body) { "482913" }

        assertEquals("482913", highlight?.code)
        assertEquals("۴۸۲۹۱۳", body.substring(highlight!!.start, highlight.end))
    }

    @Test
    fun `a latin code is highlighted in place`() {
        val body = "Your verification code is 482913"
        val highlight = findOtpHighlight(body) { "482913" }

        assertEquals("482913", body.substring(highlight!!.start, highlight.end))
    }

    @Test
    fun `a body without a code has no highlight`() {
        assertNull(findOtpHighlight("سلام علی جان") { null })
    }

    // M9/M10: the underline the bubble draws. A code is a span of its own, and because it is found
    // before the phone pass it copies instead of dialing.

    @Test
    fun `a one time code becomes an otp span`() {
        val body = "رمز تأیید: ۸۴۲۱۹۱"
        val otp = spans(body).single { it.kind == MessageSpan.Kind.OTP }

        assertEquals("842191", otp.value)
        assertEquals("۸۴۲۱۹۱", body.substring(otp.start, otp.end))
    }

    @Test
    fun `a code with a keyword is not also a phone number`() {
        val found = spans("کد ورود 482913")

        assertEquals(listOf(MessageSpan.Kind.OTP), found.map { it.kind })
    }

    @Test
    fun `a long number with a keyword stays a phone number`() {
        // Seven or more digits is a number, not a code: the detector only accepts four to eight
        // digits near a keyword, so this one keeps its dial action.
        val found = spans("شمارهٔ پشتیبانی 09121234567")

        assertEquals(listOf(MessageSpan.Kind.PHONE), found.map { it.kind })
    }

    @Test
    fun `a link and a number in one body both stay tappable`() {
        val body = "مبلغ را از https://pay.example.ir/checkout?id=7 بپردازید یا با ۰۲۱ ۱۲۳ ۴۵۶۷ تماس بگیرید"
        val kinds = spans(body).map { it.kind }

        assertTrue(kinds.contains(MessageSpan.Kind.URL))
        assertTrue(kinds.contains(MessageSpan.Kind.PHONE))
    }

    @Test
    fun `a date keeps its own span and is never an otp`() {
        val found = spans("جلسه 1404/03/23 ساعت ۱۰")

        assertEquals(listOf(MessageSpan.Kind.DATE), found.map { it.kind })
    }

    @Test
    fun `a code typed in latin digits is underlined in place`() {
        val body = "Your verification code is 482913"
        val otp = spans(body).single { it.kind == MessageSpan.Kind.OTP }

        assertEquals("482913", body.substring(otp.start, otp.end))
    }

    @Test
    fun `an amount is not a code and not a phone`() {
        val found = spans("مبلغ ۵۰۰۰۰ تومان از حساب شما کسر شد")

        assertTrue(found.isEmpty())
    }

    // The cases from real messages, one test each.

    @Test
    fun `a support ticket code is copied whole, dashes included`() {
        val body = "کاربر گرامی درخواست شما با شماره PAY-14332557-Y4C2P9  در سامانه پشتیبانی اسنپ‌پی ثبت شد."
        val code = spans(body).single { it.kind == MessageSpan.Kind.CODE }

        assertEquals("PAY-14332557-Y4C2P9", body.substring(code.start, code.end))
        assertEquals("PAY-14332557-Y4C2P9", code.value)
    }

    @Test
    fun `a courier tracking number is copyable and not dialable`() {
        val body = "از ساعت 16:45 تا 19:45 براي توزيع مرسوله: 048920525655110690008221 مراجعه می نماید."
        val found = spans(body)

        assertTrue("a date-time must not become a number: $found",
            found.none { it.kind == MessageSpan.Kind.PHONE })
        val code = found.single { it.kind == MessageSpan.Kind.CODE }
        assertEquals("048920525655110690008221", body.substring(code.start, code.end))
    }

    @Test
    fun `a day-first date with a clock is one date span`() {
        val span = spans("تاریخ 10-09-1405 16:26 اعلام شد").single { it.kind == MessageSpan.Kind.DATE }

        assertEquals("10-09-1405 16:26", span.value)
    }

    @Test
    fun `a day-first date in persian digits is a date`() {
        val span = spans("تاریخ ۱۴۰۵-۰۹-۱۰").single { it.kind == MessageSpan.Kind.DATE }

        assertEquals("1405-09-10", span.value)
    }

    @Test
    fun `ussd codes are their own kind, so they are dialed not called`() {
        val found = spans("کد دستوری #21*1000* یا *100# را بزنید")

        assertEquals(
            listOf(MessageSpan.Kind.USSD, MessageSpan.Kind.USSD),
            found.map { it.kind }
        )
        assertEquals(listOf("#21*1000*", "*100#"), found.map { it.value })
    }

    @Test
    fun `a link without a scheme is found`() {
        val span = spans("لینک: l.snpp.link/ewpa3").single { it.kind == MessageSpan.Kind.URL }

        assertEquals("https://l.snpp.link/ewpa3", span.value)
    }

    @Test
    fun `a pasted markdown link does not swallow its brackets`() {
        val found = spans("[l.snpp.link/ewpa3](http://l.snpp.link/ewpa3)")

        assertEquals(listOf("https://l.snpp.link/ewpa3", "http://l.snpp.link/ewpa3"), found.map { it.value })
    }

    @Test
    fun `a survey link with a query is found whole`() {
        val body = "survey.porsline.ir/s/LRI2u51o?waybill=101134199784"
        val span = spans(body).single { it.kind == MessageSpan.Kind.URL }

        assertEquals("https://$body", span.value)
    }

    @Test
    fun `a promo code on its own line is copyable`() {
        val body = "200 هزارتومن تخفیف از گردونه اسنپ‌شاپ\n\nکد:\n\nbf200acbnzGJLo5\n\nمهلت تا 9آذر"
        val code = spans(body).single { it.kind == MessageSpan.Kind.CODE }

        assertEquals("bf200acbnzGJLo5", code.value)
    }

    @Test
    fun `a promo code glued to its label is copied without the label`() {
        val body = "کد:bf200acbnzGJLo5"
        val code = spans(body).single { it.kind == MessageSpan.Kind.CODE }

        assertEquals("bf200acbnzGJLo5", code.value)
    }

    @Test
    fun `ordinary words are not codes`() {
        assertTrue(spans("سلام، خوبی؟ فردا ساعت 5 می‌بینمت.").isEmpty())
        assertTrue(spans("موجودی: 500000 تومان کسر شد").isEmpty())
    }

    @Test
    fun `a card number is copyable rather than dialable`() {
        val found = spans("شماره کارت 6037 9977 1234 5678")

        assertTrue(found.none { it.kind == MessageSpan.Kind.PHONE })
        assertEquals("6037997712345678", found.single { it.kind == MessageSpan.Kind.CODE }.value)
    }

    // Reported on 1.2.0.02: things that were underlined by mistake, or read as phone numbers.

    @Test
    fun `a reply keyword with a number on it is not a code`() {
        assertTrue(spans("لغو11").isEmpty())
    }

    @Test
    fun `a persian word glued to an amount is not a code`() {
        assertTrue(spans("مبلغ2563320").isEmpty())
        assertTrue(spans("30روزه").isEmpty())
    }

    @Test
    fun `a transfer amount is neither a code nor a phone number`() {
        assertTrue(spans("واریز30,000,000").isEmpty())
        assertTrue(spans("موجودی حساب شما 2,563,320 ریال است").isEmpty())
    }

    @Test
    fun `a duration is not a phone number`() {
        assertTrue(spans("حتما 5 دقیقه فرصت دارید").isEmpty())
    }

    @Test
    fun `a plain amount without separators is not a phone number`() {
        assertTrue(spans("مبلغ 2563320 ریال کسر شد").none { it.kind == MessageSpan.Kind.PHONE })
    }

    @Test
    fun `a real mobile number is still dialable`() {
        val span = spans("لطفا با شماره 09121234567 تماس بگیرید").single { it.kind == MessageSpan.Kind.PHONE }

        assertEquals("09121234567", span.value)
    }

    @Test
    fun `a landline with spaces is still dialable`() {
        val span = spans("تماس: ۰۲۱ ۱۲۳ ۴۵۶۷").single { it.kind == MessageSpan.Kind.PHONE }

        assertEquals("0211234567", span.value)
    }

    @Test
    fun `a promo code with an english word is still copyable`() {
        val code = spans("کد تخفیف: SAVE20 را وارد کنید").single { it.kind == MessageSpan.Kind.CODE }

        assertEquals("SAVE20", code.value)
    }

    // Reported on 1.2.0.03.

    @Test
    fun `an amount with its unit glued on is not underlined`() {
        assertTrue(spans("2,000,000ریال").isEmpty())
        assertTrue(spans("100000تومان").isEmpty())
    }

    @Test
    fun `an amount with a space before its unit is not underlined`() {
        assertTrue(spans("مبلغ 100000 تومان شد").isEmpty())
    }

    @Test
    fun `a seven digit landline starting with zero is dialable`() {
        val span = spans("شماره: 0219696").single { it.kind == MessageSpan.Kind.PHONE }

        assertEquals("0219696", span.value)
    }

    @Test
    fun `a short number without a leading zero is still not dialable`() {
        assertTrue(spans("تماس 9696").none { it.kind == MessageSpan.Kind.PHONE })
    }

    @Test
    fun `a long number glued to a Persian word is copied as the number alone`() {
        val found = spans("مرسوله123456789789665552215452").single()
        assertEquals(MessageSpan.Kind.CODE, found.kind)
        assertEquals("123456789789665552215452", found.value)
    }

    @Test
    fun `a long tracking number is still a code and a mobile number is still a number`() {
        assertEquals(
            MessageSpan.Kind.CODE,
            spans("مرسوله: 048920525655110690008221").single().kind
        )
        assertEquals(
            "09121234567",
            spans("با 09121234567 تماس بگیرید").single { it.kind == MessageSpan.Kind.PHONE }.value
        )
    }

    @Test
    fun `an amount is not underlined whatever script its unit is written in`() {
        // "ريال" with the Arabic yeh and "تومان" with the Persian one: the rule is the script, not
        // a list of currency words.
        assertTrue(spans("2,000,000ريال").isEmpty())
        assertTrue(spans("100000تومان").isEmpty())
        assertTrue(spans("100000 ريال").isEmpty())
        assertTrue(spans("2,000,000ریال").isEmpty())
    }

    @Test
    fun `an ascii code next to an amount is still copyable`() {
        val body = "کد پیگیری AB12CD دارد و مبلغ 100000تومان است"
        val codes = spans(body).filter { it.kind == MessageSpan.Kind.CODE }

        assertEquals(listOf("AB12CD"), codes.map { it.value })
    }
}
