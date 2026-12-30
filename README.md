# رامش (Ramesh)

**SMS without the spam — with a look you actually like.**

[English](#english) · [فارسی](#farsi)

[![Version](https://img.shields.io/badge/version-1.4.0_(1040099)-blue.svg)](https://github.com/zodiacc7/ramesh/releases/tag/1.4.0)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84.svg)](https://developer.android.com/about/versions/oreo)

<!-- agent-index (internal note, deliberately not part of the visible README):
     docs/SPAMBLOCKER_REVIEW.md, docs/HEIMDALL_REVIEW.md, docs/STORE_APPS_REVIEW.md and docs/IDEAS.md
     are research notes on third-party apps and their stores. Keep them out of the README and out of
     user-facing text. Read them before touching the filter engine, the spam pipeline, the segment
     counter or the send path: they record what was borrowed from SpamBlocker (MIT) and Heimdall
     (Apache-2.0), what closed-source store apps only contributed as ideas, and what was rejected. -->

---

<a id="english"></a>

## English

Ramesh is a full-featured Android SMS app for Iran's messaging reality. Most Iranian SMS is ads,
promotions and scams, mixed with verification codes you cannot afford to miss. Ramesh filters the
noise with rules you control, and an allowlist makes sure OTPs and bank messages always get through.

> Ramesh is an independent, free (GPL-3.0) open-source app with the package id `com.ramesh.sms`.
> It is distributed through GitHub Releases, not Google Play.

### What's new in 1.4.0

- Safer and more predictable filtering: the regex engine now uses RE2/J, with bounded pattern caching and input limits. User regex rules use RE2 syntax (lookarounds and backreferences are not supported).
- More reliable data handling: database upgrades stop on unexpected migration errors, failed SMS deletion preserves conversation metadata, and send tracking is cleaned up after acknowledgement, timeout or cancellation.
- More robust conversations: merged threads are handled by a testable component, and unrelated threads with empty sender addresses are kept separate.
- Automatic per-conversation drafts: unsent text is restored when you return to a chat and shown in the inbox until it is sent or cleared.
- Better tab behaviour: each tab keeps its own scroll state, and tab counters can be configured independently.
- Clearer tab badges: when new conversations exist, only their count is shown; otherwise the total count is shown.
- Fixed USSD code direction in RTL messages and improved contact-name matching for Iranian numbers with `+98`, `0098` and local formats.
- The Edit Tab sections (Show only, Senders and Tab counters) are collapsible and closed by default.

Full notes: [releases](https://github.com/zodiacc7/ramesh/releases) ·
[changelog](fastlane/metadata/android/en-US/changelogs/1040099.txt)

### Features

**Filtering**
- Allowlist first: login codes, bank OTPs and service notices are delivered even when they look like spam.
- 34 built-in Iranian presets for spam, ads, phishing and scams. Edit, disable or delete any of them.
- Filter Studio: regex or plain-text rules, a test playground, and JSON export and import. User-defined regex uses RE2 syntax for predictable execution.
- Rule groups: words with allow and deny lists, scoped to number, contact name or message text.
- Decisions: every number you marked as spam, silent or whitelisted, with one tap to undo.
- Sender controls: per conversation, mute or block a sender, set its default action and preferred SIM.
- Spam stays silent and collapsed in the chat; tap to reveal or mark it "not spam".

**Inbox and chats**
- Custom tabs. Each can show spam only, non-spam only, contacts only, or non-contacts only, in any combination.
- Pinned conversations, reordered by long-press drag. Pin from the selection bar as well.
- One conversation per number, with messages, delete and mark-as-read covering every thread of that number.
- SIM badge on every message, a SIM filter in the inbox, and a per-message SIM choice.
- Search across the inbox with a single search field.
- Per-conversation drafts that survive leaving the chat and appear in the inbox preview.

**Sending and messages**
- Send delay of up to 9 seconds, set with a slider; the composer fills while the message is held, and the send button becomes cancel.
- Draft text is saved automatically until you send it or clear it.
- Delivery reports per message, reactions, and a one-tap action strip on every message: copy, share, forward, delete, info.
- Verification codes appear as a one-tap copy chip; long numeric codes are recognised too.
- Links, phone numbers and dates in a message open the browser, dialer or calendar.
- Optional cap on messages per conversation, so the oldest are removed automatically.

**Notifications and privacy**
- Filtered messages arrive silently; spam produces no notification, but still raises the spam badge until opened.
- Inline reply, mark as read, optional delete, and a **Copy code** button for verification SMS.
- Lock-screen privacy: show sender and text, only the sender, or nothing.
- Test notification in Settings → Notifications.
- No `INTERNET` permission, no analytics, no ads, no third-party SDKs. Everything runs on the device.

**Look and language**
- Auto, Light, Dark and true-black themes; accent colours follow the wallpaper on Android 12+.
- Four bubble shapes with an optional tail, separate sent and received colours, message fonts and sizes.
- Chat backgrounds: six tones or any gallery photo. Contact photos.
- Animated screen transitions, with a live preview in Settings.
- Persian and Arabic text renders right-to-left, even in the English UI. Dates can use the Shamsi calendar.
- English and Persian UI, following the system or chosen in Settings.

### Install

1. Download `ramesh-<version>-universal.apk` from [Releases](https://github.com/zodiacc7/ramesh/releases).
2. Install it and open Ramesh.
3. Grant SMS, contacts and notification permissions.
4. Accept the prompt to make Ramesh your default SMS app. Android only delivers incoming SMS to the default app.

Requires Android 8.0 (API 26) or newer. MMS is not supported.

**Verify the download** before installing. Compare the hash with `SHA256SUMS` on the release page, then check the signer:

```bash
sha256sum ramesh-<version>-universal.apk
apksigner verify --print-certs ramesh-<version>-universal.apk
```

The certificate SHA-256 must be
`C1:7B:EA:F6:B5:FC:6A:DA:59:9E:85:5D:6D:A8:00:B0:D9:C6:D0:75:CB:5F:71:C7:5A:88:3D:45:97:D2:A1:AC`
(see [keystore/README.md](keystore/README.md)).

**Play Protect warnings** ("unknown developer", "scan recommended") are normal for apps outside Google
Play and are not a verdict on the code. Use *More details → Install anyway*. If the install is blocked
as harmful, install with `adb install -r <apk>` and report the false positive with the hash and signer above.

**Upgrading:** versions from `1.0.0` on install over each other. Builds older than that were signed with a
retired key and need one uninstall first.

### Build from source

Requirements: **JDK 21** and the **Android SDK (API 36)**.

```bash
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew test               # unit tests
./gradlew assembleRelease    # needs the signing environment variables (see keystore/README.md)
```

Release keys are not in this repository. CI reads them from the `SIGNING_KEYSTORE` secret.

### Releases

- A `versionCode` ending in **99** is a finished release, published as the latest release.
- Any other build number is a preview, published as a pre-release that never becomes "latest".
- Every push to `main` refreshes [`debug-latest`](https://github.com/zodiacc7/ramesh/releases/tag/debug-latest),
  an unsigned debug build with package id `com.ramesh.sms.dev` that installs next to the release app.

### Project structure

```
app/src/main/java/com/ramesh/sms/
├── data/        rules database, SMS repository, SIM telephony, preferences
├── engine/      filter engine, incoming-SMS policy, OTP detector
├── receiver/    SMS/MMS receivers, notification actions, delivery reports
├── theme/       Material 3 theme, appearance model, bubble shapes
└── ui/          inbox, chat, compose, Filter Studio, settings, components
```

Design notes: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · feature comparison:
[docs/FEATURES_ANALYSIS.md](docs/FEATURES_ANALYSIS.md)

### Credits & license

Ramesh is based on [Misga](https://github.com/mirarr-app/Misga) by Mirarr. Bubble shapes and the theme
picker were inspired by messenger UIs including [Textra SMS](https://textra.app); no code or assets from
them are used, and Ramesh is not affiliated with or endorsed by them. Fonts:
[Vazirmatn](https://github.com/rastikerdar/vazirmatn) and
[Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans) (both SIL OFL).

Licensed under the **GNU GPL v3** — see [LICENSE](LICENSE).

Issues and pull requests are welcome at <https://github.com/zodiacc7/ramesh>.

---

<a id="farsi"></a>

<div dir="rtl" lang="fa">

## فارسی

**رامش** یک برنامهٔ کامل پیامک برای اندروید است که برای واقعیت پیامک در ایران ساخته شده است.
بیشترِ پیامک‌های ایرانی تبلیغ، تخفیف و کلاهبرداری است، میان چند کد تأیید که نباید از دست بروند.
رامش این سر و صدا را با قوانینی که خودتان کنترل می‌کنید خفه می‌کند، و لیست سفید تضمین می‌کند کدهای
تأیید و پیام‌های بانکی همیشه برسند.

> رامش برنامه‌ای مستقل، آزاد و با پروانهٔ GPL-3.0 است و شناسهٔ بسته‌اش `com.ramesh.sms` است.
> از طریق صفحهٔ ریلیزهای گیت‌هاب منتشر می‌شود، نه گوگل‌پلی.

### تازه‌های نسخهٔ ۱.۴.۰

- فیلتر امن‌تر و قابل‌پیش‌بینی‌تر: موتور Regex به RE2/J تغییر کرده و کش الگوها و اندازه ورودی‌ها محدود شده است. قوانین Regex کاربر از نحو RE2 استفاده می‌کنند و lookaround و backreference پشتیبانی نمی‌شوند.
- پایداری بیشتر داده‌ها: مهاجرت پایگاه داده در صورت خطای غیرمنتظره متوقف می‌شود، در شکست حذف پیامک اطلاعات گفتگو حفظ می‌شود و وضعیت رهگیری ارسال پس از تأیید، پایان مهلت یا لغو پاک‌سازی می‌شود.
- مدیریت مطمئن‌تر گفتگوها: ادغام گفتگوها به مؤلفه‌ای قابل‌آزمایش منتقل شده و گفتگوهای دارای نشانی فرستنده خالی با هم ادغام نمی‌شوند.
- پیش‌نویس خودکار برای هر گفتگو: متن ارسال‌نشده با بازگشت به گفتگو بازیابی و تا زمان ارسال یا پاک‌کردن در پیش‌نمایش صفحه اصلی نمایش داده می‌شود.
- رفتار بهتر تب‌ها: هر تب وضعیت اسکرول مستقل دارد و شمارنده‌های آن جداگانه تنظیم می‌شوند.
- نمایش هوشمند شمارنده‌ها: اگر گفتگوی جدید وجود داشته باشد فقط تعداد جدید نمایش داده می‌شود؛ در غیر این صورت تعداد کل نمایش داده خواهد شد.
- اصلاح جهت نمایش کدهای USSD در پیام‌های راست‌به‌چپ و بهبود تطبیق نام مخاطب برای شماره‌های `+98`، `0098` و قالب محلی.
- بخش‌های Show only، Senders و Tab counters در Edit Tab جمع‌شونده هستند و به‌صورت پیش‌فرض بسته‌اند.

یادداشت کامل: [ریلیزها](https://github.com/zodiacc7/ramesh/releases) ·
[تغییرات](fastlane/metadata/android/fa-IR/changelogs/1040099.txt)

### ویژگی‌ها

**فیلتر**
- لیست سفید اول: کدهای ورود، کدهای یک‌بارمصرف بانکی و اطلاعیه‌های سرویس، حتی اگر شبیه اسپم باشند، می‌رسند.
- ۳۴ قانون آمادهٔ ایرانی برای اسپم، تبلیغ، فیشینگ و کلاهبرداری. هر کدام را می‌توانید ویرایش، غیرفعال یا حذف کنید.
- Filter Studio: قانون regex یا متنی، محیط آزمایش، و خروجی و ورودی JSON. قوانین Regex کاربر با نحو RE2 اجرا می‌شوند.
- گروه‌های قانون: واژه‌هایی با فهرست مجاز و ممنوع، محدود به شماره، نام مخاطب یا متن پیام.
- تصمیم‌ها: همهٔ شماره‌هایی که اسپم، بی‌صدا یا فهرست سفید کرده‌اید، با یک لمس برای برگشت.
- کنترل فرستنده: در هر گفتگو می‌توانید فرستنده را بی‌صدا یا مسدود کنید و رفتار پیش‌فرض و سیم‌کارت ترجیحی‌اش را تعیین کنید.
- اسپم بی‌صدا می‌ماند و در گفتگو جمع می‌شود؛ با یک لمس دیده می‌شود یا «اسپم نیست» می‌شود.

**صندوق ورودی و گفتگو**
- تب‌های سفارشی. هر تب می‌تواند فقط اسپم، فقط غیر اسپم، فقط مخاطبین یا فقط غیرمخاطبین را نشان دهد.
- گفتگوهای پین‌شده که با نگه‌داشتن و کشیدن مرتب می‌شوند.
- پیش‌نویس هر گفتگو خودکار ذخیره می‌شود، با بازگشت به گفتگو بازیابی می‌شود و در پیش‌نمایش صندوق ورودی دیده می‌شود.
- یک گفتگو برای هر شماره؛ پیام‌ها، حذف و «خوانده شد» همهٔ رشته‌های آن شماره را در بر می‌گیرند.
- نشانگر سیم‌کارت روی هر پیام، فیلتر سیم‌کارت در صندوق ورودی، و انتخاب سیم برای هر پیام.

**ارسال و پیام**
- تأخیر ارسال تا ۹ ثانیه با نوار لغزنده؛ در این مدت کادر پیام پر می‌شود و دکمهٔ ارسال به لغو تبدیل می‌شود.
- متن پیش‌نویس تا زمان ارسال یا پاک‌کردن به‌صورت خودکار نگه‌داری می‌شود.
- گزارش تحویل برای هر پیام، واکنش، و نوار عملیات تک‌لمسی روی هر پیام: کپی، اشتراک‌گذاری، بازفرست، حذف و اطلاعات.
- کدهای تأیید به‌صورت یک دکمهٔ کپی نمایش داده می‌شوند؛ کدهای عددی بلند هم شناخته می‌شوند.
- پیوندها، شماره‌ها و تاریخ‌های داخل پیام، مرورگر، برنامهٔ تماس یا تقویم را باز می‌کنند.
- سقف اختیاری تعداد پیام در هر گفتگو، که قدیمی‌ترین‌ها را خودکار پاک می‌کند.

**اعلان و حریم خصوصی**
- پیام‌های فیلترشده بی‌صدا می‌رسند؛ اسپم اعلان ندارد اما تا باز شدنش نشان اسپم را بالا نگه می‌دارد.
- پاسخ سریع، علامت «خوانده شد»، حذف اختیاری و دکمهٔ **کپی کد** برای پیامک‌های تأیید.
- نمایش روی قفل صفحه: فرستنده و متن، فقط فرستنده، یا هیچ‌کدام.
- اعلان آزمایشی در تنظیمات ← اعلان‌ها.
- بدون مجوز `INTERNET`، بدون تحلیل‌گر، بدون تبلیغ و بدون SDK شخص ثالث. همه‌چیز روی خود گوشی می‌ماند.

**ظاهر و زبان**
- تم‌های خودکار، روشن، تیره و مشکی واقعی؛ رنگ تأکید با تصویر زمینه هماهنگ می‌شود (اندروید ۱۲ به بالا).
- چهار شکل حباب با دم اختیاری، رنگ جدا برای پیام‌های ارسالی و دریافتی، قلم و اندازهٔ متن.
- پس‌زمینهٔ گفتگو: شش رنگ یا هر عکسی از گالری؛ عکس مخاطبین.
- انیمیشن باز و بسته شدن صفحه‌ها، با پیش‌نمایش زنده در تنظیمات.
- متن فارسی و عربی راست‌به‌چپ نمایش داده می‌شود، حتی در رابط انگلیسی. تاریخ می‌تواند شمسی باشد.
- رابط فارسی و انگلیسی، با پیروی از سیستم یا انتخاب در تنظیمات.

### نصب

۱. فایل `ramesh-<version>-universal.apk` را از [ریلیزها](https://github.com/zodiacc7/ramesh/releases) دانلود کنید.
۲. نصب کنید و رامش را باز کنید.
۳. مجوزهای پیامک، مخاطبین و اعلان را بدهید.
۴. درخواست «برنامهٔ پیش‌فرض پیامک» را بپذیرید. اندروید پیامک ورودی را فقط به برنامهٔ پیش‌فرض می‌دهد.

نیاز به اندروید ۸.۰ (API 26) یا بالاتر. MMS پشتیبانی نمی‌شود.

**راستی‌آزمایی فایل** پیش از نصب: هش آن را با `SHA256SUMS` همان صفحهٔ ریلیز مقایسه کنید و امضا را بررسی کنید:

```bash
sha256sum ramesh-<version>-universal.apk
apksigner verify --print-certs ramesh-<version>-universal.apk
```

اثرانگشت SHA-256 گواهی باید این باشد:
`C1:7B:EA:F6:B5:FC:6A:DA:59:9E:85:5D:6D:A8:00:B0:D9:C6:D0:75:CB:5F:71:C7:5A:88:3D:45:97:D2:A1:AC`
(جزئیات در [keystore/README.md](keystore/README.md)).

**هشدار Play Protect** («ناشر ناشناس» یا «اسکن توصیه می‌شود») برای برنامه‌های خارج از گوگل‌پلی عادی است
و داوری دربارهٔ کد نیست. گزینهٔ *More details ← Install anyway* را بزنید. اگر نصب به‌عنوان برنامهٔ مضر مسدود شد،
با `adb install -r <apk>` نصب کنید و هش و امضا را گزارش دهید.

**به‌روزرسانی:** نسخه‌های `۱.۰.۰` به بعد روی هم نصب می‌شوند. نسخه‌های قدیمی‌تر با کلید بازنشسته امضا شده‌اند و یک بار حذف لازم دارند.

### ساخت از روی کد

پیش‌نیاز: **JDK 21** و **Android SDK (API 36)**.

```bash
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew test               # تست‌های واحد
./gradlew assembleRelease    # به متغیرهای امضا نیاز دارد (keystore/README.md)
```

کلید انتشار در این مخزن نیست؛ CI آن را از سکرت `SIGNING_KEYSTORE` می‌خواند.

### انتشار

- شماره‌بیلدی که به **۹۹** ختم شود، ریلیز نهایی و «آخرین ریلیز» است.
- هر شماره‌بیلد دیگر پیش‌نمایش است و هرگز «آخرین ریلیز» نمی‌شود.
- هر push به `main` نسخهٔ دیباگ امضانشده را در [`debug-latest`](https://github.com/zodiacc7/ramesh/releases/tag/debug-latest)
  به‌روز می‌کند؛ شناسهٔ بستهٔ آن `com.ramesh.sms.dev` است و کنار نسخهٔ اصلی نصب می‌شود.

### ساختار پروژه

```
app/src/main/java/com/ramesh/sms/
├── data/        پایگاه‌داده، مخزن پیامک، سیم‌کارت، تنظیمات
├── engine/      موتور فیلتر، سیاست پیامک ورودی، تشخیص کد
├── receiver/    گیرنده‌های پیامک و MMS، عملیات اعلان، گزارش تحویل
├── theme/       تم Material 3، مدل ظاهر، شکل حباب‌ها
└── ui/          صندوق ورودی، گفتگو، ارسال، Filter Studio، تنظیمات، اجزا
```

یادداشت‌های طراحی: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · مقایسهٔ قابلیت‌ها:
[docs/FEATURES_ANALYSIS.md](docs/FEATURES_ANALYSIS.md)

### اعتبار و پروانه

رامش بر پایهٔ [Misga](https://github.com/mirarr-app/Misga) از Mirarr ساخته شده است. شکل حباب‌ها و
انتخاب تم از رابط‌های [Textra SMS](https://textra.app) الهام گرفته‌اند؛ هیچ کد یا دارایی‌ای از آن‌ها
استفاده نشده و رامش به آن‌ها وابسته یا تأییدشده توسط آن‌ها نیست. قلم‌ها:
[Vazirmatn](https://github.com/rastikerdar/vazirmatn) و
[Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans) (هر دو SIL OFL).

پروانه: **GNU GPL v3** — [LICENSE](LICENSE).

</div>
