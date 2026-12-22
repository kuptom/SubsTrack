# SubsTrack — Reprodukovatelný build

Tento návod popisuje, jak z reproduceknout release build SubsTracku a jak ověřit,
že distribuované APK (GitHub Releases, vlastní F-Droid repo) je skutečně podpisem
autorů a nebylo upraveno.

## 1. Požadované verze nástrojů

| Nástroj | Verze | Poznámka |
|---------|-------|----------|
| JDK | 21 (doporučeno Temurin) | `jvmTarget = JVM_21`; nastav přes `JAVA_HOME` nebo `~/.gradle/gradle.properties` (`org.gradle.java.home=…`) |
| Gradle | 9.9.4 | přes wrapper — `./gradlew` stáhne správnou verzi automaticky (`gradle/wrapper/gradle-wrapper.properties`) |
| Android Gradle Plugin (AGP) | 9.5.3 | viz `build.gradle.kts` |
| Kotlin | 2.3.21 (vestavěná podpora v AGP 9) | viz `build.gradle.kts` |
| Android SDK | compileSdk/targetSdk 37, build-tools dle AGP | platform 37 + build-tools nainstaluj přes Android Studio SDK Manager nebo `sdkmanager` |
| minSdk | 24 | — |

CI (`ci.yml`, `fdroid-build.yml`) používá `actions/setup-java` s Temurin JDK 21.

## 2. Přesné příkazy

```bash
# 1) Zkontroluj tag a commit
git fetch --tags github
git checkout v1.0.1

# 2) Build release APK
./gradlew assembleRelease --console=plain
```

Výstup: `app/build/outputs/apk/release/app-release.apk`

Podpis: podepíše se automaticky **pouze**, pokud existuje keystore
(`../new_release.jks`, cestu lze přepsat proměnnou `SUBSTrack_STORE_FILE` nebo
vlastností `storeFile`) a jsou k dispozici přihlašovací údaje
(`SUBSTrack_STORE_PASSWORD`, `SUBSTrack_KEY_PASSWORD`, `SUBSTrack_KEY_ALIAS` —
nebo klíče `storePassword`/`keyPassword` v `local.properties`, který se
nikdy nekmituje). Bez keystoru vznikne nepodepsaný `app-release.apk`
(tento režim používá F-Droid, který podepisuje vlastním klíčem).

Zkontroluj, že build prošel i testy (volitelné):

```bash
./gradlew test lint --console=plain
```

## 3. Ověření SHA-256 kontrolního součtu

Release APK na GitHub Releases je doplněno o soubor `app-release-v1.0.1.apk.sha256`.

```bash
# Stažený APK ověř proti součtu publikovanému u release:
sha256sum -c app-release-v1.0.1.apk.sha256
```

Ruční porovnání, pokud si chceš checksumy porovnat ručně:

```bash
sha256sum app-release-v1.0.1.apk
```

Stejný postup pro vlastní, lokálně postavený APK — pokudses build z identického
commitu a shodným JDK zreprodukoval, checksumy by se měly lišit (R8/minifikace a
datum podpisu nejsou deterministické), proto je **důvěryhodný kanál primárně
podpis APK, ne checksum**. Checksum slouží k detekci poškození/mitM při přenosu.

## 4. Ověření podpisu APK (důvěryhodný kanál)

```bash
# apksigner je součástí Android SDK build-tools
apksigner verify --verbose --print-certs app-release-v1.0.1.apk
```

Ověř, že:
- ověřovací zpráva končí `Verifies` (platné V1 + V2 + V3 podpisy),
- certifikát (`DN`, hash) odpovídá podepsanému release klíči autorů
  (fingerprint klíče je publikován v hlavním README — sekce Install / F-Droid repo
  a v poznámkách ke each GitHub releasu).

Pokud `apksigner` hlásí `WARNING: A required signature scheme was not found`
nebo `DOES NOT VERIFY`, APK nepřejímej a nespouštěj.

## 5. Ověření F-Droid repa

Vlastní F-Droid repo má vlastní klíč (repo signing key, fingerprint v README).
Při přidávání repa v F-Droid klientu klient vyžádá potvrzení fingerprintu:

```
49:DD:55:E5:95:FB:BB:B8:EF:6C:82:60:FC:B3:23:CD:09:69:8C:48:60:CC:64:9A:9A:C1:0A:54:37:8D:9E:15
```

Tento klíč podepisuje **metadata repa**, nikoli přímo APK (to podepisuje
`new_release.jks`).

## 6. Jak ověřit, že build je z konkrétního commitu

```bash
git tag -v v1.0.1          # ověří annotovaný tag (pokud je přidán GPG)
git rev-parse v1.0.1^{commit}
```

Commit tagu `v1.0.1` je uveden v poznámkách GitHub releasu; porovnej s
`git log` na GitHubu.