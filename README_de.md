<div align="right">
  <a href="./README.md">简体中文</a> | <a href="./README_en.md">English</a> | <strong>Deutsch</strong>
</div>

# La Clave | Lokaler Offline-Passwortmanager App 🗝️

![Platform](https://img.shields.io/badge/Platform-Android-green?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?logo=jetpackcompose&logoColor=white)
![Room](https://img.shields.io/badge/Database-Room%20SQLite-4CAF50)
![License](https://img.shields.io/badge/License-CC%20BY--NC--SA%204.0-red)
![Network](https://img.shields.io/badge/Network-0%20Internet%20Permission-success)
![Version](https://img.shields.io/badge/Version-v1.3.5-blue)

> *"Salted. Hashed. Locked."*

<p align="center">
  <a href="https://nexen33.github.io/LaClaveApp/"><img src="https://img.shields.io/badge/Besuchen-Projekt_Homepage-365A60?style=for-the-badge&logo=googlechrome&logoColor=white" height="26" alt="Projekt-Homepage" /></a>&nbsp;&nbsp;<a href="https://github.com/nexen33/LaClaveApp/releases/download/v1.3.5/La.Clave_v1.3.5_release.apk"><img src="https://img.shields.io/badge/Download-La_Clave_Neueste_APK-69969C?style=for-the-badge&logo=android&logoColor=white" height="26" alt="APK herunterladen" /></a>
</p>

<p align="center">
  <a href="https://github.com/nexen33/LaClaveApp/releases/download/v1.3.5/La.Clave_v1.3.5_release.apk">
    <img src="https://github.com/user-attachments/assets/eca34014-4168-4f51-9bfd-ee0f8aa330f2" width="100%" alt="La Clave v1.3.5" />
  </a>
</p>

---

## Was ist La Clave?

Wer seine Zugangsdaten früher einfach in einer Notizen-App abgelegt hat und irgendwann feststellen musste, dass selbst schlichte Notiz-Apps nach einer Übernahme plötzlich mit KI-Funktionen vollgepackt werden, macht sich zwangsläufig Gedanken um die eigene Passwortsicherheit.

**La Clave** entstand aus einem ganz klaren Ansatz: ein persönlicher Passwortmanager, der **komplett offline arbeitet, blitzschnell durchsuchbar ist und sauber verschlüsselt**.

**Keine Cloud-Synchronisation. Keine versteckten Hintergrundanfragen. Deine Daten siehst ausschließlich du.**

Seit v1.2.0 verzichtet die App komplett auf WebView und wurde von Grund auf nativ in **Kotlin + Jetpack Compose** neu entwickelt. Bis zur aktuellen **v1.3.5** kamen System-Autofill, reine Offline-Passkeys ab Android 14, Offline-2FA für TOTP / HOTP / Steam (inkl. gemeinsamer Verknüpfung für mehrere Konten), Drittanbieter-Import und offener Export, ein anpassbarer Passwort- und Passphrase-Generator, frei einstellbare Vorder- und Hintergrund-Auto-Sperre, Tresor-Sortierung und -Filter sowie Unterstützung für Chinesisch, Englisch und Deutsch hinzu – abgerundet durch einen fein abgestimmten Dunkelmodus und flüssige Animationen.

---

## Kernfunktionen & Sicherheitskonzept

### 🛡️ 1. Lokale Speicherung mit Hardware-Verschlüsselung
* **Keine Internet-Berechtigung**: `android.permission.INTERNET` ist im Manifest komplett entfernt. Alle Schriftarten, Icons und die Offline-Wortliste für schwache Passwörter liegen lokal in der APK – die App kann technisch überhaupt keine Netzwerkverbindung aufbauen.
* **Hardware-Envelope-Verschlüsselung + Room-Spaltenverschlüsselung**: Titel, Konten, Passwörter, Notizen, Autofill-Zuordnungen und TOTP-Schlüssel werden spaltenweise mit **AES-256-GCM** in einer lokalen Room-Datenbank verschlüsselt. Der Hauptschlüssel wird durch Android Keystore / StrongBox geschützt und beim Beenden der App sofort synchron aus dem Arbeitsspeicher gelöscht.
* **Schutz vor Brute-Force**: Die Zugangs-PIN durchläuft 600.000 Runden PBKDF2-HMAC-SHA256 mit Salt, Constant-Time-Vergleich und manipulationssicherer Sperr-Logik.
* **Verschlüsseltes `.laclave`-Backup**: Beim Export lässt sich flexibel wählen, ob Autofill-Verknüpfungen, Passkeys sowie alle oder nur verknüpfte TOTP-Codes mitgesichert werden. Vor dem Schreiben prüft die App die verschlüsselten Blöcke per Selbst-Entschlüsselung im RAM auf Integrität – und bleibt 100 % abwärtskompatibel zu älteren `.laclave`- und `.txt`-Backups.

### 👁️ 2. Schutz vor fremden Blicken
* **Anpassbare intelligente Auto-Sperre**: In den Einstellungen lassen sich die Auto-Sperre bei Inaktivität im Vordergrund (Standard 40 s, einstellbar von 10–180 s; beim Anlegen neuer Einträge bleiben mindestens 60 s erhalten) sowie die Sperrzeit im Hintergrund (Standard 8 s, 5–60 s) unabhängig voneinander festlegen und sofort übernehmen; 10 Sekunden nach einer Vordergrund-Sperre ohne Eingabe beendet sich die App automatisch.
* **Zufällige PIN-Tastatur**: Auf Wunsch werden die Ziffern beim Entsperren jedes Mal neu gemischt, damit niemand neben dir die Tippbewegung ablesen kann. Standardmäßig aktiv.
* **Präziser Screenshotschutz (`FLAG_SECURE`)**: PIN-Tastatur und Biometrie-Dialog sind immer gegen Screenshots und Bildschirmaufnahmen gesperrt. In den übrigen Ansichten greift der Schutz dynamisch, sobald ein Passwort per Auge eingeblendet oder ein Klartext-Eingabefeld gefüllt ist; die Multitasking-Vorschau im Hintergrund wird unabhängig davon geschützt.
* **Dreistufige Zwischenablage-Löschung**: Passwörter und Notizen erhalten ab Android 13 das System-Sensitiv-Flag (versteckt vor Tastatur-Verläufen), während Benutzernamen und TOTP-Codes zur schnellen Kontrolle sichtbar bleiben. Ein rein nativer Dreistufen-Mechanismus (Vordergrund-Timer + Hintergrund-Alarm + Fokus-Nachprüfung) räumt die Zwischenablage zuverlässig wieder leer (60 s bei Passwörtern & HOTP, exakte Restlaufzeit bei TOTP).
* **Optionales Passwort-Kopieren + temporäre Schnellkopie nach Generierung**: Ein-Tipp-Kopieren in Suche und Karten lässt sich in den Einstellungen jederzeit abschalten. Selbst im deaktivierten Zustand erscheint beim frisch generierten Passwort oder einer Passphrase im Editor kurzzeitig ein Kopierbutton, damit du das neue Passwort direkt bei der Registrierung einfügen kannst.

### 🔐 3. Reine Offline-2FA (TOTP / HOTP / Steam)
* **Offline-Codeberechnung & QR-Scanner**: Reines Kotlin für RFC 6238 TOTP (`SHA1/256/512`, 6/8 Stellen, beliebige Intervalle), **RFC 4226 HOTP-Zählercodes** sowie **5-stellige Steam-Guard-Codes** – der dekodierte Schlüssel wird direkt nach der Berechnung im `finally`-Block überschrieben. Der integrierte QR-Scanner (`CameraX + ZXing-CPP`) arbeitet ohne GMS und ohne jegliche Telemetrie.
* **Mehrfach-Bindung & Schnellzugriff auf der Startseite**: Derselbe Authenticator lässt sich an mehrere Konten gleichzeitig binden (inkl. Zähler-Anzeige), und ein HOTP-Refresh zählt synchron über alle verknüpften Konten hoch. Codes können direkt an Konten gebunden oder per Schnell-Button auf der Startseite als kompakte TOTP/HOTP-Liste ausgeklappt werden – Antippen kopiert, langes Drücken sortiert per Drag & Drop (die Reihenfolge wird nur als Einweg-SHA-256-Hash gespeichert, nie im Klartext).
* **Migration aus 13 gängigen 2FA-Quellen**: Import aus 13 verbreiteten Authenticatoren und Passwortmanagern (neu: **Stratum**, inkl. Multi-Batch-QR-Scan und direkter Entschlüsselung ausgewählter Backup-Formate), Export verschlüsselt (`.laclave-otp`) oder im Klartext (`.txt`) sowie zentrale TOTP-Verwaltung (siehe Kompatibilitätstabelle unten).

### ⚡ 4. System-Autofill (inkl. TOTP-Anbindung)
* **Direktes Ausfüllen & Tastaturleiste**: Nutzt Androids natives `AutofillService` für Tastatur-Vorschläge ab Android 11 (je nach Tastatur) sowie Dropdown-Menüs nach Biometrie- oder PIN-Freigabe.
* **Auto-Kopieren & 2FA-Direktfüllen**: Beim Ausfüllen eines verknüpften Passworts wird der aktuelle TOTP-/HOTP-Code auf Wunsch automatisch kopiert. Auf separaten 2FA-Seiten unterstützt die App Einzelfelder sowie 6-, 8- und 5-teilige Steam-Eingabefelder und filtert SMS-Codes sowie Kreditkarten-CVVs gezielt heraus.
* **Feine App- & Domain-Zuordnung**: Verknüpfe installierte Apps oder Webdomains direkt im Bearbeitungs-Drawer; bei noch nicht zugeordneten Seiten helfen Titel-Empfehlungen mit optionalem automatischem Merken.
* **Speicherhinweis & ruhiger Modus**: Erkennt Logins und Registrierungen zum Speichern (inkl. manueller Passwort-Nachbesserung bei vorab maskierten Feldern). Im gesperrten Zustand werden weder Daten entschlüsselt noch gespeicherte Seiten preisgegeben; über „Nur für verknüpfte Einträge“ und das Deaktivieren der Speicherhinweise bleibt die App komplett unaufdringlich.

### 🔑 5. Reine Offline-System-Passkeys (Android 14+)
* **Natives passwortloses Anmelden**: Direkt auf Androids nativem `CredentialProviderService` ab Android 14 aufgebaut (kein Internet, kein GMS), mit reiner Kotlin-Implementierung für WebAuthn L3 / CTAP2 CBOR und automatischer Aushandlung von `ES256 / Ed25519 / RS256`-Signaturen. Eine lokale Whitelist signierter Browser sowie native App-Signaturprüfungen ermöglichen das Erstellen und Anmelden per Passkey in Browsern, nativen Apps und per Desktop-QR-Code.
* **Mit Autofill vereint, ohne Überladung**: Ab Android 14 bündeln die Einstellungen beide Dienste unter „Autofill & Passkeys“ mit einem einzigen Hauptschalter im 100 %-Sync zum echten Systemstatus samt zweigeteilter „Autofill / Passkeys“-Anleitung; unter Android 13 und älter bleiben Passkey-Ansichten automatisch ausgeblendet.
* **Flexibel verknüpfbar oder eigenständig nutzbar**: Dank `HKDF-SHA256`-Blindindex werden im gesperrten Zustand keine gespeicherten Seiten verraten. Beim Anlegen schlägt La Clave passende Konten zur Verknüpfung vor, erlaubt aber ebenso das eigenständige Speichern – auch unverknüpfte Passkeys melden ganz normal an und lassen sich später direkt im Konto-Editor nachverknüpfen.
* **Zentrale Verwaltung & sicherer Gerätewechsel**: Details ansehen, Verknüpfung lösen, mit Countdown-Schutz löschen oder alle Passkeys auf einmal leeren – direkt im Editor oder unter „Passkeys verwalten“. Beim Gerätewechsel wandern Passkeys sicher im verschlüsselten `.laclave`-Backup mit und lassen sich zudem offline aus Bitwarden / KeePass / FIDO CXF importieren; Klartext-Exporte enthalten niemals Passkey-Privatschlüssel.

### 🚀 6. Schnelle Suche, Drittanbieter-Import/Export & Passwort- / Passphrase-Generator
* **6-stufige Token-Suche & Tresor-Sortierung**: Präfix-Treffer, Buchstaben vor Ziffern, mehrteilige Suchbegriffe in beliebiger Reihenfolge und zusammengeschriebene Wörter – mit dynamischer Ergebnisanzahl passend zur Displayhöhe. Kategorien lassen sich nach Autofill / TOTP / Passkey filtern sowie nach Alter oder A–Z sortieren; langes Drücken auf eine Karte öffnet den Bearbeitungs-Drawer.
* **Offline-Import aus 14 Drittanbieter-Quellen**: Parst Exporte aus 14 gängigen Browsern, Passwortmanagern sowie FIDO CXF komplett lokal (inkl. Passkey-Migration) – mit automatischer Formaterkennung, maskierter Vorschau vor dem Import und verlustfreier Zusammenführung (bestehende Passwörter werden nie still überschrieben; siehe Tabelle unten).
* **Offener Export (kein Vendor Lock-in)**: Export als Standard-JSON (empfohlen – behält Kategorien, mehrere URLs und TOTP) oder RFC-4180-CSV, abgesichert durch Klartext-Warnung, Bestätigungs-Häkchen und erneute Biometrie-/PIN-Prüfung.
* **Passwort- / Passphrase-Generator & Offline-Schwächehinweis**: Dual-Modus im Editor – klassisch 6 bis 32 Zeichen mit frei wählbaren Zeichengruppen, Ausschluss verwechselbarer Zeichen und gewichteten Sonderzeichen, oder per Tipp im **Passphrase-Modus** (3 bis 6 Wörter aus der offiziellen Offline-EFF-Large-Wortliste, gut merkbar und längenbegrenzt). Eine kompakte Offline-Wortliste mit über 35.000 häufigen schwachen Passwörtern vermeidet schwache Muster bereits beim Generieren und warnt dezent bei schwachen eigenen Eingaben.
* **Smart-Import aus Zwischenablage & Backup-Erkennung**: Strukturierte Textblöcke lassen sich per Regex gesammelt einlesen; „Tresor wiederherstellen“ findet automatisch das neueste `.laclave`- oder `.txt`-Backup im Standardordner.

### 🎨 7. Sicher und angenehm im Alltag
* **Flüssige Motion & abgestufter Dunkelmodus**: Physikalische Feder-Drawer, magnetisches Zusammenspiel mehrerer Drawer, sanfte Modal-Übergänge mit Blur, flimmerfreie sanfte Text-Übergänge beim Sprachwechsel und im Passwortgenerator, kühle Schiefergrau-Stufen mit angepassten 16 Akzentfarben und dezentes haptisches Feedback ganz ohne Vibrations-Berechtigung (abschaltbar).
* **Zwei Farbschemata & Drei-Sprachen-Unterstützung**: Klare „Eine Gruppe, eine Farbe“-Struktur in den Einstellungen mit fließendem Wechsel zwischen „Klassisch“ und „Sanft“; sofortiger Sprachwechsel zwischen 简体中文, English und Deutsch ohne Neustart – inklusive automatischer Einspalten-Kapselansicht im Tresor bei längeren Kategorienamen.
* **Dreistufige Schriftgröße & kompakte APK**: Schriftgrößen „Klein / Standard / Groß“ kombiniert mit 392dp-Viewport-Skalierung für saubere Lesbarkeit auf jedem Display.
* **Starke Biometrie**: Beschränkt sich gezielt auf hardwaregestützte starke Biometrie (`BIOMETRIC_STRONG` – echter Fingerabdruck / 3D-Gesichtsscan) und blockiert unsichere 2D-Gesichtserkennung.
* **Schneller Update-Check**: Über die Schaltfläche „Updates“ am unteren Rand der Einstellungen (oder per Doppeltipp auf das Logo im Über-Dialog) gelangst du direkt zu GitHub Releases im Browser – die App selbst bleibt 100 % offline.

⚠️⚠️⚠️ **Standard-PIN der App: 1234 (bitte möglichst früh ändern)** ⚠️⚠️⚠️

---

## Import- / Export-Kompatibilität

| Bereich | Dateiformate & Unterstützung |
| :--- | :--- |
| **Verschlüsselter Export** | Exportiert im eigenen `.laclave`-Format (V2: 600.000 Runden PBKDF2-HMAC-SHA256 + AES-256-GCM + Selbst-Entschlüsselungstest im RAM vor dem Schreiben). Autofill-Daten, Passkeys (eigener verschlüsselter Block, ab Android 14 oder bei vorhandenen Passkeys sichtbar) sowie alle / nur verknüpfte TOTP-Codes sind frei wählbar; direkter Export nach `Documents/LaClave/` mit Fallback auf den System-Dateiauswahldialog. |
| **Verschlüsselter Import** | Erkennt automatisch oder per Dateiauswahl `.laclave` (V2) sowie ältere `.txt`-Backups (V1 OpenSSL-Format) und schreibt sie atomar in einer Transaktion zurück – 100 % vor- und abwärtskompatibel. Unverschlüsselte JSON-Dateien werden strikt abgewiesen. |
| **Offener Export** | Exportiert als **Standard-JSON** (Bitwarden-kompatibel, empfohlen – bewahrt Kategorien, mehrere URLs und TOTP/HOTP) oder **Allgemeines CSV** (RFC 4180, ohne Leerzeichen in Passwörtern zu verändern). Erfordert Klartext-Warnung, Risikobestätigung und erneute Biometrie-/PIN-Freigabe *(aus Sicherheitsgründen enthält der Klartext-Export keine Passkey-Privatschlüssel)*. |
| **Drittanbieter-Import** | Unterstützt **CSV / JSON / ZIP (`.1pux` / Dashlane / Proton Pass) / XML (KeePass 2.x)** mit automatischer Erkennung für 14 Quellen: **Chrome, Apple Passwörter / Safari, Firefox, Bitwarden (inkl. Passkeys), 1Password, KeePass (inkl. `KPEX_PASSKEY`), Proton Pass, LastPass, Dashlane, Enpass, NordPass, Keeper, FIDO CXF (Passkey-Migration) und Allgemeines CSV**. *(Bei verschlüsselten Fremdformaten wie `.kdbx` oder verschlüsseltem JSON gibt die App einen klaren Hinweis zum Export im offenen Format.)* |
| **TOTP-Export** | Zwei Modi: ① **Verschlüsselt** als `.laclave-otp` (600.000 Runden PBKDF2 + AES-256-GCM + Integritäts-Selbsttest); ② **Klartext** als `.txt` (zeilenweise Standard-`otpauth://`-URIs inkl. HOTP- und Steam-Guard-Parametern für gängige 2FA-Apps). |
| **TOTP-Import** | Unterstützt 13 Quellen mit automatischer Erkennung: **La Clave (`.laclave-otp`/`.txt`), Google Authenticator (Multi-Batch-Kamera-Scan / QR-Bild aus Dateien / `otpauth-migration://`), 2FAS (Klartext & verschlüsseltes `.2fas`), andOTP (Klartext & verschlüsseltes `.aes`), Stratum (Klartext-JSON & Legacy-`.authpro` direkt entschlüsselt, Export-Hinweis bei Strong-Dateien), Aegis, Bitwarden, 1Password (`.1pux`/CSV), LastPass, Proton Authenticator, Ente Auth, Raivo OTP sowie allgemeiner `otpauth://`- / `steam://`-Text**. *(Volle Unterstützung für RFC 6238 TOTP, RFC 4226 HOTP-Zählercodes und Steam Guard.)* |

---

## Berechtigungen im Überblick

Alle im Android-Manifest von La Clave deklarierten Berechtigungen und ihr genauer technischer Zweck:

| Berechtigung | Status | Zweck & technische Einordnung |
| :--- | :---: | :--- |
| **Internetzugriff** (`INTERNET`) | **❌ Physisch entfernt** | **Nicht deklariert.** Auf Betriebssystemebene vollständig blockiert – selbst eingeschleuster Code könnte keine Netzwerkverbindung herstellen. |
| **Biometrie** (`USE_BIOMETRIC`) | **Deklariert** | Ruft den System-Fingerabdruck- oder 3D-Gesichtssensor zum schnellen Entsperren und zur Zweitbestätigung beim Klartext-Export auf. Biometriedaten verlassen nie die Hardware. |
| **Kamera** (`CAMERA`) | **Bei Bedarf** (`required="false"`) | Nur beim aktiven Scannen von TOTP- oder Google-Auth-QR-Codes angefordert. Dekodiert rein im RAM, speichert weder Fotos noch Videos und gibt die Kamera beim Schließen oder Sperren sofort wieder frei. |
| **Overlay-Schutz** (`HIDE_OVERLAY_WINDOWS`) | **Deklariert** (Normal) | Blendet ab Android 12 fremde Overlay-Fenster im Tresor sowie auf Autofill- und Passkey-Freigabeseiten aus (kombiniert mit Touch-Filterung gegen Tapjacking); automatisch erteilt, ohne Netzwerkzugriff. |
| **Speicher lesen** (`READ_EXTERNAL_STORAGE`) | **Bedingt** (`maxSdkVersion 32`) | Nur bis Android 12 zum automatischen Auffinden von Backups in `Documents/LaClave`; ab Android 13 übernimmt Scoped Storage / Dateiauswahl ganz ohne diese Berechtigung. |
| **Speicher schreiben** (`WRITE_EXTERNAL_STORAGE`) | **Bedingt** (`maxSdkVersion 32`) | Nur bis Android 12 zum Ablegen verschlüsselter Backups in `Documents/LaClave`; ab Android 13 inaktiv und nie abgefragt. |
| **Cloud-Backup & Gerätewechsel** (`allowBackup="false"` + `dataExtractionRules`) | **❌ Deaktiviert** | Unterbindet Android Auto-Backup, `adb backup` und stillen Geräte-zu-Geräte-Transfer (D2D) ab Android 12, damit lokale Tresordaten dein Gerät nicht unbemerkt verlassen. |

---

## Tech-Stack

* **Sprache & Nebenläufigkeit**: Kotlin + Coroutines / StateFlow
* **Native UI**: Jetpack Compose + Material 3
* **Lokale Speicherung**: Room SQLite (spaltenverschlüsselt) + Jetpack DataStore
* **Kryptografie & Sicherheit**:
  * Tresor-Verschlüsselung: natives `javax.crypto` **AES-256-GCM**
  * Schlüsselschutz: **Android Keystore / StrongBox**
  * PIN-Härtung: 600.000 Runden **PBKDF2-HMAC-SHA256** mit Constant-Time-Vergleich
  * Altformat-Kompatibilität: integrierte Migration für v1.1.x-Daten sowie Entschlüsselung älterer OpenSSL/CryptoJS-`.txt`-Backups
* **Offline-QR, 2FA & Passkeys**: `CameraX` + `ZXing-CPP` ohne Netz/GMS; reine Kotlin-Engine ohne Fremdabhängigkeiten für RFC 6238 TOTP, RFC 4226 HOTP & Steam Guard; natives `CredentialProviderService` ab Android 14 ohne GMS (reines Kotlin CTAP2 CBOR + JCA ES256 / Ed25519 / RS256 WebAuthn L3)
* **Passwortprüfung & i18n**: komprimierte Offline-FNV-64-Wortliste mit 35.000+ Einträgen (Binärsuche ohne String-GC) & offizielle Offline-EFF-Large-Wortliste; entkoppelte typsichere ZH/EN/DE-Spracharchitektur
* **Offline-Ressourcen**: Compose Material Icons & eigene Vektor-Icons, hochauflösende 2K-WebP-Assets und eingebettete Schriftarten komplett lokal verpackt

---

## Systemanforderungen & Kompatibilität

* **Minimum (Offline-Tresor)**:  
  **Android 8.0 (API 26) oder höher** *(APK `minSdk` ist Android 7.0, Autofill setzt jedoch Android 8.0+ voraus)*.
* **Standard (Volles Autofill inkl. Tastaturleiste)**:  
  **Android 11 (API 30) oder höher** mit kompatibler Tastatur (z. B. Gboard).
* **Umfassend (Echtzeit-Blur + Zwischenablage-Schutz + Browser-Autofill)**:  
  **Android 12+ (empfohlen: Android 13 / API 33 oder höher)**.
* **Voller Funktionsumfang (inkl. Offline-System-Passkeys)**:  
  **Android 14 (API 34) oder höher** *(natives `CredentialProviderService` erst ab Android 14 verfügbar; unter Android 13 und älter werden Passkey-Ansichten ausgeblendet, per Backup eingespielte Passkeys bleiben jedoch vollständig erhalten, verwaltbar und exportierbar)*.
* **Hinweis**:  
  Einzelne stark beschnittene ältere Hersteller-ROMs (z. B. bestimmte Android-8.x-Systeme) implementieren AOSP `AutofillService` nicht vollständig; Browser-Autofill und Passkeys hängen zudem von der Unterstützung des jeweiligen Browsers ab.

---

## Download, Installation & Updates

### 📥 Erstinstallation
1. Öffne rechts die **[Releases](https://github.com/nexen33/LaClaveApp/releases)**-Seite und lade die aktuelle `La.Clave_v1.3.5_release.apk` herunter.
2. Tippe auf dem Android-Gerät auf die APK. Da die App unabhängig signiert ist und außerhalb von App-Stores erscheint, zeigt Android ggf. einen Hinweis zu unbekannten Quellen – dort einfach auf „Weitere Details“ → „Trotzdem installieren“ tippen.

### 🔄 Nahtlose Updates
* Alle Versionen werden mit demselben **durchgehenden Signaturschlüssel (Keystore)** signiert.
* Für ein Update reicht es, die neue APK einfach drüberzuinstallieren – Android prüft die Signatur automatisch und **übernimmt alle gespeicherten Konten und Einstellungen zu 100 %**.

---

## Häufig gestellte Fragen (FAQ)

### Q1: Kann ich meine Daten retten, wenn ich meine Haupt-PIN vergessen habe?
> **Kein Cloud-Reset, aber Wiederherstellung per Offline-Backup.**  
> Da La Clave rein lokal nach dem Zero-Knowledge-Prinzip arbeitet, gibt es weder Server noch Hintertüren zum Zurücksetzen der PIN.  
> **Solange du zuvor ein verschlüsseltes Backup (`.laclave`) exportiert hast**: App einfach **deinstallieren und neu installieren (oder App-Daten löschen)**, eine neue Haupt-PIN vergeben, „Tresor wiederherstellen“ wählen und die Datei mit deinem Backup-Passwort entschlüsseln – alle Einträge sind wieder da.  
> *Exportiere nach wichtigen Änderungen am besten regelmäßig ein aktuelles Backup.*

### Q2: Wie nehme ich meinen Tresor auf ein neues Smartphone mit?
> 1. Auf dem alten Gerät unter Einstellungen → „Tresor exportieren“ eine verschlüsselte `.laclave`-Datei sichern;
> 2. Datei per Bluetooth, USB-Kabel oder lokalem Transfer aufs neue Gerät kopieren;
> 3. La Clave installieren, PIN festlegen, „Tresor wiederherstellen“ wählen und mit dem Backup-Passwort einspielen.

### Q3: Warum gibt es kein WebDAV, OneDrive oder Cloud-Sync?
> „Strikt offline“ ist das Fundament von La Clave. Jede Online-Synchronisation würde die physische Null-Internet-Garantie aufheben und zusätzliche Angriffsflächen schaffen. Ein verschlüsseltes Backup lokal zu übertragen bleibt die sauberste und transparenteste Lösung.

### Q4: Gefährdet System-Autofill den reinen Offline-Betrieb?
> **Überhaupt nicht.**  
> La Clave hat weiterhin keinerlei Internet-Berechtigung – Analyse, Zuordnung und Ausfüllen laufen vollständig lokal auf dem Gerät. Im gesperrten Zustand werden weder Einträge entschlüsselt noch gespeicherte Websites an andere Apps verraten; erst nach deiner Biometrie- oder PIN-Freigabe werden Zugangsdaten eingefügt.

### Q5: Welche Apps und Browser unterstützen Autofill? Warum erscheint in manchen Browsern kein Speicherhinweis?
> **Die meisten nativen Apps und gängigen Browser funktionieren, abhängig von System und Browser:**
> 1. **System & Tastatur**: Empfohlen ab Android 8.0+; Vorschläge direkt in der Tastaturleiste benötigen Android 11+ und eine passende Tastatur (z. B. Gboard).
> 2. **Chrome**: In aktuellen Chrome-Versionen (ideal ab Android 14) muss unter Chrome-Einstellungen → Autofill-Dienste „Mit anderem Dienst automatisch ausfüllen“ aktiviert werden.
> 3. **Andere Browser**: Edge, Opera, Brave, Firefox usw. lösen beim Login teils keinen Standard-Speicherhinweis aus. Dafür lässt sich in den Autofill-Einstellungen „Browser-Speicher-Kompatibilität“ aktivieren (eine interne Vorprüfung verhindert unnötige Doppel-Hinweise bei maskierten Logins).
> 4. **Ältere Custom-ROMs**: Einzelne stark gekürzte Android-8.x-ROMs unterstützen AOSP `AutofillService` nur unvollständig.

### Q6: Wie greifen Verknüpfungen, Empfehlungen und mehrere Konten pro Website ineinander?
> * **Verknüpfung & Empfehlungen**: Apps und Domains lassen sich beim Bearbeiten direkt zuordnen. Bei noch nicht verknüpften Seiten schlägt La Clave nach dem Entsperren passende Einträge anhand des Titels vor; mit aktiviertem „Manuelle Wahl merken“ reicht einmaliges Auswählen für künftiges Direktfüllen.
> * **Mehrere Konten**: Wenn du auf derselben Seite mehrere Konten nutzt (z. B. mehrere Mail-Adressen), schalte „Manuelle Wahl merken“ einfach aus – dann bleibt die Auswahl jedes Mal flexibel offen.
> * **Ruhiger Modus**: Mit „Nur für verknüpfte Einträge“ bleibt die App auf unkonfigurierten Seiten komplett still; wer Einträge ausschließlich in der App pflegen möchte, kann zusätzlich „Beim Login zum Speichern fragen“ deaktivieren.

### Q7: Stimmen Offline-TOTP-/HOTP-Codes auch ohne Internet? Werden unverknüpfte Codes beim Handywechsel mitgesichert?
> * **Offline-Genauigkeit**: TOTP- und Steam-Guard-Codes berechnen sich ausschließlich aus `Geheimschlüssel + aktueller Systemzeit`, ganz ohne Server – solange „Uhrzeit automatisch einstellen“ aktiv ist, stimmen die 6- bzw. 5-stelligen Codes zu 100 %. **HOTP** basiert auf einem lokalen monotonen Zähler: Jeder Refresh zählt automatisch hoch und bleibt über alle verknüpften Konten synchron, ebenfalls komplett offline.
> * **Autofill-Zusammenspiel**: Ist ein 2FA-Code mit einem Konto verknüpft und „Automatisch kopieren“ aktiv, landet der aktuelle Code beim Einfügen des Passworts in der Zwischenablage (Restlaufzeit bei TOTP, 60 s bei HOTP). Auf eigenen 2FA-Seiten werden zudem Einzel- sowie 6-, 8- und 5-teilige Steam-Felder direkt ausgefüllt *(Auslösung abhängig von der jeweiligen Zielseite)*.
> * **Vollständiges Backup**: Bei „Tresor exportieren“ ist standardmäßig „Alle TOTP“ aktiv – gesichert werden sowohl verknüpfte Codes als auch der unverknüpfte TOTP-Pool samt Schnell-Sortierung. Zusätzlich gibt es jederzeit den separaten „TOTP-Export“.

### Q8: Warum wechselt die Tresor-Ansicht auf Englisch oder Deutsch manchmal automatisch in eine einspaltige Kapselliste?
> Das ist ein **adaptives Dual-Layout**, damit längere englische oder deutsche Kategorienamen im ursprünglich für kurze chinesische Begriffe ausgelegten Zweispaltengitter nicht unschön abgeschnitten werden:
> * Auf **简体中文** bleibt der Tresor immer im klassischen Zweispaltengitter;
> * Auf **English / Deutsch** wechselt die Ansicht bei leerem Tresor oder sobald ein nicht-chinesischer Kategoriename den Grenzwert der gewählten Schriftgröße erreicht (Klein ≥10 / Standard ≥9 / Groß ≥8 Zeichen) automatisch auf eine geräumige **einspaltige Kapselliste** mit kurzem Hinweis. Bei durchweg kurzen Labels bleibt das Zweispaltengitter erhalten.

### Q9: Warum setzen Passkeys Android 14+ voraus? Funktionieren eigenständige Passkeys ohne Kontoverknüpfung beim Login und Gerätewechsel?
> * **Systemvoraussetzung & Aktivierung**: Android öffnet den systemweiten `CredentialProviderService` für Drittanbieter erst ab Android 14 (API 34). Tippe ab Android 14 in den Einstellungen auf „Autofill/Passkey Dienst“ und wähle oder aktiviere La Clave in den Systemeinstellungen *(in Chrome zusätzlich unter Chrome-Einstellungen → Autofill-Dienste „Mit anderem Dienst automatisch ausfüllen“ aktivieren)*.
> * **Auch eigenständig nutzbar**: Beim Erstellen eines Passkeys kannst du ihn direkt mit einem bestehenden Konto verknüpfen oder eigenständig speichern – auch unverknüpfte Passkeys funktionieren beim Login ganz normal und lassen sich später jederzeit im Konto-Editor nachverknüpfen oder unter „Passkeys verwalten“ zentral pflegen.
> * **Gerätewechsel**: Über „Tresor exportieren“ mit aktiviertem „Passkeys“-Haken wandern deine Passkey-Privatschlüssel verschlüsselt aufs neue Smartphone. Klartext-Exporte (JSON / CSV) enthalten aus Sicherheitsgründen niemals Passkey-Privatschlüssel.

---

## Lizenz

Ab `v1.3.5` steht dieses Projekt unter der **Creative Commons Namensnennung – Nicht kommerziell – Weitergabe unter gleichen Bedingungen 4.0 International Lizenz (CC BY-NC-SA 4.0)**, Copyright (c) 2026 **Tun&PaMa AG** *(frühere Versionen bis `v1.3.0` verbleiben unter CC BY-NC 4.0)*.
- Offizieller englischer Lizenztext: siehe [LICENSE](./LICENSE);
- Chinesische Referenzübersetzung: siehe [LICENSE.zh-CN.md](./LICENSE.zh-CN.md);
- Markenrichtlinie, De-Branding-Pflicht für Ableitungen & Drittanbieter-Hinweise: siehe [TRADEMARK_AND_NOTICE.md](./TRADEMARK_AND_NOTICE.md).

**Besonderer Hinweis: Dieses Projekt dient ausschließlich der persönlichen technischen Forschung und nicht-kommerziellen Nutzung. Jegliche kommerzielle Verwertung oder kostenpflichtige Weitergabe ist ausdrücklich untersagt. Nicht-kommerzielle Ableitungen müssen ebenfalls unter CC BY-NC-SA 4.0 mit vollständiger Quellen- und Lizenzverlinkung geteilt werden, einen eigenen App-Namen und eine eigene Paket-ID verwenden sowie sämtliche Markenkennzeichen (`La Clave`, `Tun&PaMa AG`, `Tun&PaMa Familie`) aus der App-Oberfläche entfernen (siehe [TRADEMARK_AND_NOTICE.md](./TRADEMARK_AND_NOTICE.md)).**

## Drittanbieter-Lizenzen & Danksagung

La Clave bündelt bzw. nutzt folgende offene Ressourcen und Bibliotheken unter ihren jeweiligen Lizenzen:
- **EFF Large Wordlist for Passphrases** (`res/raw/eff_large_wordlist.gz`): Erstellt von der [Electronic Frontier Foundation (EFF)](https://www.eff.org/deeplinks/2016/07/new-wordlists-passphrases), lizenziert unter [CC BY 3.0 US](https://creativecommons.org/licenses/by/3.0/us/). Für die Offline-Nutzung wurden die 5-stelligen Würfelnummern sowie 4 Einträge mit Bindestrich entfernt (7.772 reine Buchstabenwörter) und per GZIP komprimiert; dies impliziert keine Unterstützung durch die EFF.
- **Eingebettete Schriftarten (Pacifico & Instrument Serif)**: `pacifico_regular.ttf` und `instrument_serif_italic.ttf` stehen unter der [SIL Open Font License 1.1 (OFL-1.1)](https://openfontlicense.org/).
- **Kernbibliotheken (Apache License 2.0)**: AndroidX / Jetpack (Compose, Material 3, Room, DataStore, CameraX, Biometric, Credentials, Autofill), Kotlin & `kotlinx.serialization` sowie `ZXing-CPP Android` stehen unter der [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).

## Haftungsausschluss

1. **Forschung & nicht-kommerzielle Nutzung**: Dieses Projekt ist ein freies Open-Source-Vorhaben für mehr Komfort und Offline-Sicherheit bei der persönlichen Passwortverwaltung. Jede kommerzielle Nutzung ist untersagt.
2. **Zero-Knowledge-Architektur & Eigenverantwortung**: Die App arbeitet zu 100 % offline ohne Cloud-Server, externe Verbindungen, Hintertüren oder Generalschlüssel. Die Verantwortung für die Haupt-PIN, die physische Gerätesicherheit sowie die Aufbewahrung verschlüsselter Backups liegt allein beim Nutzer.
3. **Bereitstellung „wie besehen“ („AS IS“)**: Die Software wird ohne ausdrückliche oder stillschweigende Gewährleistung bereitgestellt. Für Datenverlust, nicht wiederherstellbare Zugangsdaten oder direkte bzw. indirekte Schäden durch vergessene PINs, verlorene Backups, Hardwaredefekte, Fehlbedienung oder Systemabstürze übernehmen Autoren und Rechteinhaber keinerlei Haftung.
4. **Unabhängigkeit & Markenhinweis**: Dieses Projekt ist eine unabhängige Open-Source-Implementierung und steht in keiner geschäftlichen Verbindung, Partnerschaft, Sponsoring- oder Autorisierungsbeziehung zu den in dieser Dokumentation oder App genannten kommerziellen oder offenen Passwortmanagern, 2FA-Authenticatoren, Betriebssystem-, Tastatur- oder Browser-Herstellern. Sämtliche Produktnamen, Formatbezeichnungen und Marken gehören ihren jeweiligen Rechteinhabern und dienen ausschließlich der sachlichen Beschreibung lokaler Datenmigration, Formatkompatibilität und Systemgrenzen.

---

<p align="center">
  <img src="https://github.com/user-attachments/assets/1020823e-93c4-448f-831a-a2218f9da445" width="100%" />
</p>

<p align="center">
  <em>Viel Spaß damit!</em><br />
  <em>Entwickelt mit ❤️ von Tun&PaMa Familie</em><br />
  <em>Sicher ist sicher.</em>
</p>
