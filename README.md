# OrcaNet — Android Xray VPN Client

OrcaNet is a modern Android VPN & proxy client powered by **Xray-core v26**, Jetpack Compose (Material 3 Obsidian Glass UI), and bilingual **English / Persian (RTL)** support.

---

## Key Features

- **Multi-Protocol & Transport Support:** VLESS, VMess, Trojan, Shadowsocks (`obfs-local` / `simple-obfs`), Hysteria2, WireGuard, SOCKS5, WS, gRPC (`multiMode`), HTTPUpgrade, SplitHTTP/XHTTP, TCP+HTTP, TLS, REALITY, and CDN routing.
- **Connection Doctor & Real-Delay Probing:** Automatic EOF/closed-pipe probe fallbacks (`gstatic`, `cp.cloudflare.com`, `detectportal.firefox.com`), Fragment diagnostic retry, and 1-tap Home remediation actions.
- **Smart Auto-Failover:** Threshold + cooldown protection (`3` consecutive failures + `60s` cooldown) to avoid rapid node thrashing.
- **Advanced Routing & GeoIP/GeoSite Hub:**
  - `Bypass Iran`, `Bypass LAN`, `Global Proxy`, and `Custom` modes
  - Live **Route Inspector / Simulator** (`DIRECT` / `PROXY` / `BLOCK`, plus `UDP:443` QUIC testing)
  - Built-in **Ad & Tracker Shield** (`geosite:category-ads-all` + core ad domains)
  - Resilient GeoIP/GeoSite updater with `Chocolate4U`, `Loyalsoldier`, `jsDelivr` CDN fallbacks, and Custom URLs
- **Obsidian Glass UI:** Animated telemetry, real-time speed sparklines, Quick Settings Tile, and per-app split tunneling.

---

## Project Structure

- `app/` — Android application module (Kotlin + Jetpack Compose)
- `.github/workflows/android-ci.yml` — Active CI workflow: builds a Debug APK and runs Unit/Robolectric tests in separate jobs
- `.github/workflows/release-apk.yml` — Active release workflow: builds Debug APK and, when signing secrets exist, signed Release APK/AAB and a GitHub Release
- `github-deploy/workflows/` — Synchronized copies of the workflows for export flows that cannot initially push `.github/`
- `gradle/libs.versions.toml` — Version catalog (AGP `9.1.1`, Kotlin `2.2.10`, Compose BOM)
- `gradle/wrapper/gradle-wrapper.properties` — Pinned Gradle `9.3.1` distribution and SHA-256 checksum
- `gradlew` / `gradlew.bat` — Checksum-pinned bootstrap for the official Gradle Wrapper JAR; it is downloaded lazily because it was not present in the supplied archive
- `app/libs/libv2ray.aar` — Bundled native Xray/V2Ray core (large binary; GitHub may show an advisory for files larger than 50 MB)

## Local Build & Testing

Prerequisites: **JDK 21**, Android SDK **Platform 36.1**, and Android Build-Tools **36.0.0** (the AGP 9.1.1 default).

```bash
# Prepare environment template when the project uses optional local secrets
cp .env.example .env

# Download and verify the official Gradle Wrapper JAR without starting Gradle
./gradlew --bootstrap-only

# Build an installable Debug APK
./gradlew :app:assembleDebug

# Run unit and Robolectric tests
./gradlew :app:testDebugUnitTest
```

On Windows, use `gradlew.bat` instead of `./gradlew`. The first normal Wrapper invocation downloads Gradle 9.3.1 and verifies the pinned distribution checksum. No production signing key is required for a Debug APK; a project-local `debug.keystore` is used only when present, otherwise AGP's standard debug key is used.

---

## Deploying & Publishing on GitHub

### 1. Push the project

Push the project root to your repository. The active workflows are already in `.github/workflows/`. If your initial export/push mechanism intentionally excludes `.github/`, copy the synchronized workflow files from `github-deploy/workflows/` into `.github/workflows/` and commit them:

```bash
mkdir -p .github/workflows
cp github-deploy/workflows/*.yml .github/workflows/
git add .github/workflows
git commit -m "Enable OrcaNet GitHub Actions"
git push
```

The bundled `app/libs/libv2ray.aar` is about 60 MB. GitHub may warn about its size (over 50 MB), but that warning alone is not a build failure. Do not remove the AAR: it contains the app's native VPN core and ABI libraries.

### 2. Continuous Integration

`Android CI` runs two independent jobs:

- **Build debug APK** — builds and uploads `OrcaNet-debug-apk-*` as a downloadable workflow artifact.
- **Unit and Robolectric tests** — runs `:app:testDebugUnitTest` and uploads test reports.

The jobs are intentionally independent: a transient Maven/Robolectric dependency-download failure no longer prevents the APK build job from running. Dependency/network failures are retried up to three times with refreshed dependencies; compilation and assertion failures are not retried.

### 3. Publishing a signed Release APK / AAB

Add all three **Repository Secrets** under `Settings -> Secrets and variables -> Actions`:

- `RELEASE_KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w 0 my-upload-key.jks` on Linux)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Password for key alias `upload`

Then push a version tag or run **Actions -> Release APK & AAB -> Run workflow**:

```bash
git tag v4.1.0
git push origin v4.1.0
```

When the three secrets are valid, the workflow verifies the `upload` alias, builds a signed Release APK and AAB, and publishes them in a GitHub Release. Without production signing secrets, it builds only an installable Debug APK artifact and does **not** publish an unsigned APK/AAB as a production release.

### Security notes

- Android Auto Backup is disabled because local preferences and databases can contain VPN profiles, panel credentials/tokens, license state, and Telegram bot credentials.
- Cleartext HTTP and the per-panel `allowInsecureTls` option remain available for compatibility with older/self-signed control panels. Prefer HTTPS with a valid certificate; enable insecure TLS only for a panel you explicitly trust.
- Legacy `ORCA1` portable-license integrity tags are generated and checked in the client using a constant embedded in the APK. This detects accidental edits but is **not** a cryptographically secure signature against a determined attacker. A future secure licensing format should be signed by a private key held only by a trusted backend (for example Ed25519), with the public key embedded in the app. Do not treat the current offline format as tamper-proof.

---

## راهنمای فارسی انتشار و دیپلوی در گیتهاب

1. کل پوشه پروژه را به مخزن GitHub منتقل کنید. Workflowهای فعال از قبل در مسیر `.github/workflows/` قرار دارند. اگر ابزار Push اولیه این مسیر را منتقل نکرد، فایل‌های همگام‌شده پوشه `github-deploy/workflows/` را به `.github/workflows/` کپی و Commit کنید.
2. در GitHub Actions دو گردش مستقل اجرا می‌شود: یکی برای ساخت Debug APK و دیگری برای تست‌های Unit/Robolectric. شکست تست، مانع اجرای Job ساخت APK نمی‌شود.
3. برای انتشار نسخه Release امضاشده، سه Secret با نام‌های `RELEASE_KEYSTORE_BASE64`، `STORE_PASSWORD` و `KEY_PASSWORD` ثبت کنید. Alias کلید باید `upload` باشد. بدون این Secrets فقط Debug APK به‌عنوان Artifact ساخته می‌شود و Release عمومی منتشر نمی‌شود.
4. برای ساخت نسخه جدید، یک Tag مانند `v4.1.0` بسازید و Push کنید؛ یا Workflow انتشار را به‌صورت دستی اجرا کنید.

برای جزئیات تغییرات، محدودیت‌های تست و ریسک‌های امنیتی، فایل `BUILD_AUDIT.md` را ببینید.
