package com.ramesh.sms

import com.ramesh.sms.data.model.FilterAction
import com.ramesh.sms.data.model.PredefinedRules
import com.ramesh.sms.engine.SmsFilterEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsFilterEngineTest {

    @Test
    fun testRegexPlaygroundPatternMatching() {
        val pattern = "(لغو\\s*(11|۱۱)|تخفیف|وام\\s*فوری)"
        val sampleSpam = "مشترک گرامی، ۵۰ درصد تخفیف ویژه خرید اینترنت برای شما فعال شد. جهت انصراف لغو ۱۱ را ارسال فرمایید."

        val result = SmsFilterEngine.testPattern(pattern, isRegex = true, sampleText = sampleSpam)

        assertTrue(result.isValid)
        assertTrue(result.isMatch)
        assertTrue(result.matchedSubstrings.isNotEmpty())
    }

    @Test
    fun testNonSpamNormalSmsPassThrough() {
        val pattern = "(لغو\\s*(11|۱۱)|تخفیف|وام\\s*فوری)"
        val normalSms = "سلام علی جان، عصر ساعت ۶ جلسه داریم دفتر."

        val result = SmsFilterEngine.testPattern(pattern, isRegex = true, sampleText = normalSms)

        assertTrue(result.isValid)
        assertFalse(result.isMatch)
        assertTrue(result.matchedSubstrings.isEmpty())
    }

    @Test
    fun testCommercialShortcodeRegex() {
        val rule = PredefinedRules.getDefaultRules().first { it.id == -1L }
        val testPromoSenders = listOf("10001234", "20005678", "30009999", "50001000", "90008888", "010001234", "+9810001234")

        testPromoSenders.forEach { sender ->
            val result = SmsFilterEngine.testPattern(rule.pattern, isRegex = true, sampleText = sender)
            assertTrue("Expected sender $sender to match commercial promo rule", result.isMatch)
        }

        val regularPhone = "+989121234567"
        val regularResult = SmsFilterEngine.testPattern(rule.pattern, isRegex = true, sampleText = regularPhone)
        assertFalse("Expected personal phone $regularPhone NOT to match commercial promo rule", regularResult.isMatch)
    }

    @Test
    fun testPhishingLinkDetection() {
        val rule = PredefinedRules.getDefaultRules().first { it.id == -7L }
        val phishingSms = "سامانه ثنا: ابلاغیه جدید با موضوع شکایت حقوقی صادر شد. مشاهده و پیگیری: https://adliran-sana.xyz/app.apk"

        val result = SmsFilterEngine.testPattern(rule.pattern, isRegex = true, sampleText = phishingSms)
        assertTrue("Expected fake judicial link to be flagged as spam", result.isMatch)
    }

    @Test
    fun testMonthlyDiscountsRegex() {
        val rule = PredefinedRules.getDefaultRules().first { it.id == -8L }
        val sample1 = "بسته تخفیف ماهیانه اینترنت همراه اول با ۵۰ درصد تخفیف فعال شد."
        val sample2 = "پیشنهاد ماهانه ویژه خرید از فروشگاه"
        val sample3 = "سلام ماهان جان، خوبی؟" // Normal name "ماهان" should NOT match

        assertTrue("Expected sample1 to match monthly discount rule", SmsFilterEngine.testPattern(rule.pattern, true, sample1).isMatch)
        assertTrue("Expected sample2 to match monthly discount rule", SmsFilterEngine.testPattern(rule.pattern, true, sample2).isMatch)
        assertFalse("Expected normal name 'ماهان' NOT to match", SmsFilterEngine.testPattern(rule.pattern, true, sample3).isMatch)
    }

    @Test
    fun testOtpVerificationAllowlistPresets() {
        val otpRules = PredefinedRules.getDefaultRules().filter { it.id in listOf(-101L, -102L, -103L) }

        val testSamples = listOf(
            "کد ورود شما به اسنپ: 481923",
            "کد تایید: 829104",
            "کد فعالسازی حساب کاربری: 554201",
            "بانک ملت: رمز دوم یکبار مصرف (پویا) شما: 981240",
            "بانک سامان: رمز پویا برای خرید اینترنتی: 618293",
            "کد: 182390 جهت احراز هویت",
            "Your login verification code is 491029",
            "Snap OTP code: 991823"
        )

        testSamples.forEach { sample ->
            val matched = otpRules.any { rule ->
                SmsFilterEngine.testPattern(rule.pattern, rule.isRegex, sample).isMatch
            }
            assertTrue("Expected sample '$sample' to match at least one OTP allowlist rule", matched)
        }
    }

    @Test
    fun testAllowlistPriorityOverBlocklistAndCommercialShortcodes() {
        val rules = PredefinedRules.getDefaultRules()

        // Message from commercial shortcode 10001234 (normally flagged as SPAM by shortcode rule -1)
        // but containing an OTP code
        val otpShortcodeSms = "کد ورود شما به اپلیکیشن: 918234. تخفیف خرید اول نیز برای شما لحاظ شد."
        val sender = "10008899"

        val filterResult = SmsFilterEngine.evaluateMessage(
            sender = sender,
            body = otpShortcodeSms,
            rules = rules,
            senderPreference = null
        )

        assertEquals(
            "Allowlist rule MUST override shortcode and keyword blocklists",
            FilterAction.NORMAL,
            filterResult.action
        )
        assertTrue("Result should be marked as allowlisted", filterResult.isAllowlisted)
    }

    @Test
    fun testAllowlistPriorityOverBlockedSender() {
        val rules = PredefinedRules.getDefaultRules()
        val bankOtpSms = "بانک سپه: رمز یکبار مصرف پویا برای انتقال وجه: 339182"
        val blockedSender = "+989120000000"

        val blockedPref = com.ramesh.sms.data.model.SenderPreference(
            address = blockedSender,
            isBlocked = true
        )

        val result = SmsFilterEngine.evaluateMessage(
            sender = blockedSender,
            body = bankOtpSms,
            rules = rules,
            senderPreference = blockedPref
        )

        assertEquals(
            "Allowlist must have top priority even if sender preference isBlocked = true",
            FilterAction.NORMAL,
            result.action
        )
        assertTrue(result.isAllowlisted)
    }

    @Test
    fun testNewKeywordBlocklistPresets() {
        val cases = listOf(
            -9L to """مراسم بزرگداشت چهلمین روز تشییع تاریخی و تدفین «آقای شهید ایران» از سوی رهبر معظّم انقلاب

سه‌شنبه ۲۷ مرداد، ساعت ۱۷ تا ۱۹
تهران - مصلی امام خمینی رحمت‌الله‌علیه""",
            -10L to "تخفیف مکالمه ویژه برای شما فعال شد. جهت فعالسازی عدد ۱ را بفرستید.",
            -11L to "۲ گیگ اینترنت هدیه برای سیم‌کارت شما منظور گردید.",
            -12L to "مشترک گرامی سیم‌کارت اعتباری، بسته جدید برای شما آماده است.",
            -13L to "همین حالا خط خود را به دائمی تبدیل کن و از مزایای ویژه بهره‌مند شو.",
            -14L to "ثبت‌نام رایگان در باشگاه مشتریان همراه اول آغاز شد.",
            -15L to "دوره‌های جدید آکادمی همراه‌اول را از دست ندهید.",
            -16L to "حراج آنلاین محصولات دیجیتال با ۵۰ درصد تخفیف شروع شد.",
            -17L to "برای شرکت در حراج عدد ۱ را ارسال کنید.",
            -18L to "فعال‌سازی از طریق کد دستوری #۱۲۳* انجام شود.",
            -19L to "پیش‌بینی هوای فردا: بارانی. بسته اینترنت هدیه فعال کنید.",
            -20L to "عضو کانال شوید: https://rubika.ir/joinc/abc123",
            -21L to "خرید از اپلیکیشن با تخفیف ویژه فقط تا امشب.",
            -22L to "برای دریافت جایزه روی لینک کلیک کنید: https://b2n.ir/abc123",
            -23L to "بسته‌های تخفیفی اینترنت همراه اول برای شما فعال شد.",
            -24L to "جهت فعالسازی بسته عدد ۱ را ارسال کنید.",
            -25L to "شماره رُند ویژه با قیمت استثنایی.",
            -26L to "خرید:\nl.snpy.ir/iouvc"
        )

        cases.forEach { (id, sample) ->
            val rule = PredefinedRules.getDefaultRules().first { it.id == id }
            val result = SmsFilterEngine.testPattern(rule.pattern, rule.isRegex, sample)
            assertTrue("Expected sample for rule $id to match: $sample", result.isMatch)
        }

        val zwnjPrepaid = "سیم\u200Cکارت اعتباری شما نیاز به شارژ دارد."
        val prepaidRule = PredefinedRules.getDefaultRules().first { it.id == -12L }
        assertTrue(
            "ZWNJ form of سیم‌کارت اعتباری should still match",
            SmsFilterEngine.testPattern(prepaidRule.pattern, true, zwnjPrepaid).isMatch
        )

        val onlineSaleRule = PredefinedRules.getDefaultRules().first { it.id == -16L }
        listOf(
            "حراج انلاین ویژه همراه اول",
            "حراج\u200Cانلاین ویژه همراه اول",
            "حراج\u200Cآنلاین ویژه همراه اول",
            "حراجآنلاین شروع شد"
        ).forEach { sample ->
            assertTrue(
                "Online-sale variant should match: $sample",
                SmsFilterEngine.testPattern(onlineSaleRule.pattern, true, sample).isMatch
            )
        }

        val forecastRule = PredefinedRules.getDefaultRules().first { it.id == -19L }
        listOf(
            "پیش‌بینی بارش",
            "پیش بینی بارش",
            "پیشبینی بارش",
            "پیش-بینی بارش",
            "پيش\u200Cبيني بارش",
            "پیش‌بینی‌ها اعلام شد"
        ).forEach { sample ->
            assertTrue(
                "Forecast variant should match: $sample",
                SmsFilterEngine.testPattern(forecastRule.pattern, true, sample).isMatch
            )
        }

        val socialLinkRule = PredefinedRules.getDefaultRules().first { it.id == -20L }
        listOf(
            "https://www.rubika.ir/install-android",
            "rubika.ir/join/xyz",
            "http://eitaa.com/joinchat/xxx",
            "https://eitaa.ir/channel",
            "bale.ai/c/promo",
            "igap.net/join",
            "gap.im/dl",
            "https://splus.ir/joingroup/aa",
            "soroushplus.com/channel",
            "aparat.com/v/abc",
            "https://virasty.com/post/1"
        ).forEach { sample ->
            assertTrue(
                "Iranian social link should match: $sample",
                SmsFilterEngine.testPattern(socialLinkRule.pattern, true, sample).isMatch
            )
        }

        val personal = "سلام مامان، فردا میام خونه. جلسه کاری هم تمام شد."
        cases.forEach { (id, _) ->
            val rule = PredefinedRules.getDefaultRules().first { it.id == id }
            assertFalse(
                "Personal SMS must not match keyword rule $id",
                SmsFilterEngine.testPattern(rule.pattern, rule.isRegex, personal).isMatch
            )
        }

        val b2nRule = PredefinedRules.getDefaultRules().first { it.id == -22L }
        listOf(
            "https://B2N.IR/promo",
            "http://www.b2n.ir/abc",
            "B2n.Ir/xyz",
            "b2n.ir"
        ).forEach { sample ->
            assertTrue(
                "b2n.ir variant should match case-insensitively: $sample",
                SmsFilterEngine.testPattern(b2nRule.pattern, true, sample).isMatch
            )
        }

        val discountPackagesRule = PredefinedRules.getDefaultRules().first { it.id == -23L }
        listOf(
            "بسته‌های تخفیفی ویژه",
            "بسته های تخفیفی ویژه",
            "بسته\u200Cهای تخفیفی ویژه"
        ).forEach { sample ->
            assertTrue(
                "Discount-package variant should match: $sample",
                SmsFilterEngine.testPattern(discountPackagesRule.pattern, true, sample).isMatch
            )
        }

        val activationRule = PredefinedRules.getDefaultRules().first { it.id == -24L }
        listOf(
            "فعالسازی بسته",
            "فعال سازی بسته",
            "فعال‌سازی بسته",
            "فعال\u200Cسازی بسته"
        ).forEach { sample ->
            assertTrue(
                "Activation-keyword variant should match: $sample",
                SmsFilterEngine.testPattern(activationRule.pattern, true, sample).isMatch
            )
        }

        val rondRule = PredefinedRules.getDefaultRules().first { it.id == -25L }
        listOf(
            "شماره رند",
            "شماره رُند",
            "شماره رُنْد",
            "خط ر ند",
            "سیم‌کارت ر\u200Cند",
            "رــند موجود",
            "رند."
        ).forEach { sample ->
            assertTrue(
                "رُند variant should match: $sample",
                SmsFilterEngine.testPattern(rondRule.pattern, true, sample).isMatch
            )
        }
        listOf(
            "برند جدید دیجی‌کالا",
            "فرزندم زنگ زد"
        ).forEach { sample ->
            assertFalse(
                "Substring lookalike must not match رُند: $sample",
                SmsFilterEngine.testPattern(rondRule.pattern, true, sample).isMatch
            )
        }

        val spamUrlRule = PredefinedRules.getDefaultRules().first { it.id == -26L }
        listOf(
            "l.snpy.ir/iouvc",
            "https://l.snpy.ir/wqbxd",
            "http://www.l.snpy.ir/abc",
            "L.SNPY.IR",
            "L.Snpy.Ir/xyz",
            "https://l.snpy.ir/deal?ref=sms",
            "i.jabama.me/resort",
            "https://i.jabama.me/deal",
            "https://i.jabama.me/hotel/tehran?checkin=today",
            "i.weurl.co/promo",
            "https://i.weurl.co/special",
            "https://i.weurl.co/shortlink?ref=ad",
            "zbl.io",
            "https://zbl.io",
            "zbl.io/discount",
            "https://zbl.io/offer",
            "https://zbl.io/something",
            "zbl.io/something",
            "http://zbl.io/something?q=1&v=2",
            "https://zbl.io?deal=weekend",
            "https://www.zbl.io/something",
            "my.irancell.ir/dlp?id=gift",
            "https://my.irancell.ir/dlp?id=gift",
            "https://my.irancell.ir/dlp?id=gift&track=1",
            "https://my.irancell.ir/dlp?utm_source=sms&id=gift",
            "https://my.irancell.ir/dlp/?id=gift&token=xyz",
            "payment.samantel.ir/package",
            "https://payment.samantel.ir/package",
            "https://payment.samantel.ir/package/bundle",
            "https://payment.samantel.ir/package?id=123",
            "payment.samantel.ir/package/bundle?offer=1"
        ).forEach { sample ->
            assertTrue(
                "Spam URL variant should match: $sample",
                SmsFilterEngine.testPattern(spamUrlRule.pattern, true, sample).isMatch
            )
        }

        // Non-matching legitimate URLs under irancell and samantel
        listOf(
            "my.irancell.ir",
            "https://my.irancell.ir/profile",
            "payment.samantel.ir",
            "https://payment.samantel.ir/bill"
        ).forEach { sample ->
            assertFalse(
                "Legitimate URL should not match spam rule: $sample",
                SmsFilterEngine.testPattern(spamUrlRule.pattern, true, sample).isMatch
            )
        }

        val snpyPromo = """با خرید قسطی، نگران آخر ماه نیستی!
با اسنپ‌پی، کالاهای مورد نیازت رو آخر ماه، آنلاین و حضوری در ۴قسط بخر.
+ ۲۰۰هزار تومن تخفیف بیشتر با کد PAY2TMH
کف خرید: ۱میلیون تومن
خرید:
l.snpy.ir/iouvc"""
        val snpyResult = SmsFilterEngine.evaluateMessage(
            sender = "+989121234567",
            body = snpyPromo,
            rules = PredefinedRules.getDefaultRules(),
            senderPreference = null
        )
        assertEquals(
            "Snapp Pay installment promo with l.snpy.ir must be blocked",
            FilterAction.SPAM,
            snpyResult.action
        )
        assertFalse(snpyResult.isAllowlisted)
    }

    @Test
    fun testActivationOtpStillAllowlistedOverActivationKeywordBlocklist() {
        val otpSms = "کد فعالسازی حساب کاربری: 554201"
        val result = SmsFilterEngine.evaluateMessage(
            sender = "10001234",
            body = otpSms,
            rules = PredefinedRules.getDefaultRules(),
            senderPreference = null
        )
        assertEquals(
            "OTP allowlist must override the فعالسازی keyword blocklist",
            FilterAction.NORMAL,
            result.action
        )
        assertTrue(result.isAllowlisted)
    }

    @Test
    fun testUsageDeadlineAllowlistPreset() {
        val rule = PredefinedRules.getDefaultRules().first { it.id == -104L }
        val serviceSms = "بسته اینترنت شما فعال شد. مهلت استفاده تا پایان امشب است."
        val zwnjSms = "مهلت\u200Cاستفاده از بسته باقی‌مانده تا فردا می‌باشد."

        assertTrue(
            "Expected مهلت استفاده service notice to match allowlist",
            SmsFilterEngine.testPattern(rule.pattern, true, serviceSms).isMatch
        )
        assertTrue(
            "ZWNJ form of مهلت استفاده should still match",
            SmsFilterEngine.testPattern(rule.pattern, true, zwnjSms).isMatch
        )

        val mixedPromo = "تخفیف مکالمه برای شما فعال شد. مهلت استفاده تا ۲۴ ساعت آینده."
        val result = SmsFilterEngine.evaluateMessage(
            sender = "10001234",
            body = mixedPromo,
            rules = PredefinedRules.getDefaultRules(),
            senderPreference = null
        )
        assertEquals(
            "مهلت استفاده allowlist must override keyword and shortcode blocklists",
            FilterAction.NORMAL,
            result.action
        )
        assertTrue(result.isAllowlisted)
    }

    @Test
    fun testOrderCancellationRefundAllowlistPreset() {
        val rule = PredefinedRules.getDefaultRules().first { it.id == -105L }
        val snappPaySms = """کاربر عزیز اسنپ‌پی،
مبلغ ۸,۸۷۶,۰۸۸ تومان، بابت لغو سفارش، به کیف پول‌تان عودت داده شد.
با فعال‌سازی قابلیت جدید «دریافت سود» روی موجودی کیف‌ پولتان سود دریافت کنید.
مشاهده موجودی و فعال‌سازی دریافت سود: https://l.snpy.ir/wqbxd"""
        val zwnjSms = "مبلغ به کیف پول بابت\u200Cلغو سفارش عودت داده شد."

        assertTrue(
            "Expected بابت لغو سفارش refund notice to match allowlist",
            SmsFilterEngine.testPattern(rule.pattern, true, snappPaySms).isMatch
        )
        assertTrue(
            "ZWNJ form of بابت لغو سفارش should still match",
            SmsFilterEngine.testPattern(rule.pattern, true, zwnjSms).isMatch
        )

        val result = SmsFilterEngine.evaluateMessage(
            sender = "10008899",
            body = snappPaySms,
            rules = PredefinedRules.getDefaultRules(),
            senderPreference = null
        )
        assertEquals(
            "بابت لغو سفارش allowlist must override فعالسازی and l.snpy.ir blocklists",
            FilterAction.NORMAL,
            result.action
        )
        assertTrue(result.isAllowlisted)
    }

    @Test
    fun testShipmentNoticeAllowlistPreset() {
        val rule = PredefinedRules.getDefaultRules().first { it.id == -106L }
        val snappShopSms = """اسنپ شاپ
مرسوله 1 از سفارش 673984966 کنسل شد. 
اعتبار خرید تا ۲ساعت آینده اصلاح و مبلغ پرداختی شما تا ۲۴ساعت آینده به کیف پول اسنپ‌پی یا کارت پرداختی واریز میشود.
لغو 11"""
        val zwnjSms = "مرسوله\u200Cی سفارش شما ارسال شد."

        assertTrue(
            "Expected مرسوله shipment notice to match allowlist",
            SmsFilterEngine.testPattern(rule.pattern, true, snappShopSms).isMatch
        )
        assertTrue(
            "ZWNJ form of مرسوله should still match",
            SmsFilterEngine.testPattern(rule.pattern, true, zwnjSms).isMatch
        )

        val result = SmsFilterEngine.evaluateMessage(
            sender = "10001234",
            body = snappShopSms,
            rules = PredefinedRules.getDefaultRules(),
            senderPreference = null
        )
        assertEquals(
            "مرسوله allowlist must override لغو 11 opt-out blocklist",
            FilterAction.NORMAL,
            result.action
        )
        assertTrue(result.isAllowlisted)
    }

    @Test
    fun testNoSpamForContactsBypassesBlocklistWhenEnabledForContact() {
        val rules = PredefinedRules.getDefaultRules()
        val spamBody = "مشترک گرامی، ۵۰ درصد تخفیف ویژه خرید اینترنت برای شما فعال شد. جهت انصراف لغو ۱۱ را ارسال فرمایید."

        // Contact with noSpamForContacts = true -> FilterAction.NORMAL
        val contactProtectedResult = SmsFilterEngine.evaluateMessage(
            sender = "+989123456789",
            body = spamBody,
            rules = rules,
            senderPreference = null,
            isContact = true,
            noSpamForContacts = true
        )
        assertEquals(
            "Contact message must NOT be marked as spam when noSpamForContacts is enabled",
            FilterAction.NORMAL,
            contactProtectedResult.action
        )

        // Contact with noSpamForContacts = false -> FilterAction.SPAM
        val contactUnprotectedResult = SmsFilterEngine.evaluateMessage(
            sender = "+989123456789",
            body = spamBody,
            rules = rules,
            senderPreference = null,
            isContact = true,
            noSpamForContacts = false
        )
        assertEquals(
            "Contact message should be marked as spam when noSpamForContacts is disabled",
            FilterAction.SPAM,
            contactUnprotectedResult.action
        )

        // Non-contact with noSpamForContacts = true -> FilterAction.SPAM
        val nonContactResult = SmsFilterEngine.evaluateMessage(
            sender = "+989123456789",
            body = spamBody,
            rules = rules,
            senderPreference = null,
            isContact = false,
            noSpamForContacts = true
        )
        assertEquals(
            "Non-contact message must still be marked as spam when matching blocklist",
            FilterAction.SPAM,
            nonContactResult.action
        )
    }

    @Test
    fun testInternationalFormatsOfShortcodesAndLandlinesAreStillSpam() {
        // The engine normalises the sender before matching, so a preset written for `+98...` or
        // `0...` has to survive the canonical form (`9810001234`, `982188776655`). This is the
        // regression that made every +98 shortcode slip through.
        val rules = PredefinedRules.getDefaultRules()
        listOf("+9810001234", "9810001234", "010001234", "+982188776655", "982188776655", "02188776655")
            .forEach { sender ->
                val result = SmsFilterEngine.evaluateMessage(
                    sender = sender,
                    body = "سلام، اطلاع‌رسانی",
                    rules = rules,
                    senderPreference = null
                )
                assertEquals("Expected $sender to be filtered as spam", FilterAction.SPAM, result.action)
            }
    }

    @Test
    fun testCommercialShortcode3333IsCovered() {
        val rules = PredefinedRules.getDefaultRules()
        val result = SmsFilterEngine.evaluateMessage(
            sender = "33331234",
            body = "سلام",
            rules = rules,
            senderPreference = null
        )
        assertEquals("3333 is a commercial prefix and must be filtered", FilterAction.SPAM, result.action)
    }

    @Test
    fun testEnglishOtpKeywordsWithPersianDigitsAreAllowlisted() {
        val rules = PredefinedRules.getDefaultRules()
        listOf("OTP: ۱۲۳۴۵۶", "Code: ۵۹۲۱۰۴").forEach { sample ->
            val result = SmsFilterEngine.evaluateMessage(
                sender = "+9810001234",
                body = sample,
                rules = rules,
                senderPreference = null
            )
            assertEquals("Expected '$sample' to stay normal", FilterAction.NORMAL, result.action)
            assertTrue("Expected '$sample' to be allowlisted", result.isAllowlisted)
        }
    }

    @Test
    fun testActivationPasswordWithColonIsAllowlistedOverKeywordBlocklist() {
        // "رمز فعالسازی: 619283" is a banking second password. The word فعالسازی alone made it spam.
        val rules = PredefinedRules.getDefaultRules()
        val result = SmsFilterEngine.evaluateMessage(
            sender = "10008899",
            body = "بانک سپه: رمز فعالسازی: 619283 جهت ورود به همراه بانک",
            rules = rules,
            senderPreference = null
        )
        assertEquals(
            "A رمز فعالسازی: code must be allowlisted over the فعالسازی keyword rule",
            FilterAction.NORMAL,
            result.action
        )
        assertTrue(result.isAllowlisted)
    }

    @Test
    fun testOrdinaryUseOfLaghvIsNotSpam() {
        // A cancellation notice or a friend saying "cancel my subscription" is not an opt-out
        // advert. The rule now needs the actual opt-out shape (لغو ۱۱, لغو 2, ارسال عدد).
        val rules = PredefinedRules.getDefaultRules()
        listOf(
            "بلیط شما لغو شد",
            "فاکتور شما لغو گردید، مبلغ برگشت خورد",
            "لطفا اشتراک من را لغو کنید"
        ).forEach { body ->
            val result = SmsFilterEngine.evaluateMessage(
                sender = "+989121234567",
                body = body,
                rules = rules,
                senderPreference = null
            )
            assertEquals("'$body' must not be treated as spam", FilterAction.NORMAL, result.action)
        }

        val optOut = SmsFilterEngine.evaluateMessage(
            sender = "+989121234567",
            body = "جهت انصراف لغو ۱۱ را ارسال فرمایید",
            rules = rules,
            senderPreference = null
        )
        assertEquals("A real opt-out instruction must still be spam", FilterAction.SPAM, optOut.action)
    }

    @Test
    fun testBlockedSenderBeatsServiceAllowlist() {
        // The service allowlist presets are keyword based (مرسوله, مهلت استفاده). They used to run
        // before the block check, so blocking a shortcode did not stop its messages from alerting
        // whenever they happened to contain one of those words.
        val rules = PredefinedRules.getDefaultRules()
        val blocked = com.ramesh.sms.data.model.SenderPreference(
            address = "+989120000000",
            isBlocked = true
        )
        val result = SmsFilterEngine.evaluateMessage(
            sender = "+989120000000",
            body = "مرسوله شما فردا تحویل داده می‌شود",
            rules = rules,
            senderPreference = blocked
        )
        assertEquals("A blocked sender must stay blocked", FilterAction.SPAM, result.action)
        assertTrue(result.isSenderBlocked)
    }

    @Test
    fun testBlockedSenderStillGetsOtpCodes() {
        // The exception is deliberate: a login code from a blocked shortcode is still a code.
        val rules = PredefinedRules.getDefaultRules()
        val blocked = com.ramesh.sms.data.model.SenderPreference(
            address = "10001234",
            isBlocked = true
        )
        val result = SmsFilterEngine.evaluateMessage(
            sender = "10001234",
            body = "کد تایید شما: ۴۸۲۹۱۳",
            rules = rules,
            senderPreference = blocked
        )
        assertEquals("An OTP must survive the block", FilterAction.NORMAL, result.action)
        assertTrue(result.isAllowlisted)
    }

    @Test
    fun testSenderTargetedAllowlistStillBeatsBlock() {
        // The narrow exception that must survive: a code from a sender the user allowlisted is still
        // delivered even if the same sender is blocked.
        val rules = PredefinedRules.getDefaultRules()
        val blocked = com.ramesh.sms.data.model.SenderPreference(
            address = "+989120000000",
            isBlocked = true
        )
        val result = SmsFilterEngine.evaluateMessage(
            sender = "+989120000000",
            body = "رمز پویا: 918234",
            rules = rules,
            senderPreference = blocked
        )
        assertEquals("A banking code must still be allowlisted", FilterAction.NORMAL, result.action)
        assertTrue(result.isAllowlisted)
    }

    @Test
    fun testIrancellMarathonAndNumberlandRules() {
        val rules = PredefinedRules.getDefaultRules()
        val marathon = rules.first { it.id == -27L }
        listOf(
            "در ماراتن جوایز شرکت کنید: https://my.irancell.ir/marathon",
            "ماراتن ایرانسل آغاز شد",
            "IRANCELL MARATHON: شرکت در ماراتن"
        ).forEach { sample ->
            assertTrue(
                "Marathon promo should match: $sample",
                SmsFilterEngine.testPattern(marathon.pattern, true, sample).isMatch
            )
        }
        listOf("ماراتن ورزشی تهران فردا صبح برگزار می‌شود.", "مسابقه ماراتن بین‌المللی کیش")
            .forEach { sample ->
                assertFalse(
                    "A plain sports marathon must not match: $sample",
                    SmsFilterEngine.testPattern(marathon.pattern, true, sample).isMatch
                )
            }

        val nmbr = rules.first { it.id == -28L }
        listOf("nmbr.ir", "sh.nmbr.ir/FvJfqA", "https://www.nmbr.ir/x")
            .forEach { sample ->
                assertTrue(sample, SmsFilterEngine.testPattern(nmbr.pattern, true, sample).isMatch)
            }
    }

    @Test
    fun testExpandedSpamUrlRule() {
        val rule = PredefinedRules.getDefaultRules().first { it.id == -26L }
        listOf(
            "danaplus.net",
            "https://payment.samantel.ir/Services",
            "my.irancell.ir/dlp?id=prop"
        ).forEach { sample ->
            assertTrue("Expected $sample to be spam", SmsFilterEngine.testPattern(rule.pattern, true, sample).isMatch)
        }
        listOf("my.irancell.ir/profile", "payment.samantel.ir/bill", "danaplus.com")
            .forEach { sample ->
                assertFalse(
                    "Legitimate URL must not match: $sample",
                    SmsFilterEngine.testPattern(rule.pattern, true, sample).isMatch
                )
            }
    }

    // ---- invisible-character filter evasion ----
    // The idea is Heimdall's SpamRuleHelper.stripInvisibleChars (Apache-2.0): strip the Unicode
    // format controls before matching, so a zero-width space inside "loan" is still "loan". The set
    // is wider here (bidi isolates, soft hyphen, the invisible tag characters), and ZWNJ is
    // deliberately excluded - see testZwnjStillBecomesASpaceInsteadOfDisappearing.

    private val evasionPattern = "(لغو\\s*(11|۱۱)|تخفیف|وام\\s*فوری)"

    @Test
    fun invisibleCharactersCannotSmuggleABlockedWordPastTheMatcher() {
        val evaded = listOf(
            "مشترک گرامی، تخ\u200Bفیف ویژه شما",             // zero-width space
            "جهت انصراف ل\u200Dغو ۱۱ را ارسال کنید",           // zero-width joiner
            "وام\u200F فوری بدون ضامن",                         // right-to-left mark
            "وام\u2060فوری فقط امروز",                          // word joiner
            "\uFEFFوام\u00AD فوری برای شما",                    // BOM + soft hyphen
            "\u202Dوام فوری\u202C",                             // directional override
            "تخ\u2066فیف\u2069 ویژه",                           // bidi isolates
            "لغو\u06DD ۱۱ را بفرستید",                          // arabic end of ayah
        )
        evaded.forEach { sample ->
            assertTrue(
                "Expected evaded variant to match: ${escapeInvisible(sample)}",
                SmsFilterEngine.testPattern(evasionPattern, isRegex = true, sampleText = sample).isMatch
            )
        }
    }

    @Test
    fun unicodeTagCharactersDoNotHideTextEither() {
        // U+E0021 is an invisible tag character: the reader sees "وام فوری", a naive matcher sees
        // "وام<nothing>فوری" and lets it through.
        val body = "وام\uDB40\uDC21فوری"

        assertTrue(SmsFilterEngine.testPattern(evasionPattern, true, body).isMatch)
    }

    @Test
    fun latinKeywordSurvivesZeroWidthAndSoftHyphenInsertion() {
        listOf("l\u200Boan", "lo\u00ADan", "\uFEFFloan", "LO\u200Ban")
            .forEach { body ->
                assertTrue(
                    "Expected $body to match the literal rule",
                    SmsFilterEngine.testPattern("loan", isRegex = false, sampleText = body).isMatch
                )
            }
    }

    @Test
    fun zwnjStillBecomesASpaceInsteadOfDisappearing() {
        // The deliberate difference from a plain Cf strip: ZWNJ is Persian orthography, so "می‌رم"
        // compares as "می رم" - a rule written with a space matches, a glued rule does not. The
        // trade-off is that ZWNJ remains the one invisible character a spammer can still use, which
        // is cheaper than rewriting what every built-in preset means.
        assertTrue(SmsFilterEngine.testPattern("می رم", false, "می\u200Cرم").isMatch)
        assertFalse(SmsFilterEngine.testPattern("میرم", false, "می\u200Cرم").isMatch)
        assertFalse(SmsFilterEngine.testPattern(evasionPattern, true, "تخ\u200Cفیف ویژه").isMatch)
    }

    @Test
    fun evadedOptOutRequestIsStillSpamEndToEnd() {
        val result = SmsFilterEngine.evaluateMessage(
            sender = "+989121234567",
            body = "مشترک گرامی جهت انصراف ل\u200Dغو ۱۱ را ارسال فرمایید",
            rules = PredefinedRules.getDefaultRules(),
            senderPreference = null
        )

        assertEquals(FilterAction.SPAM, result.action)
    }

    @Test
    fun bidiMarksInALegitimateOtpMessageDoNotCreateFalseSpam() {
        // Persian traffic carries RLM/LRM for real, and stripping them must not disturb the
        // allowlist: a code from a commercial shortcode still stays NORMAL.
        val body = "\u200Fکد ورود شما به اپلیکیشن: 918234. تخ\u200Bفیف خرید اول نیز برای شما لحاظ شد."

        val result = SmsFilterEngine.evaluateMessage(
            sender = "10008899",
            body = body,
            rules = PredefinedRules.getDefaultRules(),
            senderPreference = null
        )

        assertEquals(FilterAction.NORMAL, result.action)
        assertTrue("The OTP allowlist should still be what saves this message", result.isAllowlisted)
    }

    /** Marks Unicode format characters in a test message so a failure says which one broke. */
    private fun escapeInvisible(text: String): String = buildString {
        for (ch in text) {
            if (Character.getType(ch) == Character.FORMAT.toInt()) {
                append("<U+").append(String.format("%04X", ch.code)).append(">")
            } else {
                append(ch)
            }
        }
    }

    @Test
    fun re2EngineHandlesNestedQuantifiersWithoutBacktracking() {
        val result = SmsFilterEngine.testPattern("(a+)+$", true, "a".repeat(20_000) + "!")

        assertTrue(result.isValid)
        assertFalse(result.isMatch)
    }

    @Test
    fun regexPlaygroundRejectsOversizedPatterns() {
        val result = SmsFilterEngine.testPattern("a".repeat(4097), true, "a")

        assertFalse(result.isValid)
        assertTrue(result.errorMessage.orEmpty().contains("too long"))
    }

    @Test
    fun javaUnicodeEscapesRemainSupportedByRe2Rules() {
        val result = SmsFilterEngine.testPattern("[\\\\u0600-\\\\u06FF]+", true, "سلام")

        assertTrue(result.isValid)
        assertTrue(result.isMatch)
    }

    @Test
    fun predefinedWordBoundaryRulesWorkWithoutLookaround() {
        val honorific = PredefinedRules.getDefaultRules().first { it.id == -9L }
        assertTrue(SmsFilterEngine.testPattern(honorific.pattern, true, "پیام امام").isMatch)
        assertFalse(SmsFilterEngine.testPattern(honorific.pattern, true, "برامام").isMatch)

        val vanity = PredefinedRules.getDefaultRules().first { it.id == -25L }
        assertTrue(SmsFilterEngine.testPattern(vanity.pattern, true, "شماره رند").isMatch)
        assertFalse(SmsFilterEngine.testPattern(vanity.pattern, true, "برند").isMatch)
    }
}
