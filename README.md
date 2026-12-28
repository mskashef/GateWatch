<p align="center">
  <img src="docs/gatewatch-icon.png" alt="GateWatch logo" width="128" />
</p>

# GateWatch

**Local, open-source Android network metadata monitor** — a companion project to Watchdog (`com.mskashef.watchdog`).

GateWatch uses Android's `VpnService` API with the **`zdtun`** (LGPL-3.0) network engine to monitor network metadata **100% locally on your device**, with no remote server, no analytics, and no always-on HTTPS decryption.

---

## Features (Phase 1)

- **Metadata logging per app:** App name / UID, domain (passively extracted from DNS, TLS ClientHello SNI, and plaintext HTTP `Host` header), destination IP & port, protocol (TCP/UDP/ICMP/ICMPv6), IPv4/IPv6, TX/RX bytes & packet counts, timestamps, and connection state.
- **Capture modes:**
  - **All apps** — accurate UID attribution via `ConnectivityManager.getConnectionOwnerUid(...)` (Android 11+).
  - **Single app** — routes only the selected app via `VpnService.Builder.addAllowedApplication(...)`.
- **No always-on HTTPS decryption:** Preserves Android 7+ CA security and works cleanly with certificate-pinned apps.
- **Local storage & export:** Stored locally in Room (SQLite WAL) with configurable retention days and one-tap **CSV / JSON** export via Android Storage Access Framework (zero storage permission needed).
- **Modern UI:** Jetpack Compose + Material 3, bilingual **Persian (RTL)** & **English (LTR)** with **Shabnam** font, **Light / Dark / AMOLED / System** themes (plus Material You dynamic color on Android 12+), and **Gregorian / Solar Hijri (Shamsi)** calendars.
- **Privacy by design:** `INTERNET` permission is used strictly to forward `VpnService.protect()`-ed local tunnel traffic. GateWatch makes zero backend, telemetry, or update requests.

---

## فارسی (خلاصه)

**GateWatch** یک اپلیکیشن متن‌باز و کاملاً محلی اندروید برای پایش متادیتای شبکهٔ گوشی و اپ‌ها با `VpnService` و موتور پایدار `zdtun` است (مکمل پروژهٔ Watchdog).

- ثبت متادیتا برای هر اپ (نام اپ/UID، دامنه از DNS/TLS SNI/HTTP Host، IP، پورت، پروتکل، حجم ارسال/دریافت، زمان)
- حالت پایش **همهٔ برنامه‌ها** و **تک‌برنامه**
- بدون رمزگشایی همیشه-روشن HTTPS
- کاملاً محلی (بدون سرور/آنالیتیکس) + خروجی محلی **CSV / JSON**
- دوزبانه فارسی (RTL) و انگلیسی (LTR) با فونت Shabnam، تم روشن/تیره/AMOLED و تقویم میلادی/شمسی

---

## Build Without Android Studio (Windows)

Prerequisites:
- JDK 17 (e.g. `%LOCALAPPDATA%\ytdl-toolchain\jdk-17`)
- Android SDK (`platforms;android-35`, `build-tools;35.0.0`, `ndk;27.2.12479018`, `cmake;3.22.1`)

Create `local.properties` pointing to your Android SDK, then run:

```bat
build-apk.bat --console=plain
```

Output release APK: `app\build\outputs\apk\release\app-release.apk`

Run unit tests:

```bat
gradlew.bat testDebugUnitTest --console=plain
```

### Release Signing

Never commit `.jks`, `.keystore`, or `signing.properties`. Provide a local `signing.properties` or `keystore.properties` in the project root with:

```properties
storeFile=/path/to/your-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

---

## License

GateWatch is licensed under **GPL-3.0-or-later** (see [LICENSE](LICENSE)).
See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party component licenses (`zdtun` LGPL-3.0, `Shabnam` OFL-1.1, AndroidX/Kotlin Apache-2.0).
