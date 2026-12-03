<div align="center">

<img src="docs/assets/orcanet-logo.svg" alt="OrcaNet logo" width="420" />

### Advanced Android VPN Client · Powered by Xray

**One client. OrcaNet premium servers or your own VPN infrastructure.**

<p>
  <a href="https://t.me/OrcaNet_RoBot"><img src="https://img.shields.io/badge/Get_OrcaNet_Subscription-Telegram-26A5E4?style=for-the-badge&logo=telegram&logoColor=white" alt="Get an OrcaNet subscription on Telegram"></a>
  <a href="https://github.com/AMIRTHRI/OrcaNet_Client/releases/tag/v4.0.27"><img src="https://img.shields.io/badge/Latest_Release-v4.0.27-6C7CFF?style=for-the-badge&logo=github" alt="Latest release"></a>
</p>

<p>
  <img src="https://img.shields.io/badge/Platform-Android_7%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 7 and newer">
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/UI-Jetpack_Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/Engine-Xray_Core-00B8D9?style=flat-square" alt="Xray Core">
  <img src="https://img.shields.io/badge/Languages-English_%2B_Persian-8B78FF?style=flat-square" alt="English and Persian">
</p>

</div>

<p align="center">
  <img src="docs/assets/orcanet-hero.webp" alt="OrcaNet — an orca moving through a glowing global network" width="100%" />
</p>

---

## 🇬🇧 English

### What is OrcaNet Client?

**OrcaNet Client** is a modern Android VPN client built around the Xray networking ecosystem, with a refined Jetpack Compose interface and advanced profile, routing, and connection-diagnostic tools.

It is **not locked to OrcaNet subscriptions**. You can use it as a standalone client with your own compatible VPN servers and profiles. An OrcaNet subscription is optional; it adds access to OrcaNet's managed server network and service-specific benefits.

### Two ways to use OrcaNet

| Use case | What you get |
|---|---|
| **OrcaNet subscription** | Access to OrcaNet's managed servers, optimized routes, multiple server locations and panel sources. Selected plans/servers may include a static or dedicated IP. |
| **Your own VPN servers** | Import and manage compatible profiles from your own infrastructure. You do not need to purchase an OrcaNet subscription to use manually added profiles. |

<p align="center">
  <img src="docs/assets/server-ecosystem.svg" alt="OrcaNet can connect to official subscriptions, supported VPN panels and personal VPN servers" width="100%" />
</p>

### Why choose OrcaNet servers?

- **Speed-focused routes:** server routes are selected and maintained for a responsive connection experience.
- **Static IP options:** selected servers or plans can provide a static/dedicated IP, subject to plan availability.
- **Multiple locations:** choose from available server locations instead of relying on a single endpoint.
- **Multi-panel infrastructure:** OrcaNet's server network is provisioned through more than one management panel/provider.
- **One integrated experience:** manage your OrcaNet subscription and compatible personal profiles in the same client.

> Actual speed, latency, static-IP availability and server locations depend on the selected plan, destination, network conditions and server load. No fixed speed or latency is guaranteed.

### Key features

- **Multi-protocol profiles:** VLESS, VMess, Trojan, Shadowsocks, SOCKS, HTTP, WireGuard, Hysteria2 and TUIC.
- **Modern transports and security options:** TCP, WebSocket, gRPC, HTTPUpgrade, SplitHTTP/XHTTP, HTTP/2, mKCP, QUIC, TLS and REALITY (availability depends on the selected protocol/core configuration).
- **Flexible import:** share links, subscription URLs, Base64 subscription payloads, raw Xray JSON and QR-based profile workflows.
- **Connection diagnostics:** ping, real-delay probing, jitter measurement, download/upload benchmarking and troubleshooting tools.
- **Smart connection recovery:** auto-reconnect and configurable auto-failover to reduce time spent on an unavailable node.
- **Advanced routing:** Global Proxy, Bypass Iran, Bypass LAN and Custom modes, with route inspection and custom DIRECT / PROXY / BLOCK rules.
- **Per-app split tunneling:** choose which apps use the VPN tunnel.
- **GeoIP / GeoSite management:** bundled assets, Iran-focused rules, global rules and custom sources.
- **DNS and privacy controls:** DNS-over-HTTPS options, ad/tracker filtering and IP-leak diagnostic tools.
- **Power-user controls:** uTLS fingerprint, Fragment options, multi-hop configuration, traffic usage, profile management, QR tools and backup/restore.
- **Modern interface:** bilingual English/Persian UI, Persian RTL layout, Material 3 and an Obsidian Glass-inspired visual system.

<p align="center">
  <img src="docs/assets/network-toolkit.svg" alt="OrcaNet feature map showing protocols, diagnostics, routing, GeoIP, failover and import tools" width="100%" />
