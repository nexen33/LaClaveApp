<div align="right">
  <a href="./README.md">简体中文</a> | <strong>English</strong>
</div>

# 🗝️ La Clave | Local Offline Password Manager App

![Platform](https://img.shields.io/badge/Platform-Android-green?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![Room](https://img.shields.io/badge/Database-Room%20SQLite-4CAF50)
![License](https://img.shields.io/badge/License-CC%20BY--NC%204.0-red)
![Network](https://img.shields.io/badge/Network-0%20Internet%20Permission-success)
![Version](https://img.shields.io/badge/Version-v1.2.5-blue)

> *"Salted. Hashed. Locked."*

<p align="center">
  <img src="https://github.com/user-attachments/assets/b2c86cb1-e05e-4b7b-aee2-709415b668c2" width="76" height="76" alt="La Clave Logo" />
</p>

<p align="center">
  <a href="https://github.com/nexen33/LaClaveApp/releases/download/v1.2.5/La.Clave_v1.2.5_release.apk"><img src="https://img.shields.io/badge/Download-La_Clave_Latest_APK-69969C?style=for-the-badge&logo=android&logoColor=white" height="26" alt="Download APK" /></a>
</p>

---

## What is La Clave?

For those used to keeping accounts and passwords in note-taking apps, seeing even Smartisan Notes getting acquired and bundled with AI features naturally triggered concerns about personal password security.

**La Clave** was born from a straightforward idea: to create a personal password manager that is **strictly offline, fast to search, and robustly encrypted**.

**No cloud sync. No background telemetry. Your data stays strictly visible to you alone.**

Starting from v1.2.0, the entire app has left WebView behind and been rewritten from the ground up as a pure-native application using **Kotlin + Jetpack Compose**. In the latest **v1.2.5**, it further introduces system-level native Autofill along with dark mode refinements, global motion tuning, strong-biometric tightening, and multiple security hardening improvements—balancing everyday convenience with a strict zero-leakage offline baseline.

---

## Core Features & Security Philosophy

### 🛡️ 1. Local Storage with Hardware-Backed Encryption
* **Zero Internet Permission**: The `android.permission.INTERNET` manifest declaration is completely stripped out. All fonts and icon assets are packaged 100% locally. The codebase physically lacks the capability to make any network requests.
* **Hardware Keystore Envelope Encryption + Room Column Encryption**: Accounts, passwords, and notes are encrypted per column using industry-standard **AES-256-GCM** inside a local Room database, with the master key tightly shielded by Android's hardware security module (Android Keystore / StrongBox).
* **Anti-Brute-Force Hardening**: Master PIN derivation employs 600,000 rounds of PBKDF2-HMAC-SHA256 with discrete salting and constant-time string comparison, mitigating offline rainbow table attacks and timing side-channel leaks.
* **Dedicated `.laclave` Local Encrypted Backups**: Supports full-vault encrypted export into the dedicated `.laclave` format (automatically performing an in-memory self-decryption check before writing to disk to prevent corrupted exports), while remaining 100% backward compatible with legacy `.txt` backups.

### 👁️ 2. Comprehensive Anti-Snooping Protections
* **Intelligent Lifecycle Shielding**: Auto-locks after 40 seconds of inactivity in standard views (thoughtfully extended to 60 seconds when creating a new password). After locking, the app cleanly exits after 10 seconds of further inactivity. Leaving the app to the background for more than 8 seconds instantly re-locks the vault, guarding against unauthorized glances when lending your phone.
* **Optional Scrambled PIN Keypad**: When unlocking the app, keypad digit positions can be completely randomized to prevent bystanders from tracing your finger movements. Enabled by default.
* **Screenshot & Screen Recording Protection (`FLAG_SECURE`)**: Whenever any password toggle eye is active on screen, the system automatically forbids screenshots, screen recordings, and task switcher previews. Enabled by default.
* **Sensitive Clipboard Auto-Purge**: Copying passwords and extra notes sets the Android 13+ system-level sensitive content flag (preventing rogue third-party IMEs from scraping), while copying accounts/usernames keeps plain-text previews for quick verification; both trigger an underlying 60-second hardware delay timer for automatic physical memory wipe.
* **Granular Password Copy Permissions**: Supports quick one-tap plain-text copying within search results and vault cards, with an optional toggle in Settings to disable this feature at will.

### ⚡ 3. System-Native Autofill & Smart Association
* **Seamless One-Tap Fill & Inline Suggestions**: Integrates Android's native `AutofillService`, supporting Android 11+ keyboard inline suggestions (depending on IME support) as well as dropdown autofill popups; credentials are filled automatically after biometric or PIN verification.
* **Granular App & Domain Binding**: Supports binding multiple installed apps or web domains to each credential inside the edit drawer; when unbound, smart title matching recommends relevant entries upon login, with optional auto-remembering after manual selection.
* **Auto-Save Prompts & Masked Password Protection**: Automatically triggers Android's native save/update prompt during login or registration in apps and browsers (supporting two-step delayed save and a non-Chrome browser compatibility toggle); when certain web pages mask newly entered passwords into dots prematurely, the confirmation overlay opens a manual entry fallback to avoid saving fake mask characters.
* **Low-Intrusion Privacy Boundaries**: Never reads encrypted vault entries or exposes bound sites to third-party apps while locked; supports enabling "Only show autofill on bound items" and disabling "Prompt to save/update on login" for a quiet workflow, alongside a plain-language usage guide built right into Settings.

### 🚀 4. Effortless Search, Entry & Import
* **6-Tier Smart Tokenized Search**: Supports prefix matching, letter-priority ranking, multi-word unordered matching, and even glued-word splitting, while automatically adapting the displayed result count to your screen height.
* **Smart Clipboard Extraction**: Migrating from old notes or text snippets? Simply copy paragraph-structured text (formatted as Title / Account / Password / Extra notes), tap "Smart Convert from Clipboard", and the built-in regex engine will parse the fields for one-tap batch import.
* **Smart Local Backup Discovery**: Tapping "Restore Vault" automatically scans your dedicated backup directory for the latest `.laclave` or legacy `.txt` backup file, while still offering the standard system file picker to choose from any custom location.

### 🎨 5. Not Just Secure, but Effortlessly Elegant
* **Fluid Physical Motion & Multi-Tier Dark Mode**: Physics-driven spring drawers, dual-drawer magnetic coordination, in-place modal micro-zoom with Gaussian blur transitions, and a multi-tier cool slate dark mode with soft 16-color palette adaptation—saying goodbye to harsh pure-black inversion.
* **Vibrant Category Tagging**: Automatically assigns vibrant color accents to every category and vault card, ditching the dull, spreadsheet-like feel of legacy password managers.
* **Gesture-Driven Drawers**: Password creation and editing drawers glide upward to open and respond with natural elastic rebound when swiped down.
* **Independent Font Size Scaling**: Offers a 3-tier dynamic typography toggle ("Shrink / Standard / Enlarge") in Settings paired with 392dp adaptive viewport scaling to accommodate different visual preferences and screen sizes.
* **Strong Biometric Hardware Adaptation**: Supports fast system fingerprint / facial unlock while tightening to hardware-level strong biometrics (real fingerprint / 3D structured-light face) and actively blocking weak 2D face unlock—combining speed with uncompromising security.
* **Quick Jump to Releases**: Single-tap the footer in Settings to open the "About" dialog, then double-tap the Logo to launch your default browser or GitHub app straight to the project's GitHub Releases page to check for updates (pure external intent jump; the app itself remains zero-network).

⚠️⚠️⚠️ **App default PIN Code:1234 (Please change it as soon as possible)** ⚠️⚠️⚠️

---

## Permissions Transparency

The following is a transparent overview of all permissions declared in La Clave's Android manifest:

| Permission | Declaration | Purpose & Technical Clarification |
| :--- | :---: | :--- |
| **Internet Access** (`INTERNET`) | **❌ Physically Stripped** | **Not declared at all**. Hard-blocked at the OS level. Even if malicious code were somehow injected, the operating system directly prohibits any network communication. |
| **Biometric Authentication** (`USE_BIOMETRIC`) | **Declared** | Invokes the system-level fingerprint or face authentication sensor for fast unlock. Biometric credentials remain strictly within the device's secure hardware enclave and are inaccessible to the app. |
| **Read External Storage** (`READ_EXTERNAL_STORAGE`) | **Conditional** (maxSdkVersion 32) | Only used on Android 12 and below to auto-scan encrypted backups in `Documents/LaClave`; on Android 13 and above, system Scoped Storage and the system file picker manage this without requesting the permission. |
| **Write External Storage** (`WRITE_EXTERNAL_STORAGE`) | **Conditional** (maxSdkVersion 32) | Only used on Android 12 and below to save exported encrypted backups into the `Documents/LaClave` directory; on Android 13 and above, system Scoped Storage automatically manages this and this permission is neither requested nor active. |
| **System Cloud Backup** (`allowBackup="false"`) | **❌ Force Disabled** | Hard-disables Android cloud backup and ADB backup in the manifest, preventing the operating system from silently uploading local sandbox data to third-party cloud services. |

---

## Tech Stack

* **Language & Concurrency**: Kotlin + Coroutines / StateFlow
* **Native Declarative UI**: Jetpack Compose + Material 3
* **Local Persistence**: Room SQLite (column-level encrypted storage) + Jetpack DataStore
* **Cryptography & Local Sandbox**:
  * Vault payload encryption: Native `javax.crypto` industry-grade **AES-256-GCM**
  * Key protection layer: Android hardware-backed keystore **Android Keystore / StrongBox**
  * PIN hardening: 600,000 rounds of **PBKDF2-HMAC-SHA256** with constant-time equality check
  * Backward compatibility: Built-in compatibility decryption layer for seamless v1.1.x local data migration and legacy OpenSSL/CryptoJS `.txt` backup restoration
* **Offline Assets & Fonts**: Full offline packaging of Compose Material Icons and custom brand typography

---

## System Compatibility & Requirements

* **Minimum Requirements (Offline Vault Core)**:  
  **Android 8.0 (API 26)+** *(APK `minSdk` is 24 / Android 7.0, though Autofill requires Android 8.0+ and 8.0+ is strongly recommended)*.
* **Standard Requirements (Full Autofill + Keyboard Inline Suggestions)**:  
  **Android 11 (API 30)+** with an inline-capable IME (e.g., Gboard, WeChat Keyboard).
* **Optimal Experience (Full Blur VFX + Clipboard Privacy + Native Browser Autofill)**:  
  **Android 12+ (Android 13 / API 33+ recommended)**.
* **Compatibility Note**:  
  Older heavily customized OEM ROMs (e.g., Android 8.x-based SmartisanOS) may have partially stripped AOSP Autofill implementations; browser autofill availability also depends on the target browser's own support for third-party password managers.

---

## How to Download, Install & Update

### 📥 First-Time Installation
1. Navigate to the **[Releases](https://github.com/nexen33/LaClaveApp/releases)** page on the right side of this repository and download the latest `La.Clave_v1.2.5_release.apk` package.
2. Open and install on your Android device. Since this app is independently signed and published without third-party app stores, your system might display an "Unknown app" warning—simply tap "More details" and select "Install anyway".

### 🔄 Seamless Upgrades
* All versions of this app are built and signed with a **single, persistent digital keystore signature**.
* When upgrading, simply download the new APK and install it directly over the existing app. Android's cryptographic signature verification will ensure a seamless upgrade while **100% preserving all your local passwords, settings, and preferences**!

---

## Frequently Asked Questions (FAQ)

### Q1: If I forget my master PIN, can you help me recover it?
> **There is no cloud reset backdoor, but you can restore via an offline backup.**  
> Because La Clave is built on a zero-knowledge offline architecture, there is no remote server or master backdoor to reset your PIN in-place.  
> **However, as long as you have previously exported an encrypted backup file (`.laclave`)**: you can simply **uninstall and reinstall the app (or clear app storage)**, set up a new master PIN upon launch, and tap "Restore Vault". Select your backup file and enter the export password you chose when backing up to fully recover all your accounts and passwords!  
> *Therefore, we strongly advise exporting an offline encrypted backup after adding important credentials.*

### Q2: How do I transfer my vault to a new phone?
> The process is straightforward:
> 1. On your old phone, open La Clave Settings and tap "Export Vault" to save an encrypted backup file;
> 2. Transfer the file to your new device via Bluetooth, USB cable, or local Wi-Fi share;
> 3. Install La Clave on the new phone, set up your master PIN, tap "Restore Vault", select the file, and enter your backup password to restore everything.

### Q3: Why no WebDAV, OneDrive, or automatic cloud sync?
> "Strictly offline" is the core founding principle of La Clave. Any automated network-connected sync channel not only violates our physical zero-internet safety commitment, but also exposes your credentials to untrusted cloud infrastructure and remote vulnerabilities. When cross-device transfers are needed, manually moving an encrypted backup file through trusted local networks or physical media remains the safest and most transparent approach.

### Q4: Does enabling system Autofill compromise "strictly offline" privacy or security?
> **Not at all.**  
> La Clave still holds zero network permissions—every autofill parsing, matching, and filling step happens completely offline on your device. While the app is locked, the service never decrypts your vault and never leaks which sites you have saved to external apps or web pages. Credentials are only filled into the current input fields after you explicitly unlock via biometrics or your PIN.

### Q5: Which apps and browsers support Autofill? Why do some browsers fail to fill or prompt to save?
> **Most native apps and mainstream browsers are supported, subject to OS and browser limitations:**
> 1. **OS & IME**: Full autofill is recommended on Android 8.0+; seeing inline suggestion chips above your keyboard requires Android 11+ and an inline-capable IME (such as Gboard or WeChat Keyboard).
> 2. **Chrome**: Modern Chrome versions (ideally on Android 14+) require switching Chrome's Autofill settings to "Autofill using another service".
> 3. **Other Third-Party Browsers**: Some compatibility-mode browsers (such as Edge, Opera, Brave, Firefox, Quark, etc.) may not proactively fire standard system save prompts on web logins. You can enable "Non-Chrome Browser Save Compatibility" in La Clave's Autofill settings—note that when enabled, logging in with an existing masked account may trigger a save prompt, which La Clave's built-in pre-check safely detects and allows you to ignore.
> 4. **Custom ROM Limitations**: A few heavily stripped legacy OEM ROMs (such as certain Android 8.x custom systems) do not fully implement AOSP's `AutofillService`, preventing autofill from triggering properly.

### Q6: How do app/domain bindings, smart recommendations, and "multiple accounts per site" work together?
> * **Explicit Binding & Smart Recommendations**: You can bind specific apps or web domains while editing a credential. When encountering an unbound page from outside the app, unlocking presents smart recommendations ranked by site name and entry title; with "Auto-Remember Manual Selection" enabled, picking an entry once remembers the binding for one-tap filling next time.
> * **Multiple Accounts**: If you use multiple accounts on the same app or website (e.g., multiple email addresses), turn off "Auto-Remember Manual Selection" in Settings so the recommendation list remains open for you to pick freely each time instead of locking onto a single entry.
> * **Low-Intrusion Quiet Mode**: If you prefer not to see autofill prompts on unconfigured pages, enable "Only Show Autofill on Bound Items" to keep unbound apps/sites silent. You can also turn off "Prompt to Save/Update on Login" if you prefer managing all entries and bindings manually inside La Clave.

---

## License

This project is released under the **Creative Commons Attribution-NonCommercial 4.0 International Public License (CC BY-NC 4.0)**, Copyright (c) 2026 **Tun&PaMa AG**.
- Official Standard Legal Code: Please refer to [LICENSE](./LICENSE);
- Full Chinese Reference Translation: Please refer to [LICENSE.zh-CN.md](./LICENSE.zh-CN.md).

**Special Notice: This project is strictly for personal technical study and non-commercial purposes. It is strictly prohibited to use this project's source code, build artifacts, or derivatives for any form of commercial profit, paid distribution, or commercial integration.**

## Disclaimer

1. **Research & Non-Commercial Use**: This project is an open-source technical initiative aimed at enhancing personal password security and offline convenience. Commercial use is strictly prohibited.
2. **Zero-Knowledge Architecture & Sole Responsibility**: This software is a 100% strictly offline local password manager with no cloud servers, no external network connections, and no backdoors or master keys. Users bear sole responsibility for safeguarding their master PIN, device physical security, and encrypted backup files.
3. **"AS-IS" & Disclaimer of Warranties**: The software is provided "AS IS", without warranty of any kind, express or implied. The authors and copyright holders shall not be liable for any credential loss, unrecoverable data, or direct/indirect damages resulting from forgotten PINs, lost backup files, hardware failure, user error, or operating system crashes.
4. **Independent Implementation**: This project is an independent open-source implementation and is not affiliated with, endorsed by, funded by, or partnered with any commercial password manager, operating system vendor, or any third-party IME or browser developers mentioned in this documentation; such names are referenced solely to describe compatibility and system boundaries objectively.

---

<p align="center">
  <img src="https://github.com/user-attachments/assets/94323948-0e38-4630-93de-012a26f53b31" width="800" />
</p>

<p align="center">
  <em>Viel Spaß damit!</em><br />
  <em>Entwickelt mit ❤️ von Tun&PaMa Familie</em><br />
  <em>Sicher ist sicher.</em>
</p>
