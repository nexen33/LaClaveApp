<div align="right">
  <a href="./README.md">简体中文</a> | <strong>English</strong> | <a href="./README_de.md">Deutsch</a>
</div>

# La Clave | Local Offline Password Manager App 🗝️

![Platform](https://img.shields.io/badge/Platform-Android-green?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![Room](https://img.shields.io/badge/Database-Room%20SQLite-4CAF50)
![License](https://img.shields.io/badge/License-CC%20BY--NC--SA%204.0-red)
![Network](https://img.shields.io/badge/Network-0%20Internet%20Permission-success)
![Version](https://img.shields.io/badge/Version-v1.3.5-blue)

> *"Salted. Hashed. Locked."*

<p align="center">
  <a href="https://nexen33.github.io/LaClaveApp/"><img src="https://img.shields.io/badge/Visit-Project_Homepage-365A60?style=for-the-badge&logo=googlechrome&logoColor=white" height="26" alt="Project Homepage" /></a>&nbsp;&nbsp;<a href="https://github.com/nexen33/LaClaveApp/releases/download/v1.3.5/La.Clave_v1.3.5_release.apk"><img src="https://img.shields.io/badge/Download-La_Clave_Latest_APK-69969C?style=for-the-badge&logo=android&logoColor=white" height="26" alt="Download APK" /></a>
</p>

<p align="center">
  <a href="https://github.com/nexen33/LaClaveApp/releases/download/v1.3.5/La.Clave_v1.3.5_release.apk">
    <img src="https://github.com/user-attachments/assets/7f8132d8-4809-4338-a305-aba4018e0304" width="100%" alt="La Clave v1.3.5" />
  </a>
</p>

---

## What is La Clave?

For anyone used to jotting down accounts and passwords in a notes app, seeing even Smartisan Notes get sold off and packed with AI features naturally raises serious privacy concerns.

**La Clave** started from a simple goal: build a personal password manager that is **100% offline, fast to search, and properly encrypted**.

**No cloud sync. No background telemetry. Your data stays visible to you alone.**

Since v1.2.0, the entire app dropped WebView and was rewritten from scratch in pure native **Kotlin + Jetpack Compose**. Up through the latest **v1.3.5**, we have added system-native Autofill, Android 14+ purely offline Passkeys, purely offline TOTP / HOTP / Steam 2FA (with multi-account shared binding), offline third-party vault import & open-format export, customizable random password & passphrase generation, custom foreground/background auto-lock, vault category sorting & filtering, and Chinese / English / German support—paired with dark mode refinements and fluid global motion so everyday use feels just as good as its security baseline.

---

## Core Features & Security Philosophy

### 🛡️ 1. Local Storage with Hardware-Backed Encryption
* **Zero Internet Permission**: `android.permission.INTERNET` is completely absent from the manifest. All fonts, icons, and the offline weak-password dictionary ship inside the APK—the app physically cannot talk to the network.
* **Hardware Keystore Envelope + Room Column Encryption**: Account titles, usernames, passwords, notes, autofill bindings, and TOTP secrets are each encrypted per column with **AES-256-GCM** inside a local Room database. The master key is wrapped by Android Keystore / StrongBox hardware and wiped synchronously from memory the moment the app exits.
* **Anti-Brute-Force Hardening**: Master PIN verification uses 600,000 rounds of salted PBKDF2-HMAC-SHA256 with constant-time comparison and a clock-tamper-resistant lockout state machine.
* **Upgraded `.laclave` Encrypted Backups**: Choose on export whether to include Autofill bindings, Passkeys, and All / Linked-only TOTP entries. Before touching disk, the app performs an in-memory self-decryption check on encrypted blocks to rule out broken backups, while staying 100% backward compatible with older `.laclave` and legacy `.txt` backups.

### 👁️ 2. Anti-Snooping Protections
* **Customizable Smart Auto-Lock**: Freely configure the foreground inactivity lock timeout (default 40s, 10–180s; stays at least 60s while creating a new entry so you aren't locked out mid-typing) and the background lock timeout (default 8s, 5–60s) independently in Settings with immediate effect; exits cleanly 10 seconds after foreground locking if idle.
* **Optional Scrambled PIN Keypad**: Randomizes digit positions on every unlock so nobody over your shoulder can trace your taps. Enabled by default.
* **Precise Anti-Capture Protection (`FLAG_SECURE`)**: Unconditionally blocks screenshots on PIN and biometric prompts; elsewhere, dynamically triggers whenever a password eye toggle is revealed or a plaintext secret input is non-empty, while independently protecting recent-apps thumbnails.
* **Three-Tier Clipboard Auto-Clear**: Passwords and notes are flagged as sensitive on Android 13+ (hidden from system bubbles and IME history), while usernames and TOTP codes keep plain previews for quick verification. A pure-native three-tier guard (foreground timer + background alarm receiver + window-focus sweep) reliably wipes secrets (60s for passwords & HOTP; exact remaining period for TOTP).
* **Optional Password Copy Toggle + Post-Gen Quick Copy**: One-tap copy in search and vault cards, which can be turned off anytime in Settings. Even when disabled, generating a random password or passphrase in the account editor offers a temporary one-tap copy button so you can paste it right away during sign-up.

### 🔐 3. Purely Offline 2FA (TOTP / HOTP / Steam)
* **Offline Code Generation & QR Scanning**: Pure-Kotlin RFC 6238 TOTP (`SHA1/256/512`, 6/8 digits, custom periods), **RFC 4226 HOTP counter-based codes**, and **Steam Guard 5-character codes**, wiping decoded secret bytes in `finally` right after computing. Includes a zero-GMS, zero-telemetry offline QR scanner built on `CameraX + ZXing-CPP`.
* **Multi-Account Shared Binding & Home Quick-Expand Panel**: Share a single authenticator across multiple accounts with live binding counts, and refreshing an HOTP code increments monotonically across all linked accounts. Link codes directly inside account cards, or turn on the Home quick-expand button to reveal a clean TOTP/HOTP list right above search—tap to copy, long-press to reorder (order persisted solely via one-way SHA-256 hashes, never plaintext secrets).
* **13-Source 2FA Migration**: Import from 13 major authenticators and password managers (now including **Stratum**, plus multi-batch QR scanning and direct decryption of select encrypted formats), export in encrypted (`.laclave-otp`) or plain (`.txt`) format, and manage all codes in one dialog (see compatibility table below).

### ⚡ 4. System-Native Autofill (with TOTP Integration)
* **One-Tap Fill & Inline Suggestions**: Built on Android's native `AutofillService`, supporting Android 11+ keyboard inline chips (IME-dependent) and dropdown menus after biometric or PIN verification.
* **Auto-Copy TOTP & Dedicated 2FA Page Fill**: Optionally calculates and copies the linked TOTP / HOTP code when filling a password; on standalone 2FA screens, supports single-box, 6/8-box, and Steam 5-box split inputs while actively filtering out SMS codes and credit card CVVs.
* **Granular App & Domain Binding**: Bind installed apps or web domains directly in the edit drawer; unbound pages get smart title-based recommendations with optional auto-remember after manual selection.
* **Auto-Save & Quiet Mode**: Supports login/registration save prompts with manual password fallback when sites pre-mask new passwords. Never reads ciphertext or leaks saved sites while locked; supports "Only show autofill on bound items" and disabling save prompts, with a plain-language guide built into Settings.

### 🔑 5. Purely Offline System Passkeys (Android 14+)
* **Native System-Level Passwordless Sign-In**: Built natively on Android 14+ `CredentialProviderService` (zero internet, zero GMS) with pure-Kotlin WebAuthn L3 / CTAP2 CBOR and `ES256 / Ed25519 / RS256` auto-negotiated signing. Includes an offline trusted browser signature allowlist and native app signature verification for creating and using Passkeys in browsers, native apps, and cross-device desktop QR verification.
* **Unified with Autofill, Zero Extra Clutter**: On Android 14+, Settings merges both into "Autofill & Passkeys"—a single master switch stays 100% synced with true OS state, paired with a dual-tab "Autofill / Passkeys" guide; Android 13 and below hide Passkey UI automatically to stay clean.
* **Flexible Account Linking & Standalone Usability**: Uses `HKDF-SHA256` blind indexes to leak zero saved sites while locked. Creating a Passkey suggests matching vault accounts automatically, or lets you save it standalone without linking—standalone Passkeys sign in normally too, and can be linked anytime later directly from a matching account's edit drawer.
* **Central Management & Safe Phone Migration**: Inspect details, unlink, delete with countdown protection, or clear all Passkeys from the edit drawer or "Manage Passkeys" in Settings. Migrate Passkeys safely via encrypted `.laclave` backups or import offline from Bitwarden / KeePass / FIDO CXF; open-format plaintext exports never include Passkey private keys.

### 🚀 6. Fast Search, Third-Party Import/Export & Strong Passwords / Passphrases
* **6-Tier Smart Search & Vault Sorting/Filtering**: Supports prefix priority, letter-over-digit ranking, unordered multi-word queries, and glued-word splitting with screen-height-aware result caps. Vault categories support Autofill / TOTP / Passkey filtering and oldest / newest / A–Z sorting, with long-press on any card opening the edit drawer.
* **14-Source Offline Third-Party Vault Import**: Purely offline parser covering 14 mainstream browsers, password managers, and FIDO CXF exports (including Passkey migration) with automatic format detection, masked dry-run preview, and non-destructive merge (never silently overwrites existing passwords; see table below).
* **Open-Format Export (Zero Lock-In)**: Export as standard JSON (recommended—keeps categories, multiple URLs, and TOTP) or plain RFC 4180 CSV, gated by a plaintext warning, explicit checkbox, and biometric/PIN re-authentication.
* **Customizable Random Password / Passphrase Generator & Weak-Password Alerts**: Built-in dual-mode generator—standard mode offers 6–32 characters, per-class toggles, ambiguous-character exclusion, and weighted high-compatibility symbols; one tap switches to **Passphrase mode** (3–6 words from the official offline EFF Large Wordlist, readable and length-bounded). Backed by a compact 35,000+ offline weak-password dictionary that silently avoids weak patterns and discreetly flags weak manual entries.
* **Smart Clipboard Convert & Auto Backup Discovery**: Paste paragraph text for one-tap regex batch import; "Restore Vault" automatically locates the latest `.laclave` or legacy `.txt` backup in your dedicated folder.

### 🎨 7. Secure, Yet Effortlessly Polished
* **Fluid Motion & Multi-Tier Dark Mode**: Spring drawers, dual-drawer magnetic coordination, in-place modal micro-zoom with Gaussian blur, flicker-free smooth text-breath transitions when switching languages or password generator modes, cool slate multi-tier dark surfaces with soft 16-color adaptation, and zero-permission subtle global haptics (toggleable in Settings).
* **Dual Settings Palettes & EN/DE/ZH i18n**: Clean "one group, one accent" Settings hierarchy with smooth in-place Classic / Soft palette switching; instant reload-free switching across Simplified Chinese, English, and German, plus automatic single-column rounded capsule layout in the Vault when long EN/DE category labels are present.
* **3-Tier Typography & Compact APK**: Independent Small / Standard / Large font scaling paired with 392dp adaptive viewport scaling for consistent legibility across screen sizes.
* **Strong Biometric Hardware Enforcement**: Strictly enforces hardware-backed `BIOMETRIC_STRONG` (real fingerprint / 3D structured-light face), blocking weak 2D face unlock.
* **Quick Release Check**: Dedicated "Update" pill in Settings footer (and double-tapping the About logo) jumps straight to GitHub Releases in your browser while the app itself remains 100% offline.

⚠️⚠️⚠️ **Default App PIN: 1234 (Please change it as soon as possible)** ⚠️⚠️⚠️

---

## Import / Export Compatibility

| Feature | Formats & Support Details |
| :--- | :--- |
| **Native Encrypted Export** | Exports to La Clave's dedicated `.laclave` format (V2: 600,000-round PBKDF2-HMAC-SHA256 + AES-256-GCM + in-memory pre-flight self-decryption check). Optionally carries Autofill bindings, Passkeys (independent encrypted block, shown on Android 14+ or when Passkeys exist), and All / Linked-only TOTP entries; writes directly to `Documents/LaClave/` with automatic system file-picker fallback. |
| **Native Encrypted Restore** | Auto-discovers or manually picks `.laclave` (V2) and legacy `.txt` (V1 OpenSSL encrypted) backups with single-transaction atomic restore and 100% forward/backward compatibility. Strictly rejects unencrypted plaintext JSON files. |
| **Open-Format Export** | Exports as **Standard JSON** (Bitwarden-compatible schema, recommended—preserves categories, multiple URLs, and TOTP/HOTP) or **Generic CSV** (RFC 4180, preserves leading/trailing password spaces). Gated by plaintext warning, risk confirmation, and biometric/PIN re-authentication for lock-in-free migration *(for security, plaintext exports never include Passkey private keys)*. |
| **Third-Party Vault Import** | Supports **CSV / JSON / ZIP (`.1pux` / Dashlane / Proton Pass) / XML (KeePass 2.x)** with auto-detection across 14 sources: **Chrome, Apple Passwords / Safari, Firefox, Bitwarden (incl. Passkeys), 1Password, KeePass (incl. `KPEX_PASSKEY`), Proton Pass, LastPass, Dashlane, Enpass, NordPass, Keeper, FIDO CXF (Passkey migration), and Generic CSV**. *(Proprietary encrypted formats like `.kdbx` or encrypted JSON display clear guidance to export an open format first.)* |
| **TOTP Export** | Dual-mode export: ① **Encrypted** `.laclave-otp` (600,000-round PBKDF2 + AES-256-GCM + pre-flight self-check); ② **Plaintext** `.txt` (line-by-line standard `otpauth://` URIs including HOTP and Steam Guard parameters, ready for most 2FA apps). |
| **TOTP Import** | Supports 13 sources with auto-detection: **La Clave (`.laclave-otp`/`.txt`), Google Authenticator (multi-batch live QR scan / gallery QR image / `otpauth-migration://` URI), 2FAS (plain & encrypted `.2fas`), andOTP (plain & encrypted `.aes`), Stratum (plain JSON & Legacy `.authpro` direct decrypt, guided notice for Strong encrypted files), Aegis, Bitwarden, 1Password (`.1pux`/CSV), LastPass, Proton Authenticator, Ente Auth, Raivo OTP, and Generic `otpauth://` / `steam://` text**. *(Full support for RFC 6238 TOTP, RFC 4226 HOTP counter codes, and Steam Guard 5-char codes.)* |

---

## Permissions Transparency

All permissions declared in La Clave's Android manifest and their exact technical purpose:

| Permission | Status | Purpose & Technical Clarification |
| :--- | :---: | :--- |
| **Internet Access** (`INTERNET`) | **❌ Physically Removed** | **Never declared.** Hard-blocked at the OS level—even injected code cannot initiate any network request. |
| **Biometric Auth** (`USE_BIOMETRIC`) | **Declared** | Invokes system fingerprint or 3D face sensors for fast unlock and high-risk export re-authentication. Biometric templates stay strictly inside hardware. |
| **Camera** (`CAMERA`) | **On-Demand** (`required="false"`) | Requested only when actively scanning TOTP / Google Auth QR codes. Decodes frames purely in RAM, saves zero photos/videos, and releases hardware immediately on close or lock. |
| **Overlay Window Shield** (`HIDE_OVERLAY_WINDOWS`) | **Declared** (Normal) | Hides non-system third-party overlay windows on Android 12+ across the vault, Autofill, and Passkey auth screens (paired with obscured-touch filtering to block Tapjacking); auto-granted with zero network capability. |
| **Read Storage** (`READ_EXTERNAL_STORAGE`) | **Conditional** (`maxSdkVersion 32`) | Used only on Android 12 and below to auto-scan `Documents/LaClave` for encrypted backups; Android 13+ relies on Scoped Storage and the system file picker without this permission. |
| **Write Storage** (`WRITE_EXTERNAL_STORAGE`) | **Conditional** (`maxSdkVersion 32`) | Used only on Android 12 and below to write backups into `Documents/LaClave`; automatically inactive and never requested on Android 13+. |
| **Cloud Backup & D2D Transfer** (`allowBackup="false"` + `dataExtractionRules`) | **❌ Force Disabled** | Strictly blocks Android cloud auto-backup, `adb backup`, and Android 12+ Device-to-Device (D2D) silent transfers so local sandbox data never leaves your phone uninvited. |

---

## Tech Stack

* **Language & Concurrency**: Kotlin + Coroutines / StateFlow
* **Native Declarative UI**: Jetpack Compose + Material 3
* **Local Persistence**: Room SQLite (column-level encryption) + Jetpack DataStore
* **Cryptography & Security**:
  * Vault encryption: Native `javax.crypto` **AES-256-GCM**
  * Hardware key wrapping: **Android Keystore / StrongBox**
  * PIN hardening: 600,000-round **PBKDF2-HMAC-SHA256** with constant-time verification
  * Legacy compatibility: Built-in migrator & decryptor for v1.1.x data and OpenSSL/CryptoJS `.txt` backups
* **Offline QR, 2FA & Passkeys**: `CameraX` + `ZXing-CPP` offline QR decoding; zero-dependency pure-Kotlin RFC 6238 TOTP, RFC 4226 HOTP & Steam Guard 5-char engine; zero-GMS Android 14+ `CredentialProviderService` (pure-Kotlin CTAP2 CBOR + JCA ES256 / Ed25519 / RS256 WebAuthn L3)
* **Password Security & i18n**: 35,000+ compressed FNV-64 offline weak-password hash table (zero-String-GC binary search) & official offline EFF Large Wordlist; decoupled compile-time-safe ZH/EN/DE i18n package
* **Offline Assets**: Packaged Compose Material Icons & custom vector icons, 2K high-quality WebP assets, and bundled brand typography

---

## System Compatibility & Requirements

* **Minimum Requirements (Offline Vault Core)**:  
  **Android 8.0 (API 26)+** *(APK `minSdk` is Android 7.0, though Autofill requires Android 8.0+ and 8.0+ is strongly recommended)*.
* **Standard Requirements (Full Autofill + Keyboard Inline Suggestions)**:  
  **Android 11 (API 30)+** with an inline-capable IME (e.g., Gboard, WeChat Keyboard).
* **Full Experience (Real-Time Blur + Clipboard Privacy + Native Browser Autofill)**:  
  **Android 12+ (Android 13 / API 33+ recommended)**.
* **Complete Feature Set (Including System Offline Passkeys)**:  
  **Android 14 (API 34)+** *(Native `CredentialProviderService` is introduced in Android 14; Android 13 and below automatically hide Passkey UI, while preserving, managing, and re-exporting any Passkeys restored from an encrypted backup)*.
* **Compatibility Note**:  
  Some heavily stripped legacy OEM ROMs (e.g., Android 8.x-based SmartisanOS) partially removed AOSP `AutofillService`; browser autofill and Passkey support also depend on each browser's third-party credential provider integration.

---

## How to Download, Install & Update

### 📥 First-Time Installation
1. Open the **[Releases](https://github.com/nexen33/LaClaveApp/releases)** page on the right and download the latest `La.Clave_v1.3.5_release.apk`.
2. Open it on your Android device to install. Because the app is independently signed outside commercial app stores, Android may show an "Unknown app" prompt—expand details and tap "Install anyway".

### 🔄 Seamless Upgrades
* Every release is signed with the **same persistent private keystore**.
* Just download the newer APK and install it directly over your existing installation—Android verifies signature continuity and upgrades cleanly while **preserving 100% of your local vault data and preferences**.

---

## Frequently Asked Questions (FAQ)

### Q1: If I forget my master PIN, can I recover my data?
> **No cloud reset backdoor, but you can restore from an offline backup.**  
> Because La Clave is zero-knowledge and 100% offline, nobody can remotely reset your PIN.  
> **As long as you have exported an encrypted backup (`.laclave`)**: simply **uninstall & reinstall the app (or clear app storage)**, set a new master PIN, tap "Restore Vault", pick your backup file, and enter your backup password to restore everything.  
> *We strongly recommend exporting an encrypted backup whenever you add important accounts.*

### Q2: How do I move my vault to a new phone?
> 1. On your old phone, open Settings and tap "Export Vault" to save your encrypted `.laclave` file;
> 2. Transfer the file via Bluetooth, USB cable, or local share to your new phone;
> 3. Install La Clave on the new phone, set a master PIN, tap "Restore Vault", select the file, and enter your backup password.

### Q3: Why no WebDAV, OneDrive, or cloud auto-sync?
> "Strictly offline" is the foundation of La Clave. Any cloud sync channel breaks our physical zero-internet guarantee and expands your attack surface to remote servers and APIs. Moving an encrypted backup file over local media remains the simplest, safest boundary.

### Q4: Does enabling Autofill break the "strictly offline" promise?
> **Not at all.**  
> La Clave still has zero network permissions—all form parsing, matching, and filling happen strictly on-device. While locked, the service never decrypts your vault or leaks saved domains to other apps; credentials are only filled after you unlock via biometrics or PIN.

### Q5: Which apps and browsers support Autofill? Why do some browsers not prompt to save?
> **Most native apps and mainstream browsers work, subject to OS/browser behavior:**
> 1. **OS & IME**: Recommended on Android 8.0+; keyboard inline chips require Android 11+ and a compatible IME (e.g., Gboard).
> 2. **Chrome**: Modern Chrome (Android 14+ ideal) requires switching Chrome's Autofill settings to "Autofill using another service".
> 3. **Other Browsers**: Edge, Opera, Brave, Firefox, Quark, etc. may not always fire standard save prompts on login. You can enable "Non-Chrome Browser Save Compatibility" in Autofill settings (La Clave's built-in pre-check handles masked login re-prompts safely).
> 4. **Legacy Custom ROMs**: A few heavily stripped Android 8.x OEM ROMs lack full AOSP `AutofillService` support.

### Q6: How do bindings, smart recommendations, and multiple accounts per site work?
> * **Explicit Binding & Smart Recommendations**: Bind apps or domains when editing an entry. On unbound pages, unlocking surfaces title-matched recommendations; with "Auto-Remember Manual Selection" enabled, picking an entry once remembers it for next time.
> * **Multiple Accounts**: If you have several accounts on the same site/app, turn off "Auto-Remember Manual Selection" so you can freely pick from the list each time.
> * **Quiet Mode**: Enable "Only Show Autofill on Bound Items" to stay silent on unconfigured pages, or disable "Prompt to Save/Update on Login" to manage entries exclusively inside La Clave.

### Q7: Will offline TOTP / HOTP codes stay accurate without internet? Are unbound codes backed up when switching phones?
> * **Why Offline Codes Stay Accurate**: TOTP (and Steam Guard) codes are calculated purely from `secret key + device clock` with no server needed—as long as "Set time automatically" is enabled, 6-digit / 5-char codes are 100% accurate. **HOTP** uses a local monotonic counter: each refresh increments the counter and stays synchronized across all accounts sharing that authenticator, also completely offline.
> * **Autofill Integration**: When filling a password linked to a 2FA code, enabling "Auto-Copy to Clipboard" copies the live code automatically (remaining period TTL for TOTP; 60s for HOTP) so you can paste immediately on the next step. Standalone 2FA screens also support single-box, 6/8-box, and Steam 5-box direct filling *(triggering depends on how each target page implements its inputs)*.
> * **Full Phone Migration Backup**: "Export Vault" includes "All TOTP" by default—backing up both linked codes and your unbound TOTP pool & quick-panel order. You can also export TOTP entries separately at any time via "Export TOTP".

### Q8: Why does the Vault screen sometimes switch to a single-column capsule list in English or German?
> This is an **adaptive dual-layout** designed to prevent longer English and German category names from getting harshly truncated in the original two-column grid built for concise Chinese labels:
> * In **Simplified Chinese**, the Vault always stays in the classic two-column grid;
> * In **English / Deutsch**, an empty vault or any non-CJK category name reaching the active font-size threshold (Small ≥10 / Standard ≥9 / Large ≥8 chars) automatically switches to a spacious **single-column rounded capsule list** with a brief toast; if all labels are short (or mostly Chinese), the classic two-column grid is preserved.

### Q9: Why do Passkeys require Android 14+? Can standalone Passkeys sign in and transfer to a new phone without linking an account?
> * **OS Requirement & Setup**: Android opened third-party `CredentialProviderService` integration starting in Android 14 (API 34). On Android 14+, tap "Autofill/Passkey Service" in Settings and select or enable La Clave on the system screen *(in Chrome, also switch Chrome Settings → Autofill services to "Autofill using another service")*.
> * **Standalone Passkeys Work Too**: When creating a Passkey for a site or app, you can link it to an existing vault account or save it standalone—unlinked Passkeys sign in normally, and you can link them anytime later from the matching account's edit drawer or manage them centrally in Settings → "Manage Passkeys".
> * **Phone Migration Boundary**: Export an encrypted `.laclave` backup with "Passkeys" checked to move your Passkey private keys securely to a new phone. For security, open-format plaintext exports (JSON / CSV) never include Passkey private keys.

---

## License

Starting from `v1.3.5`, this project is released under the **Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International Public License (CC BY-NC-SA 4.0)**, Copyright (c) 2026 **Tun&PaMa AG** *(prior releases `v1.3.0` and earlier remain governed by CC BY-NC 4.0)*.
- Official Legal Code: see [LICENSE](./LICENSE);
- Chinese Reference Translation: see [LICENSE.zh-CN.md](./LICENSE.zh-CN.md);
- Trademark Policy, Mandatory De-Branding & Third-Party Notices: see [TRADEMARK_AND_NOTICE.md](./TRADEMARK_AND_NOTICE.md).

**Special Notice: This project is strictly for personal technical study and non-commercial use. Any commercial profit, paid distribution, or commercial integration is strictly prohibited. Any non-commercial derivative build or repository must be shared under CC BY-NC-SA 4.0 with full repository/license attribution links, use a distinct app name and package ID, and remove all `La Clave`, `Tun&PaMa AG`, and `Tun&PaMa Familie` brand marks from the application UI (see [TRADEMARK_AND_NOTICE.md](./TRADEMARK_AND_NOTICE.md)).**

## Third-Party Open-Source Notices

La Clave bundles or depends on the following third-party open-source resources and libraries under their respective licenses:
- **EFF Large Wordlist for Passphrases** (`res/raw/eff_large_wordlist.gz`): Created by the [Electronic Frontier Foundation (EFF)](https://www.eff.org/deeplinks/2016/07/new-wordlists-passphrases) and licensed under [CC BY 3.0 US](https://creativecommons.org/licenses/by/3.0/us/). Modified by stripping 5-digit diceware numbers and 4 hyphenated entries (retaining 7,772 alphabetic words) and GZIP-compressed for offline use; does not imply EFF endorsement.
- **Bundled Fonts (Pacifico & Instrument Serif)**: `pacifico_regular.ttf` and `instrument_serif_italic.ttf` are licensed under the [SIL Open Font License 1.1 (OFL-1.1)](https://openfontlicense.org/).
- **Core Libraries (Apache License 2.0)**: AndroidX / Jetpack (Compose, Material 3, Room, DataStore, CameraX, Biometric, Credentials, Autofill), Kotlin & `kotlinx.serialization`, and `ZXing-CPP Android` are licensed under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).

## Disclaimer

1. **Research & Non-Commercial Use**: This project is an open-source technical initiative aimed at improving personal password security and offline convenience. Commercial use is strictly prohibited.
2. **Zero-Knowledge Architecture & User Responsibility**: This software is a 100% strictly offline local password manager with no cloud servers, external connections, backdoors, or master keys. Users bear full responsibility for remembering their master PIN, device physical security, and safeguarding encrypted backup files.
3. **"AS IS" & No Warranty**: Provided "AS IS" without warranty of any kind, express or implied. The authors and copyright holders shall not be liable for any credential loss, unrecoverable data, or direct/indirect damages arising from forgotten PINs, lost backups, hardware failure, user error, or system crashes.
4. **Non-Affiliation & Trademarks**: This project is an independent open-source implementation and has no commercial affiliation, partnership, sponsorship, or endorsement from any third-party commercial or open-source password manager, 2FA authenticator, OS vendor, IME, or browser developer mentioned in this document or the app. All third-party product names, format identifiers, and trademarks belong to their respective owners and are cited solely to describe local data migration, format compatibility, and system boundaries objectively.

---

<p align="center">
  <img src="https://github.com/user-attachments/assets/1020823e-93c4-448f-831a-a2218f9da445" width="100%" />
</p>

<p align="center">
  <em>Viel Spaß damit!</em><br />
  <em>Entwickelt mit ❤️ von Tun&PaMa Familie</em><br />
  <em>Sicher ist sicher.</em>
</p>