</p>

### Supported VPN panel integrations

The project includes panel-management code for the following panel families:

**PasarGuard · Marzban · Rebecca · 3x-ui (Sanaei) · x-ui (Alireza) · YouPanel · Auto Detect**

Panel integration is intended for compatible panel APIs and configurations; it does not mean every server or provider is automatically compatible.

### Connect your own servers

1. Open the server/profile area in the app.
2. Add a supported share link, subscription URL, Base64 subscription, raw Xray JSON or QR profile.
3. Review the imported profile and its protocol/transport settings.
4. Run a ping or connection test, then connect.

**Important:** OrcaNet Client is a client, not a universal adapter for every VPN service. Your server must expose a supported protocol and compatible configuration. A provider that only offers an unsupported protocol or a proprietary app may not work.

### Get an official OrcaNet subscription

To purchase or renew an OrcaNet plan, use the official Telegram bot:

<p align="center">
  <a href="https://t.me/OrcaNet_RoBot">
    <img src="https://img.shields.io/badge/OPEN_TELEGRAM_BOT-%40OrcaNet__RoBot-229ED9?style=for-the-badge&logo=telegram&logoColor=white" alt="Open OrcaNet Telegram bot">
  </a>
  <br />
  <strong>https://t.me/OrcaNet_RoBot</strong>
  <br />
  <strong>@OrcaNet_RoBot</strong>
</p>

Use the bot for subscription details, available plans, server options and purchase instructions. The official OrcaNet subscription is optional when you are using your own compatible VPN profiles.

### Download

**Current published build: v4.0.27 — Pre-release**

