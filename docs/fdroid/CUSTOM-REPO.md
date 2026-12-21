# Vlastní F-Droid repozitář pro SubsTrack (GitHub Pages)

Oficiální fdroiddata application odmítlo (≥6 měsíců bez aktualizace). Vlastní
repo tento problém nemá — jste full administrátor. Dokumentace:
https://f-droid.org/en/docs/Setup_an_F-Droid_App_Repo/

## Ověřený tok (fdroidserver 2.4.6, otestováno 2026-12-21)

1. `fdroid init` vygeneruje `keystore.p12` (**repo klíč** — podepisuje index
   repu) + `config.yml` s náhodnými hesly.
2. APK podepisuje Gradle pomocí `new_release.jks` (**APK klíč**).
   `fdroid update` APK **nepodepisuje znovu** — jen indexuje stávající podpis.
3. `fdroid update` vygeneruje `index.xml`, `index.jar`, ikony do `repo/`.
4. Metadata: `metadata/com.substrack.yml` (sekce `Builds:` je u binárního
   repu irelevantní, ale nevadí).

## Architektura s GitHub Pages

```
LAPTOP (soukromí)                  GITHUB (veřejné)
fdroid/
├── config.yml      ← SECRET      substrack-fdroid/  (Pages repo)
├── keystore.p12    ← SECRET       └── fdroid/repo/
└── repo/           ← GENERUJESE      ├── index.xml, index.jar, …
    ├── index.*     ← DEPLOY →        ├── app-release.apk
    └── *.apk, icons/                 └── icons/
```

**Webserver hostuje JEN obsah `repo/`**. `config.yml`, `keystore.p12`,
`*.jks`, `local.properties` nikdy.

Výsledná URL: `https://kuptom.github.io/substrack-fdroid/fdroid/repo/`
(koncovka `/fdroid/repo/` = deep-link F-Droid klienta).

## Klíče a zálohování

**Podrobný checklist: [KEY-BACKUP.md](KEY-BACKUP.md)**

Stručně — zálohovat do KeePass:
1. `new_release.jks` + storePassword/keyPassword (APK klíč — kritický!)
2. `keystore.p12` + keystorepass/keypass (repo klíč — hned po `fdroid init`)
3. GitHub PAT/SSH

## Rychlý start

```bash
# 1. Instalace fdroidserver (pokud nemáš)
python3 -m venv ~/.venvs/fdroid
~/.venvs/fdroid/bin/pip install fdroidserver

# 2. Inicializace (vygeneruje keystore.p12 + config.yml)
bash scripts/fdroid/setup-local.sh
# → HNED zálohuj keystore.p12 + config.yml do KeePass!

# 3. Build +prepare repo (dry-run)
bash scripts/fdroid/build-and-deploy.sh --dry-run

# 4. GitHub: vytvoř repo 'substrack-fdroid', enable Pages (main, root)
git clone https://github.com/kuptom/substrack-fdroid.git ~/substrack-fdroid-pages

# 5. Deploy (zkopíruje repo/ do Pages klonu + commit)
PAGES_REPO_DIR=~/substrack-fdroid-pages bash scripts/fdroid/build-and-deploy.sh --deploy
cd ~/substrack-fdroid-pages && git push

# 6. F-Droid klient → Repositories → Add →
#    https://kuptom.github.io/substrack-fdroid/fdroid/repo/
#    (zkontroluj fingerprint repo klíče při potvrzení)
```

## Aktualizace aplikace

Při nové verzi:
1. Zvedni verzi v `gradle.properties`
2. `bash scripts/fdroid/build-and-deploy.sh --deploy`
3. `git push` v Pages repu
4. Uživatelé stáhnou aktualizaci z F-Droid klienta

## CI (`.github/workflows/fdroid-build.yml`)

Pouze ověření release buildu (unsigned, bez klíčů). **Deploy z CI s keystory
v GitHub Secrets nedoporučujeme** — F-Droid docs: repo klíče nesmí být na
veřejném serveru. Secrets nejsou veřejně servovatelné, ale kompromitace
GitHub účtu = kompromitace klíčů. Build + push lokálně = jednodušší a
bezpečnější model pro jednoho vývojáře.

## Testování

Do F-Droid klienta lze přidat i lokální repo:
`file:///absolute/path/to/SubsTrack/fdroid/repo`

Ověření podpisu APK:
```bash
~/Android/sdk/build-tools/35.0.0/apksigner verify --print-certs \
  fdroid/repo/app-release.apk
```

## Řešení problémů

- **„No Android SDK found"** při `fdroid init` → `export ANDROID_HOME=~/Android/sdk`
- **„has no metadata"** → metadata musí být v `metadata/com.substrack.yml`
  (ne v `repo/`)
- **Repo se nezobrazuje** → ověř, že URL končí `/fdroid/repo/`, že `index.xml`
  existuje a že APK je podepsané stejným klíčem jako předchozí verze