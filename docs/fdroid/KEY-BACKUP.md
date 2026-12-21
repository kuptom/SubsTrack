# Zálohování klíčů — SubsTrack F-Droid repo

Přehled **všech klíčů a hesel**, které vznikají nebo se používají při vlastním
F-Droid repu. Ke každé položce přiřaď zálohu do KeePass **ihned po vzniku**.

---

## 📋 Klíče — přehled

| # | Soubor / údaj | Co podepisuje | Kde leží | Fáze vzniku |
|---|---------------|---------------|----------|-------------|
| 1 | `new_release.jks` | **APK** (aplikace) | `~/LLM - testy/SubsTrack/new_release.jks` | už existuje (řijen 2026) |
| 2 | Hesla k #1 | — | `local.properties` (`storePassword`, `keyPassword`, `keyAlias`) | už existují |
| 3 | `keystore.p12` | **Index repu** (index.xml/jar) | `fdroid/keystore.p12` | vzniká při `setup-local.sh` |
| 4 | Hesla k #3 | — | `fdroid/config.yml` (`keystorepass`, `keypass`, `repo_keyalias`) | vzniká při `fdroid init` |
| 5 | GitHub účet + PAT/SSH | Push do Pages repa | tvůj GitHub | teď |

---

## 🔑 Klíč #1+2: APK podepisovací klíč (NEJDŮLEŽITĚJŠÍ!)

**`new_release.jks`** — podepisuje aplikaci. Bez něj **nejde aktualizovat
aplikaci u uživatelů** (Android vyžaduje stejný klíč pro aktualizace).
Používá se i pro Google Play.

### Co zálohovat do KeePass:
- [ ] Soubor `new_release.jks` (přiložit jako attachment)
- [ ] `storePassword` (z `local.properties`)
- [ ] `keyPassword` (z `local.properties`)
- [ ] `keyAlias` = `substrack`
- [ ] Certificate fingerprint (SHA-256): `D1:E3:AD:10:CD:0E:98:2A:95:E5:E5:A1:6A:84:9A:52:2C:29:EC:15:AA:6F:31:01:BE:FD:C8:35:65:92:65:CA`

⚠️ **Tento klíč je kritický.** Ztráta = nová aplikace pro všechny uživatele
(nebo nucená migrace). Zálohuj minimálně 2× (např. KeePass + offline encrypted USB).

---

## 🔑 Klíč #3+4: Repo podepisovací klíč

**`keystore.p12`** — podepisuje **index repozitáře** (soubory `index.xml`,
`index.jar`, …). F-Droid klient podle něj ověřuje integritu obsahu repu.
Vzniká **jedinokrát** při `setup-local.sh` (příkaz `fdroid init`).

### Co zálohovat do KeePass (ihned po `fdroid init`):
- [ ] Soubor `fdroid/keystore.p12` (attachment)
- [ ] `keystorepass` (z `fdroid/config.yml`)
- [ ] `keypass` (z `fdroid/config.yml`)
- [ ] `repo_keyalias` (z `fdroid/config.yml`)
- [ ] Certificate fingerprint — získáš příkazem:
  ```bash
  keytool -list -keystore fdroid/keystore.p12 -storetype PKCS12 \
    -storepass "<keystorepass>" 2>/dev/null | grep "SHA-256"
  ```
  F-Droid klient se při přidání repu optá na fingerprint — ulož si ho.
  Ověřeno 2026-12-21: `49:DD:55:E5:95:FB:BB:B8:EF:6C:82:60:FC:B3:23:CD:09:69:8C:48:60:CC:64:9A:9A:C1:0A:54:37:8D:9E:15`

⚠️ **Tento klíč taky nikdy nevejde na webserver.** GitHub Pages hostuje
jen veřejné soubory z `repo/` — `keystore.p12` a `config.yml` tam nikdy
nepatří.

⚠️ **Pokud `fdroid init` spustíš dvakrát** (smažeš `fdroid/` a znovu
inicializuješ), vygeneruje se **nový klíč** a starý index už není platný.
Proto: zálohuj hned a nemaž bez rozmyslu.

---

## 🔑 Klíč #5: GitHub

- [ ] Přihlášení k GitHub účtu (kuptom)
- [ ] PAT (Personal Access Token) nebo SSH klíč pro push do Pages repa
- [ ] Název Pages repa: např. `substrack-fdroid`

Pokud někdy zvažuješ CI deploy s keystory v GitHub Secrets: **nedoporučeno.**
F-Droid dokumentace výslovně varuje, že repo klíče nesmí být na veřejném
serveru. Secrets nejsou veřejně servovatelné, ale kompromitace GitHub
účtu = kompromitace klíčů. Locální build + push je bezpečnější.

---

## 📁 Co NESMÍ nikdy na webserver / do gitu

- `fdroid/config.yml` (obsahuje hesla)
- `fdroid/keystore.p12`
- `new_release.jks`, `release.jks` (už v .gitignore přes `*.jks`)
- `local.properties` (hesla)
- Cokoli s `*Password*`

Všechno toto je již v `.gitignore` (`.jks`, `fdroid/`, `local.properties`).

---

## ✅ Checklist po dokončení setupu

1. [ ] `setup-local.sh` spuštěn → vznikly `keystore.p12` + `config.yml`
2. [ ] **Hned zálohovat** `keystore.p12` + hesla do KeePass (klíč #3+4)
3. [ ] Zkontrolovat zálohu `new_release.jks` + hesel (klíč #1+2) — už bys měl mít
4. [ ] Uložit fingerprint obou klíčů (výše)
5. [ ] Vytvořit GitHub Pages repo, zkopírovat `fdroid/repo/` obsah, pushnout
6. [ ] Přidat repo URL do F-Droid klientu, ověřit fingerprint při potvrzení
7. [ ] Otestovat instalaci/aktualizace aplikace z vlastního repu

---

## 🔄 Kdy zálohovat (opakování)

| Událost | Co zálohovat |
|---------|--------------|
| Po `fdroid init` | `keystore.p12` + hesla z config.yml |
| Po každé změně `new_release.jks` | nový .jks + hesla |
| Po každé změně hesel v local.properties | nová hesla |
| Po vytvoření GitHub PAT | PAT uložit |
| Pravidelně (např. ročně) | ověřit, že všechny zálohy jsou čitelné |

---

## 🧪 Sandbox test (dočasně)

Při ověřování bylo vytvořeno `/tmp/fdroid-sandbox/` s **testovacími** klíči
(`keystore.p12`, `config.yml`). **Smaž ho**, aby se neplel s produkčními
klíči: `rm -rf /tmp/fdroid-sandbox`