- [Download the Android APK](https://github.com/AMIRTHRI/OrcaNet_Client/releases/download/v4.0.27/app-release.apk) — install directly on an Android device.
- [Download the Android App Bundle (AAB)](https://github.com/AMIRTHRI/OrcaNet_Client/releases/download/v4.0.27/app-release.aab) — for store/distribution workflows.
- [View release notes and all assets](https://github.com/AMIRTHRI/OrcaNet_Client/releases/tag/v4.0.27).

This build is currently marked as a **Pre-release**. Google Sign-In may require the release signing certificate's SHA-1 fingerprint to be registered in the Firebase project before it works correctly.

### Build and test locally

**Requirements:** JDK 21, Android SDK Platform 36.1 and Android Build-Tools 36.0.0.

~~~bash
./gradlew --bootstrap-only
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
~~~

On Windows, use gradlew.bat instead of ./gradlew.

The GitHub Actions pipeline for v4.0.27 completed the Debug build, Unit/Robolectric tests, signed Release APK/AAB packaging and release publication successfully. See the [CI run](https://github.com/AMIRTHRI/OrcaNet_Client/actions/runs/47032691791).

### Security and responsible use

- Use VPN profiles and panel credentials only when you are authorized to access them.
- Prefer HTTPS with a valid certificate for control panels. The optional insecure-TLS compatibility setting reduces certificate protection and should only be enabled for a panel you explicitly trust.
- Do not share subscription URLs, profile links, QR codes, private keys or panel credentials publicly.
- Connection quality and privacy depend on the selected server, protocol, device, network and service configuration.

---

## 🇮🇷 راهنمای فارسی

<div dir="rtl" align="right">

### اورکا نت کلاینت چیست؟

**OrcaNet Client** یک کلاینت پیشرفته VPN برای اندروید است که بر پایه اکوسیستم شبکه‌ای Xray توسعه داده شده و با رابط مدرن Jetpack Compose، ابزارهای مدیریت سرور، مسیریابی حرفه‌ای و عیب‌یابی اتصال ارائه می‌شود.

**نکته مهم: این برنامه فقط به اشتراک‌های اورکا نت محدود نیست.** شما می‌توانید از آن به‌عنوان یک کلاینت مستقل و پیشرفته برای اتصال به سرورهای VPN شخصی خودتان نیز استفاده کنید. خرید اشتراک اورکا نت اجباری نیست؛ اشتراک اختصاصی، دسترسی به زیرساخت و سرورهای مدیریت‌شده OrcaNet را در اختیار شما قرار می‌دهد.

### دو روش استفاده از OrcaNet

| روش استفاده | امکانات |
|---|---|
| **اشتراک اختصاصی اورکا نت** | دسترسی به سرورهای مدیریت‌شده OrcaNet، مسیرهای بهینه، چندین موقعیت سروری و زیرساخت متکی بر پنل‌ها و تأمین‌کنندگان مختلف. برخی طرح‌ها یا سرورها امکان IP ثابت/اختصاصی دارند. |
| **سرورهای شخصی شما** | افزودن و مدیریت کانفیگ‌های سازگار از سرورهای VPN خودتان؛ برای استفاده از پروفایل‌هایی که شخصاً اضافه می‌کنید نیازی به خرید اشتراک اورکا نت ندارید. |

### مزیت سرورهای اختصاصی OrcaNet

- **مسیرهای بهینه برای سرعت و تأخیر کمتر:** زیرساخت سرورها با تمرکز بر تجربه اتصال سریع و پاسخ‌گو ارائه می‌شود.
- **امکان IP ثابت:** در سرورها یا طرح‌های منتخب، IP ثابت یا اختصاصی قابل ارائه است.
- **چندین موقعیت سروری:** امکان انتخاب از میان موقعیت‌ها و سرورهای موجود.
- **زیرساخت چندپنلی:** سرورهای OrcaNet از چند پنل مدیریتی و منبع زیرساختی مختلف ارائه می‌شوند، نه فقط یک پنل یا یک نقطه اتصال.
- **مدیریت یکپارچه:** می‌توانید اشتراک اورکا نت و پروفایل‌های شخصی سازگار خودتان را در یک برنامه مدیریت کنید.

> سرعت واقعی، پینگ، در دسترس بودن IP ثابت و موقعیت سرورها به طرح انتخابی، مقصد اتصال، کیفیت شبکه و میزان بار سرور بستگی دارد و مقدار ثابتی برای آن تضمین نمی‌شود.

### امکانات و قابلیت‌های کلاینت

- **پشتیبانی از پروتکل‌های متنوع:** VLESS، VMess، Trojan، Shadowsocks، SOCKS، HTTP، WireGuard، Hysteria2 و TUIC.
- **ترنسپورت و گزینه‌های امنیتی پیشرفته:** TCP، WebSocket، gRPC، HTTPUpgrade، SplitHTTP/XHTTP، HTTP/2، mKCP، QUIC، TLS و REALITY؛ پشتیبانی نهایی به پروتکل و تنظیمات هسته وابسته است.
- **روش‌های متنوع افزودن کانفیگ:** لینک اشتراک، لینک‌های مستقیم، خروجی Base64، فایل/متن JSON خام Xray و گردش‌کار مبتنی بر QR.
- **ابزارهای عیب‌یابی اتصال:** پینگ، Real Delay، اندازه‌گیری Jitter، تست سرعت دانلود و آپلود و ابزارهای بررسی مشکل اتصال.
- **اتصال هوشمندتر:** اتصال مجدد خودکار و Auto-Failover قابل تنظیم برای جابه‌جایی از سرور از دسترس خارج‌شده.
- **مسیریابی پیشرفته:** حالت‌های Global Proxy، Bypass Iran، Bypass LAN و Custom همراه با بررسی مسیر و قوانین DIRECT / PROXY / BLOCK.
- **Split Tunneling:** انتخاب برنامه‌هایی که از تونل VPN عبور می‌کنند.
- **مدیریت GeoIP و GeoSite:** فایل‌های داخلی، قوانین ایران، منابع جهانی و آدرس‌های سفارشی.
- **تنظیمات DNS و حریم خصوصی:** گزینه‌های DNS-over-HTTPS، فیلتر تبلیغات و ردیاب‌ها و ابزار بررسی نشت IP.
- **ابزارهای حرفه‌ای:** تنظیم uTLS Fingerprint، Fragment، Multi-Hop، آمار مصرف ترافیک، مدیریت پروفایل‌ها، QR و پشتیبان‌گیری/بازیابی.
- **رابط کاربری مدرن:** پشتیبانی فارسی و انگلیسی، چیدمان راست‌چین فارسی، Material 3 و طراحی الهام‌گرفته از Obsidian Glass.

### پنل‌های مدیریتی پشتیبانی‌شده

کد مدیریت پنل در پروژه برای خانواده‌های زیر پیاده‌سازی شده است:

**PasarGuard · Marzban · Rebecca · 3x-ui (Sanaei) · x-ui (Alireza) · YouPanel · Auto Detect**

سازگاری پنل به API و ساختار پیکربندی آن بستگی دارد؛ این موضوع به معنی سازگاری خودکار با تمام سرویس‌دهندگان یا تمام سرورهای VPN نیست.

### اتصال به سرورهای شخصی خودتان

۱. وارد بخش سرورها یا پروفایل‌ها شوید.

۲. لینک کانفیگ، آدرس Subscription، خروجی Base64، JSON خام Xray یا پروفایل QR را اضافه کنید.

۳. پروفایل واردشده و نوع پروتکل و ترنسپورت را بررسی کنید.

۴. پینگ یا تست اتصال بگیرید و سپس به سرور متصل شوید.

**توجه:** OrcaNet Client یک کلاینت VPN است، نه مبدل عمومی برای تمام سرویس‌های VPN. سرور شما باید از پروتکل و قالب کانفیگ پشتیبانی‌شده استفاده کند. سرویس‌هایی که فقط پروتکل اختصاصی یا برنامه غیرسازگار ارائه می‌کنند ممکن است قابل اتصال نباشند.

### تهیه اشتراک اختصاصی اورکا نت

برای خرید، تمدید و مشاهده طرح‌های اشتراک اختصاصی OrcaNet فقط از ربات رسمی تلگرام استفاده کنید:

<p align="center">
  <a href="https://t.me/OrcaNet_RoBot">
    <img src="https://img.shields.io/badge/تهیه_اشتراک_اورکا_نت-ربات_رسمی_تلگرام-229ED9?style=for-the-badge&logo=telegram&logoColor=white" alt="ربات رسمی تهیه اشتراک اورکا نت">
  </a>
  <br />
  <strong>https://t.me/OrcaNet_RoBot</strong>
  <br />
  <strong dir="ltr">@OrcaNet_RoBot</strong>
</p>

برای اطلاع از طرح‌ها، سرورها، شرایط IP ثابت و مراحل خرید به ربات مراجعه کنید. استفاده از کلاینت با کانفیگ‌های شخصی و سازگار شما نیازی به خرید اشتراک OrcaNet ندارد.

### دانلود برنامه

**آخرین نسخه منتشرشده: v4.0.27 — پیش‌انتشار (Pre-release)**

- [دانلود مستقیم فایل APK اندروید](https://github.com/AMIRTHRI/OrcaNet_Client/releases/download/v4.0.27/app-release.apk) — برای نصب مستقیم روی گوشی.
- [دانلود فایل AAB](https://github.com/AMIRTHRI/OrcaNet_Client/releases/download/v4.0.27/app-release.aab) — برای فرایندهای انتشار در فروشگاه‌ها.
- [صفحه انتشار، توضیحات و تمام فایل‌ها](https://github.com/AMIRTHRI/OrcaNet_Client/releases/tag/v4.0.27).

این نسخه فعلاً با وضعیت **Pre-release** منتشر شده است. برای کارکرد صحیح ورود با Google ممکن است لازم باشد SHA-1 گواهی امضای نسخه Release در تنظیمات پروژه Firebase ثبت شود.

### ساخت و تست پروژه

**پیش‌نیازها:** JDK 21، Android SDK Platform 36.1 و Android Build-Tools 36.0.0.

~~~bash
./gradlew --bootstrap-only
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
~~~

در ویندوز به‌جای ./gradlew از gradlew.bat استفاده کنید.

گردش‌کار GitHub Actions برای نسخه 4.0.27 با موفقیت ساخت Debug، تست‌های Unit/Robolectric، ساخت و امضای APK/AAB و انتشار Release را به پایان رسانده است. [گزارش اجرای CI](https://github.com/AMIRTHRI/OrcaNet_Client/actions/runs/47032691791).

### امنیت و استفاده مسئولانه

- فقط از پروفایل‌ها و اطلاعات پنل‌هایی استفاده کنید که مجوز دسترسی به آن‌ها را دارید.
- برای پنل‌های مدیریتی از HTTPS و گواهی معتبر استفاده کنید. فعال کردن گزینه TLS ناامن، بخشی از حفاظت گواهی را غیرفعال می‌کند و فقط برای پنلی که کاملاً به آن اعتماد دارید مناسب است.
- لینک اشتراک، QR، کلید خصوصی، اطلاعات ورود و مشخصات پنل را در فضای عمومی منتشر نکنید.
- کیفیت اتصال و سطح حریم خصوصی به سرور، پروتکل، دستگاه، شبکه و نحوه پیکربندی سرویس بستگی دارد.

</div>

---

## Project notes

- **Repository:** [AMIRTHRI/OrcaNet_Client](https://github.com/AMIRTHRI/OrcaNet_Client)
- **Build audit:** [BUILD_AUDIT.md](BUILD_AUDIT.md)
- **Release history:** [GitHub Releases](https://github.com/AMIRTHRI/OrcaNet_Client/releases)
- **Official subscription bot:** [t.me/OrcaNet_RoBot](https://t.me/OrcaNet_RoBot)

**License notice:** This repository currently has no LICENSE file. Public visibility on GitHub does not by itself grant permission to redistribute or reuse the source code. Add an explicit license before presenting the project as open source.

<p align="center">
  <sub>Designed for flexible connectivity — with OrcaNet or with your own compatible VPN infrastructure.</sub>
</p>
