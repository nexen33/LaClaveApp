# Trademark Policy, Attribution Requirements & Third-Party Notices
# 商标专有、衍生作品去标识规范与第三方开源声明

> This document is an independent notice accompanying [LICENSE](./LICENSE) (**CC BY-NC-SA 4.0**). It does **not** modify or restrict the copyright permissions granted under CC BY-NC-SA 4.0; rather, it exercises and clarifies rights expressly **excluded from** or **reserved under** Section 2(a)(6) (No Endorsement), Section 2(b)(2) (Trademark and Patent Rights), and Section 3(a)(3) (Licensor's Right to Request Removal of Attribution Marks).  
> 本文件是独立于主许可协议 [LICENSE](./LICENSE)（**CC BY-NC-SA 4.0**）的专项声明，**不修改或限缩** CC BY-NC-SA 4.0 授予的版权许可，而是依法明确并直接行使该协议明确排除或保留的第二条第 a 款第 (6) 项（禁止暗示官方背书）、第二条第 b 款第 (2) 项（商标权与专利权未获许可）以及第三条第 a 款第 (3) 项（许可人要求移除指定标识的权利）。

---

## English (Authoritative Notice)

### 1. Reserved Trademarks, Trade Names & Brand Assets
All rights in the names **"La Clave"**, **"Tun&PaMa AG"**, **"Tun&PaMa Familie"**, the official application icon/logo (`laclave_logo*`), splash artwork (`laclave_bgr2*`), and the Android application ID `com.jc.laclave` are exclusively reserved by **Tun&PaMa AG** and are **not licensed** under CC BY-NC-SA 4.0 (Section 2(b)(2)).

### 2. Mandatory De-Branding for Modified / Derivative Applications
Pursuant to **Section 2(a)(6)**, **Section 2(b)(2)**, and **Section 3(a)(3)** of the License, **Tun&PaMa AG** hereby formally requests that any modified, recompiled, or derivative application distributed to the public **must**:
1. **Remove all official brand marks from the application UI**: Remove `"La Clave"`, `"Tun&PaMa AG"`, `"Tun&PaMa Familie"`, and official logo/splash assets from all user-facing screens (including Settings footers, About dialogs, splash screens, system Autofill/Credential Provider labels, and store/Release listings);
2. **Use a distinct application name and Android `applicationId`**: Do not reuse `com.jc.laclave` or imply official endorsement, maintenance, or affiliation;
3. **Avoid user confusion on backup compatibility**: If a derivative modifies the backup format or file naming, it must clearly disclose that it is an unofficial third-party derivative.

*Note*: Removing official brand marks from the **application UI** is separate from **source/repository copyright attribution** below, which must still be retained in documentation and license files.

### 3. Required Attribution & ShareAlike Compliance (CC BY-NC-SA 4.0)
Any public repository, fork, or Release page distributing the source code or derivative builds must retain all items required by **Section 3(a)(1)** and **Section 3(b)**:
1. Copyright notice: `Copyright (c) 2026 Tun&PaMa AG`;
2. Hyperlink to the original repository: `https://github.com/nexen33/LaClaveApp`;
3. Explicit indication that the work has been modified;
4. Full text of or hyperlink to **CC BY-NC-SA 4.0** (`https://creativecommons.org/licenses/by-nc-sa/4.0/`);
5. License all shared Adapted Material under **CC BY-NC-SA 4.0** (or a BY-NC-SA Compatible License) for **NonCommercial** purposes only, with no downstream restrictions.

Failure to comply automatically terminates licensed rights under **Section 6(a)**.

### 4. Prior Releases Notice (v1.3.0 and Earlier)
- Starting from **v1.3.5**, La Clave and all newly added source code and assets are licensed under **CC BY-NC-SA 4.0**.
- Releases **v1.3.0 and earlier** remain governed by the **CC BY-NC 4.0** license under which they were originally published (as preserved in Git history and release archives).
- **Tun&PaMa AG** hereby formally exercises **Section 2(a)(6)**, **Section 2(b)(2)**, and **Section 3(a)(3)** of the prior CC BY-NC 4.0 license as well: any derivative work based on v1.3.0 or earlier **must also remove `"Tun&PaMa AG"`, `"Tun&PaMa Familie"`, and `"La Clave"` branding from its user-facing UI** and maintain complete attribution links on every repository and Release page.

### 5. Security & Zero-Knowledge Disclaimer
La Clave is a 100% strictly offline local password manager with no servers, backdoors, or recovery keys. Provided "AS IS" without warranty; users are solely responsible for their master PIN and offline encrypted backups. Tun&PaMa AG assumes zero responsibility or liability for any unofficial third-party builds or modifications.

---

## 简体中文（同步对等声明）

### 1. 独立保留的商标、商号与品牌资产
“**La Clave**”、“**Tun&PaMa AG**”、“**Tun&PaMa Familie**”名称与商号、官方应用图标与启动视觉资产（`laclave_logo*`、`laclave_bgr2*`）以及官方 Android 包名 `com.jc.laclave` 均由 **Tun&PaMa AG** 独立专有，**不属于 CC BY-NC-SA 4.0 协议的授权范围**（见第二条第 b 款第 (2) 项）。

### 2. 衍生应用强制去品牌规范（UI 标识移除要求）
依据许可协议 **第二条第 a 款第 (6) 项（无官方背书）**、**第二条第 b 款第 (2) 项（商标保留）** 及 **第三条第 a 款第 (3) 项（许可人要求移除指定标识之权利）**，**Tun&PaMa AG** 在此正式声明：任何公开发布或分发的修改版、重编译版或衍生应用程序，**必须满足以下条件**：
1. **彻底移除 App 界面内的官方品牌标识**：必须将 `"La Clave"`、`"Tun&PaMa AG"`、`"Tun&PaMa Familie"` 以及官方 Logo / 启动背景从所有面向用户的界面中移除（包括但不限于设置页页脚、关于弹窗、启动页、系统自动填充/通行密钥服务名称以及发布页标题与配图）；
2. **更换独立应用名称与 Android 包名**：严禁沿用 `com.jc.laclave`，亦不得以任何明示或暗示方式宣称与 Tun&PaMa AG 存在官方出品、维护、赞助或背书关系；
3. **防止备份与数据来源混淆**：若衍生版改动了加密备份结构或命名，须向用户明确说明其为非官方第三方修改版。

*说明*：移除 App **用户界面**中的品牌标识，与下方在仓库/文档/发布页中保留**版权溯源署名**并不冲突，后者仍须完整履行。

### 3. 衍生分发的完整署名与相同方式共享义务（CC BY-NC-SA 4.0）
任何公开仓库、独立二次修改仓库或每一次 Release 发布页，均须完整遵守 **第三条第 a 款第 (1) 项** 与 **第三条第 b 款**：
1. 保留版权声明：`Copyright (c) 2026 Tun&PaMa AG`；
2. 提供指向官方原仓库的可点击超链接：`https://github.com/nexen33/LaClaveApp`；
3. 明确标明您对原始作品进行了修改；
4. 附带 **CC BY-NC-SA 4.0** 协议全文或官方链接（`https://creativecommons.org/licenses/by-nc-sa/4.0/`）；
5. 衍生作品必须同样以 **CC BY-NC-SA 4.0**（或官方兼容协议）在**非商业**前提下共享，且不得对下游接收者施加额外限制。

未遵守上述条件时，依据协议 **第六条第 a 款**，相应许可权利将自动终止。

### 4. 历史版本过渡声明（v1.3.0 及更早版本）
- 自 **v1.3.5** 起，本项目及全部新增源码与资源统一采用 **CC BY-NC-SA 4.0** 协议发布；
- 此前以 **CC BY-NC 4.0** 发布的 **v1.3.0 及更早历史版本**仍受其原发布时许可条款约束（详见 Git 历史记录与历史 Release 归档）；
- **Tun&PaMa AG** 同时在此正式行使原 CC BY-NC 4.0 协议第 2(a)(6)、2(b)(2) 与 3(a)(3) 条所保留的权利：任何基于 v1.3.0 及更早版本的衍生应用，**同样必须移除其应用 UI 中的 `"Tun&PaMa AG"`、`"Tun&PaMa Familie"` 及 `"La Clave"` 品牌标识**，并在其仓库与每一个 Release 页面完整保留来源超链接、版权声明与许可链接。

### 5. 安全与非官方衍生版免责声明
本软件为 100% 绝对离线的本地密码管理器，无云端服务器、无后门亦无万能密钥，按“现状 (AS IS)”提供。用户对主 PIN 码与离线加密备份承担全部责任；**Tun&PaMa AG 对任何第三方自行修改或编译的非官方衍生版本的安全风险、加密改动或数据丢失概不承担任何责任**。

---

## Third-Party Open-Source Notices / 第三方开源资源与组件许可声明

La Clave incorporates or depends on the following third-party open-source resources and libraries, each governed by its own license (none of which imposes copyleft restrictions beyond its own scope):

1. **EFF Large Wordlist for Passphrases** (`android/app/src/main/res/raw/eff_large_wordlist.gz`)
   - **Author / Licensor**: Electronic Frontier Foundation (EFF) — [https://www.eff.org/deeplinks/2016/07/new-wordlists-passphrases](https://www.eff.org/deeplinks/2016/07/new-wordlists-passphrases)
   - **License**: [Creative Commons Attribution 3.0 United States License (CC BY 3.0 US)](https://creativecommons.org/licenses/by/3.0/us/)
   - **Modifications**: Stripped 5-digit diceware indices and 4 hyphenated entries (retaining 7,772 purely alphabetic words) and GZIP-compressed for offline mobile storage. Use of this wordlist does not imply endorsement by the EFF.

2. **Bundled Fonts (`Pacifico` & `Instrument Serif`)**
   - `android/app/src/main/res/font/pacifico_regular.ttf` & `docs/assets/fonts/pacifico_regular.ttf`: **Pacifico** (Copyright Vernon Adams et al.), licensed under the [SIL Open Font License 1.1 (OFL-1.1)](https://openfontlicense.org/).
   - `docs/assets/fonts/instrument_serif_italic.ttf`: **Instrument Serif** (Copyright The Instrument Serif Project Authors), licensed under the [SIL Open Font License 1.1 (OFL-1.1)](https://openfontlicense.org/).

3. **Core Android & Kotlin Libraries (Apache License 2.0)**
   - **AndroidX / Jetpack** (Compose, Material 3, Room, DataStore, CameraX, Biometric, Credentials, Autofill, Core, Lifecycle, SplashScreen) — Google LLC, [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).
   - **Kotlin Standard Library & `kotlinx.serialization`** — JetBrains s.r.o., [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).
   - **ZXing-CPP Android (`io.github.zxing-cpp:android`)** — [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).
