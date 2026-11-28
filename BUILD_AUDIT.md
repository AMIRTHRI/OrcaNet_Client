# OrcaNet Client — Build, Release & Source Audit

**Review date:** 2026-11-28  
**Scope:** Supplied ZIP archive, Android Gradle configuration, GitHub Actions, Android manifest/security configuration, selected VPN/network/licensing code paths, test inventory and bundled native library.

## Executive result

The supplied archive was structurally intact, but it was not ready for a reproducible CI build. It was missing the Gradle launcher scripts and Wrapper JAR, did not contain active workflows under `.github/workflows/`, and the debug signing configuration relied on a local key that was absent from the archive. The previous GitHub Actions run failed during `:app:testDebugUnitTest` while downloading a Robolectric runtime dependency; because tests and APK assembly were sequential in that workflow, the APK task was skipped.

The project has been updated to make the build path deterministic, separate APK production from test execution, and preserve the ability to publish a signed release when the repository owner supplies the production signing secrets.

**Important:** An APK was not built in this review environment. The environment had no Android SDK, no installed Gradle distribution, and could not resolve external hosts to download Gradle/Maven artifacts. The edits below were statically validated, but the first full build and test result must come from GitHub Actions or a machine with the Android SDK and network access.

## Changes applied

### Build system and reproducibility

- Added Unix and Windows Gradle launcher scripts. They lazily download the official Gradle 9.3.1 Wrapper JAR and verify its SHA-256 before executing it. The JAR is not committed as an unverified binary.
- Pinned the Gradle 9.3.1 distribution checksum in `gradle/wrapper/gradle-wrapper.properties` and increased the wrapper network timeout.
- Added a bootstrap-only mode so GitHub Actions can fetch and validate the Wrapper JAR before `gradle/actions/setup-gradle@v4` checks it and restores its cache.
- Moved version overrides and ordinary build-script declarations below the `plugins {}` block in `app/build.gradle.kts`; Gradle Kotlin DSL requires the plugins block to appear before ordinary script statements.
- Added optional tag/CI version overrides (`orcaVersionCode`, `orcaVersionName`).
- Kept a custom AI Studio debug key when one exists, but fall back to AGP's generated debug signing config when a clean export has no ignored `debug.keystore`. This avoids requiring a private key just to assemble a Debug APK.
- Bounded Gradle workers and Robolectric test-worker memory to reduce pressure on hosted runners.

### CI and release workflows

- Added active workflows at `.github/workflows/android-ci.yml` and `.github/workflows/release-apk.yml`.
- Kept matching copies in `github-deploy/workflows/` for export tools that omit the `.github/` directory.
- Corrected the Android SDK package to `platforms;android-36.1`, matching the project's `compileSdk` minor API level 36.1; the workflows install Build-Tools 36.0.0, the AGP 9.1.1 default.
- Split CI into independent Debug APK build and Unit/Robolectric test jobs. A test/dependency failure can no longer cause the APK build job to be skipped.
- Added bounded retries with dependency refresh for network/repository resolution errors only. Compilation errors and assertion failures fail immediately rather than being hidden by retries.
- Uploads APK and test reports as workflow artifacts.
- Release workflow validates the signing secrets and verifies the expected keystore alias (`upload`) before attempting the signed Release APK/AAB. Without all three secrets it produces a Debug APK artifact only; it does not publish an unsigned production release.

### Source and security fixes

- Fixed the panel API in-memory CookieJar. Cookies are now sent only when not expired and when OkHttp confirms that the request URL matches their domain, path and Secure constraints.
- Cookie replacement now uses the cookie identity tuple `(name, domain, path)`, so two same-name cookies scoped to different paths no longer overwrite each other.
- Disabled Android Auto Backup. The app's local settings/database can include VPN profile data, panel credentials/tokens, license state and Telegram bot credentials; backing these up to a user's cloud/device migration was not safe as a default.
- Preserved the bundled `libv2ray.aar`; it is required for the native VPN core and includes the supported ABI libraries. Its 60,437,926-byte size can trigger GitHub's advisory for files over 50 MB, but that warning alone is not a build failure.
- Updated the README with current build, CI, release and signing instructions.

## Review findings that remain open

1. **Legacy portable license format (`ORCA1`) is not cryptographically tamper-proof.** The current integrity tag uses a constant embedded in the APK, only retains a short truncated digest, and does not cover important entitlement fields such as `trafficLimitBytes`, `durationDays`, `grantType` and `title`. Those fields can be edited without recomputing the tag; a determined user can also reverse-engineer the constant and generate modified keys. It was not silently replaced because doing so would invalidate existing offline keys and the app currently has no trusted signing backend/private-key flow. A secure migration should introduce a new version (for example Ed25519 signatures generated only by a backend-held private key, with the public key embedded in the app) while retaining read-only compatibility for existing ORCA1 keys during migration.
2. **HTTP and optional insecure TLS are compatibility features with security costs.** Global cleartext traffic remains permitted for legacy user-configured panels, and the explicit `allowInsecureTls` option disables certificate and hostname verification for that panel. The default is strict TLS. Use HTTPS with a publicly trusted certificate and leave the insecure option off except for a panel that is deliberately trusted.
3. **Firestore authorization was inspected but not emulator-tested here.** The rules include a default-deny fallback and explicit admin/user checks; license documents intentionally permit authenticated `get` by a valid document ID to support redemption. The Firebase emulator test file is present, but this archive does not include a complete npm test harness/lockfile and the emulator was not available in this environment.
4. **No release keystore was included, as expected.** To create a Play/store-ready APK and AAB, configure GitHub Repository Secrets `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD`. The JKS must contain the key alias `upload`. Do not commit the keystore or passwords.
5. **No source-level change can guarantee a successful build until the external dependency can be downloaded.** The original failure named `org.robolectric:nativeruntime-dist-compat:1.0.18` from Maven Central. The new CI retries transient download failures and isolates tests from the APK job, but a persistent 403/429/5xx, repository outage, or a genuine code/test failure still requires its exact GitHub log to diagnose.

## Validation performed in this environment

- Original ZIP integrity: passed (`ZipFile.testzip()` returned no corrupt member).
- XML parsing: passed for all 14 XML files under `app/src/main`.
- Workflow YAML parsing: passed for both active workflows.
- Workflow mirror parity: passed; `.github/workflows/` and `github-deploy/workflows/` copies match.
- Shell syntax: passed for `gradlew` (`sh -n`) and `scripts/gradle-retry.sh` (`bash -n`).
- Required file, build-script order, backup policy and checksum-pin assertions: passed.
- Gradle/Kotlin compilation, Android packaging, Robolectric/unit tests, Firestore emulator tests and device runtime tests: **not run** (no Android SDK/Gradle install and outbound dependency resolution was unavailable here).

## After uploading this ZIP to GitHub

1. Push the project root, including `.github/workflows/`, to the intended repository.
2. Open **Actions → Android CI**. Check the independent **Build debug APK** and **Unit and Robolectric tests** jobs. Download the APK from the build job's Artifacts section even if the test job fails.
3. For a production release, add the three signing secrets and push a version tag such as `v4.1.0`, or run **Actions → Release APK & AAB** manually.
4. If the build still fails, share the exact failing Gradle task and its first `Caused by:` section; do not change dependency versions based only on a generic `Dependency resolution failed` summary.
