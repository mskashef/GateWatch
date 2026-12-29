# Third-Party Notices

GateWatch is licensed under the GNU General Public License v3.0 or later (see `LICENSE`).
It incorporates the following open-source components:

## 1. zdtun (Zero Dep Tunnel)
- **Author:** Emanuele Faranda
- **Repository:** https://github.com/emanuele-f/zdtun
- **Vendored commit:** `041375661a980d4d8a37ce88985f9056c334281e`
- **License:** GNU Lesser General Public License v3.0 or later (LGPL-3.0-or-later)
- **Location:** `app/src/main/cpp/third_party/zdtun/` (copy of license in `app/src/main/assets/licenses/zdtun-LGPL-3.0.txt`)

## 2. Shabnam Font
- **Authors:** Saber Rastikerdar and contributors
- **License:** SIL Open Font License 1.1 (OFL-1.1)
- **Location:** `app/src/main/res/font/` (copy of license in `app/src/main/assets/licenses/shabnam-OFL.txt`)

## 3. AndroidX, Kotlin, Room, Material Icons
- **License:** Apache License 2.0

## 4. BouncyCastle (`bcpkix-jdk18on` / `bcprov-jdk18on`)
- **Purpose:** On-device local Root CA and short-lived leaf certificate generation for opt-in, temporary single-app HTTPS inspection.
- **License:** MIT License (Legion of the Bouncy Castle)

## 5. Xray-core / AndroidLibXrayLite (`libv2ray.aar`)
- **Repository:** https://github.com/2dust/AndroidLibXrayLite (wraps https://github.com/XTLS/Xray-core)
- **Version:** `v26.12.22`
- **Purpose:** Embedded local V2Ray/Xray proxy core (VLESS/REALITY, VMess, Trojan, Shadowsocks) running inside GateWatch's own UID for native Always-on VPN & Lockdown support.
- **License:** Mozilla Public License 2.0 (MPL-2.0)
- **Location:** `app/libs/libv2ray.aar` (gitignored; download from official GitHub releases)

## 6. v2rayNG (reference / adapted subscription & delay-test patterns)
- **Repository:** https://github.com/2dust/v2rayNG
- **License:** GNU General Public License v3.0 (GPL-3.0)

## 7. ZXing & zxing-android-embedded
- **Purpose:** Offline QR code scanning and generation for server share links.
- **License:** Apache License 2.0
