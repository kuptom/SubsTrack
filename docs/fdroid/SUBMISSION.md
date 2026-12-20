# F-Droid submission guide (oficiální fdroiddata)

Stav k 2026-12-20: metadata validované `fdroid lint` (fdroidserver 2.4.6),
release build ověřen lokálně bez keystoru (`./gradlew assembleRelease` → unsigned APK).

## Co je potřeba od tebe (vyžaduje GitLab účet)

1. **Registrovat/fork** na https://gitlab.com/fdroid/fdroiddata (tlačítko Fork).
2. **Vytvořit branch** např. `com.substrack` (neměnit master).
3. **Přidat soubor** `metadata/com.substrack.yml` — obsah = `docs/fdroid/fdroiddata-metadata.yml` z tohoto repozitáře (bez úvodního komentáře "Notes" je volitelný; doporučuji ho ponechat).
4. **Commit message**: `New app: com.substrack`
5. **Push do own forku** → na GitLabu zkontrolovat, že CI pipeline forku projde.
6. **Otevřít MR** do `fdroid/fdroiddata` (text níže).
7. **(Volitelné, doporučené)** Issue na https://gitlab.com/fdroid/rfp — "Request for Packaging", text níže. Zrychluje odbavení.

## Text MR (do popisu merge requestu)

```
New app: SubsTrack — com.substrack

SubsTrack is an offline-first subscription tracker: it keeps track of
recurring payments, reminds before renewal, and shows monthly/yearly
totals. No ads, no tracking, no network permission, no proprietary
dependencies. MIT licensed.

- Source: https://github.com/kuptom/SubsTrack
- Release tag: v1.0.0 (commit 6583f3faaba176d5eb9862f59311b1d12963e163)
- Build: Gradle, produces unsigned release APK (no keystore in build env),
  F-Droid signs with its own key.
- Store listing + localized metadata in fastlane/metadata/ (cs-CZ, en-US, …).
- UpdateCheckMode: Static — versionCode is computed from gradle.properties,
  not extractable by regex; new Builds entries will be added manually per
  release tag.
- No AntiFeatures.
```

## Text RFP issue (gitlab.com/fdroid/rfp)

```
App name: SubsTrack
Package ID: com.substrack
License: MIT
Source code: https://github.com/kuptom/SubsTrack
Website: —
Summary: Offline subscription tracker — recurring payments, renewal
  reminders, monthly/yearly cost overview.
Anti-features: none (no ads, no tracking, no network permission).

Metadata MR: <URL tvého MR ve fdroiddata>
Author: Tomáš Kupec (GitHub: kuptom)
```

## Poznámky

- `Builds.commit` musí být commit dostupný na GitHubu (ověřeno: `6583f3f…`
  = tag `v1.0.0`, pushnutý na origin i github). Dřívější hodnota `c443cde…`
  byla lokální dangling commit — NOT na remote.
- Kategorie: `Finance Manager` (`Money` byla z fdroiddata categories.yml
  odstraněna; `fdroid lint` by ji odmítl).
- `AntiFeatures` se vynechává celým (prázdný list `[]` lint odmítá — musí
  být dict).
- Po schválení MR a postavení na F-Droid build serveru: app se objeví v
  repozitáři obvykle do několika dní; sleduj MR a odpovídej na dotazy
  packagerů.