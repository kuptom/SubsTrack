# SubsTrack — test fixtures for import testing (port 8099)

Testovací backup soubory pro ověření funkčnosti importu v SubsTrack
(`BackupManager.importBackup` / `loadAndValidate`). Soubory se vystavují
jednoduchým HTTP serverem na portu **8099**.

## Spuštění serveru

```bash
cd test-server
python3 serve.py          # port 8099 (výchozí)
python3 serve.py 9000     # vlastní port
```

Server běží na `http://localhost:8099/`. Soubory lze stáhnout např.:

```bash
curl -O http://localhost:8099/valid_full.json
```

## Import do aplikace

1. Soubor stáhnout (např. `curl -O http://<server>:8099/<soubor>.json`).
2. V aplikaci otevřít import backupu a vybrat stažený soubor
   (SAF file picker — `content://` URI).
3. Zvolit režim **Replace** (smaže vše a importuje) nebo **Merge**
   (přidá pouze neexistence záznamy).

> Tip: pro emulator lze soubor pushnout přímo:
> `adb push valid_full.json /sdcard/Download/`

## Přehled souborů a očekávané výsledky

| Soubor | Obsah | Očekávaný výsledek importu |
|---|---|---|
| `valid_full.json` | Kompletní moderní backup: 9 subscriptionů pokrývajících všechny stavy (ACTIVE/SUSPENDED/TERMINATED), frekvence (DAILY/WEEKLY/MONTHLY/YEARLY), typy trvání (DAYS/MONTHS/YEARS/SPECIFIC_DATE/INDEFINITE) a měny (CZK/EUR/USD/GBP/PLN/CHF); 10 eventů všech typů; **platné SHA-256 checksum** | ✅ Success, 9 subscriptions + 10 events, žádné warnings |
| `legacy.json` | Starý formát: `isActive` boolean, chybějící `reminderDaysBefore`/`reminderTimeHour`/`reminderIntervalMonths`/`events` (Gson defaulty), **bez checksumu** | ✅ Success + warning „checksum missing — verification skipped"; legacy stavy: id 1 ACTIVE, id 2 TERMINATED, id 3 ACTIVE |
| `edge_cases.json` | Neznámé enumy (`FORTNIGHTLY`, `FORTNIGHTS`, `DAILY` reminderType, `PAUSED` status), duplicitní id subscriptionů i eventů, neznámý eventType; bez checksumu | ✅ Success + warnings: 3 subscriptiony přeskočeny (neznámé enumy), 1 duplicitní id 14 přeskočeno, id 13 `PAUSED` → fallback ACTIVE s warningem, event `EXPLODED` přeskočen, duplicitní event id 202 přeskočen; importovány zbylé záznamy |
| `invalid_checksum.json` | Platná struktura, ale checksum `000…0` | ❌ Hard failure: „checksum mismatch (the file may be corrupted)" |
| `invalid_app.json` | `app` = "othersync" | ❌ Hard failure: „not a SubsTrack backup" |
| `invalid_schema.json` | `schemaVersion` = 999 | ❌ Hard failure: „unsupported schema version" |
| `invalid_json.json` | Rozbitý JSON | ❌ Hard failure: „JSON is not parseable as a backup" |
| `empty.json` | Minimální platný backup (0 subscriptionů, 0 eventů), **platné checksum** | ✅ Success; v Replace režimu smaže existující data |

## Co fixture pokrývají (checklist funkčnosti)

- **Checksum validace**: platná (`valid_full`, `empty`), chybějící (`legacy`, `edge_cases`), neplatná (`invalid_checksum`)
- **Hard failury**: špatné `app`, unsupported `schemaVersion`, rozbitý JSON
- **Skip-with-warning**: neznámé enumy (paymentFrequency, contractDurationType, reminderType, status, eventType), duplicitní id
- **Legacy backward compatibility**: `isActive` → stav, defaulty chybějících polí
- **Replace vs Merge režimy**: Replace maže vše (včetně `empty.json`), Merge přidá jen chybějící id
- **Reminder nastavení**: `reminderDaysBefore` (1–60), `reminderTimeHour` (0, 6, 8, 9, 12, 18, 23), `reminderIntervalMonths` (3), `remindersEnabled` (true/false)
- **Měny a formátování**: všech 6 měn z `Currency` enumu
- **Event history**: všech 10 typu `SubscriptionEventType`, včetně `subscriptionId = null`

## Regenerace checksumů

Pokud něco změníš, spusť:

```bash
python3 generate_checksums.py
```

Checksum algoritmus replicuje `BackupManager.canonicalize`: rekursivně
setříděné klíče objektů, pole v pořadí, prymityvy dle Gson; checksum je
SHA-256 hex (lowercase) z UTF-8 bajtů kanonického těla (bez `checksum`
a `warnings` polí).