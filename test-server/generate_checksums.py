#!/usr/bin/env python3
"""
Generates SubsTrack backup test files and computes valid SHA-256 checksums.

The checksum algorithm mirrors BackupManager.kt exactly:
  - canonical body = the whole JSON object minus the "checksum" and "warnings" keys
  - canonical form = object keys sorted recursively (objects joined with ","),
    arrays in order (joined with ", " — Kotlin joinToString default),
    primitives serialized as Gson would (strings JSON-escaped, numbers as-is,
    booleans true/false, null as "null")
  - checksum = SHA-256 hex (lowercase) of the canonical body (UTF-8)

Run:  python3 generate_checksums.py
Output: *.json files in the same directory.
"""

import hashlib
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))

# Fixed timestamps (epoch millis) used across the fixtures
T_2024_01_01 = 1704067200000
T_2025_01_01 = 1735689600000
T_2025_06_01 = 1748736000000
T_2025_12_31 = 1767139200000


def canonical(v):
    """Reproduce BackupManager.canonicalize + Gson primitive serialization."""
    if v is None:
        return "null"
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, int):
        return str(v)
    if isinstance(v, float):
        # Python repr matches Java Double.toString for the values used here
        return repr(v)
    if isinstance(v, str):
        return json.dumps(v, ensure_ascii=False)
    if isinstance(v, list):
        # BackupManager.canonicalize joins array elements with Kotlin's
        # joinToString DEFAULT separator ", " (comma + space), while objects
        # use an explicit "," separator. This asymmetry is intentional in the
        # app code and must be mirrored here.
        return "[" + ", ".join(canonical(x) for x in v) + "]"
    if isinstance(v, dict):
        return "{" + ",".join(
            json.dumps(k, ensure_ascii=False) + ":" + canonical(v[k]) for k in sorted(v)
        ) + "}"
    raise TypeError(f"unsupported type: {type(v)}")


def checksum_of(body: dict) -> str:
    """SHA-256 hex of the canonical body (checksum/warnings excluded)."""
    canonical_body = {k: v for k, v in body.items() if k not in ("checksum", "warnings")}
    return hashlib.sha256(canonical(canonical_body).encode("utf-8")).hexdigest()


def write_json(name: str, obj: dict) -> str:
    path = os.path.join(HERE, name)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write("\n")
    return path


# ── valid_full.json — comprehensive modern backup ────────────────────
valid_full_subscriptions = [
    {
        "id": 1, "name": "Netflix Standard", "paymentAmount": 354.0,
        "status": "ACTIVE", "startDate": T_2024_01_01,
        "paymentFrequency": "MONTHLY", "contractDurationType": "MONTHS",
        "contractDurationValue": 12, "contractEndDate": T_2025_01_01,
        "icon": "🎬", "currency": "CZK",
        "dismissedUntil": None, "lastNotifiedDate": None,
        "remindersEnabled": True, "reminderType": "TWO_WEEKS",
        "customReminderDays": None, "reminderDaysBefore": 7,
        "reminderTimeHour": 9, "reminderIntervalMonths": None,
    },
    {
        "id": 2, "name": "Spotify Premium", "paymentAmount": 10.99,
        "status": "ACTIVE", "startDate": T_2024_06_01 if False else 1717200000000,
        "paymentFrequency": "MONTHLY", "contractDurationType": "INDEFINITE",
        "contractDurationValue": 1, "contractEndDate": None,
        "icon": "🎵", "currency": "EUR",
        "dismissedUntil": None, "lastNotifiedDate": T_2025_06_01,
        "remindersEnabled": True, "reminderType": "TWO_WEEKS",
        "customReminderDays": None, "reminderDaysBefore": 14,
        "reminderTimeHour": 8, "reminderIntervalMonths": 3,
    },
    {
        "id": 3, "name": "Fitlab Gym", "paymentAmount": 2400.0,
        "status": "ACTIVE", "startDate": T_2024_01_01,
        "paymentFrequency": "YEARLY", "contractDurationType": "SPECIFIC_DATE",
        "contractDurationValue": 1, "contractEndDate": T_2025_12_31,
        "icon": "💪", "currency": "CZK",
        "dismissedUntil": None, "lastNotifiedDate": None,
        "remindersEnabled": True, "reminderType": "THIRTY_DAYS",
        "customReminderDays": None, "reminderDaysBefore": 14,
        "reminderTimeHour": 12, "reminderIntervalMonths": None,
    },
    {
        "id": 4, "name": "AWS Cloud", "paymentAmount": 25.0,
        "status": "SUSPENDED", "startDate": T_2024_01_01,
        "paymentFrequency": "MONTHLY", "contractDurationType": "INDEFINITE",
        "contractDurationValue": 1, "contractEndDate": None,
        "icon": "☁️", "currency": "USD",
        "dismissedUntil": None, "lastNotifiedDate": None,
        "remindersEnabled": False, "reminderType": "TWO_WEEKS",
        "customReminderDays": None, "reminderDaysBefore": 14,
        "reminderTimeHour": 12, "reminderIntervalMonths": None,
    },
    {
        "id": 5, "name": "The Economist", "paymentAmount": 99.0,
        "status": "ACTIVE", "startDate": T_2024_01_01,
        "paymentFrequency": "WEEKLY", "contractDurationType": "YEARS",
        "contractDurationValue": 1, "contractEndDate": None,
        "icon": "📈", "currency": "GBP",
        "dismissedUntil": None, "lastNotifiedDate": None,
        "remindersEnabled": True, "reminderType": "CUSTOM",
        "customReminderDays": 3, "reminderDaysBefore": 3,
        "reminderTimeHour": 0, "reminderIntervalMonths": None,
    },
    {
        "id": 6, "name": "Telefon+Net", "paymentAmount": 599.0,
        "status": "ACTIVE", "startDate": T_2024_01_01,
        "paymentFrequency": "MONTHLY", "contractDurationType": "DAYS",
        "contractDurationValue": 365, "contractEndDate": None,
        "icon": "📱", "currency": "PLN",
        "dismissedUntil": None, "lastNotifiedDate": None,
        "remindersEnabled": True, "reminderType": "SIXTY_DAYS",
        "customReminderDays": None, "reminderDaysBefore": 60,
        "reminderTimeHour": 18, "reminderIntervalMonths": None,
    },
    {
        "id": 7, "name": "SwissCom Flat", "paymentAmount": 12.5,
        "status": "ACTIVE", "startDate": T_2024_01_01,
        "paymentFrequency": "YEARLY", "contractDurationType": "MONTHS",
        "contractDurationValue": 24, "contractEndDate": None,
        "icon": "🏔️", "currency": "CHF",
        "dismissedUntil": None, "lastNotifiedDate": None,
        "remindersEnabled": True, "reminderType": "TWO_WEEKS",
        "customReminderDays": None, "reminderDaysBefore": 30,
        "reminderTimeHour": 23, "reminderIntervalMonths": None,
    },
    {
        "id": 8, "name": "Stará knihovna", "paymentAmount": 250.0,
        "status": "TERMINATED", "startDate": T_2024_01_01,
        "paymentFrequency": "MONTHLY", "contractDurationType": "MONTHS",
        "contractDurationValue": 6, "contractEndDate": T_2025_01_01,
        "icon": "📚", "currency": "CZK",
        "dismissedUntil": T_2025_06_01, "lastNotifiedDate": None,
        "remindersEnabled": False, "reminderType": "TWO_WEEKS",
        "customReminderDays": None, "reminderDaysBefore": 14,
        "reminderTimeHour": 12, "reminderIntervalMonths": None,
    },
    {
        "id": 9, "name": " stánek Deník", "paymentAmount": 15.0,
        "status": "ACTIVE", "startDate": T_2024_01_01,
        "paymentFrequency": "DAILY", "contractDurationType": "MONTHS",
        "contractDurationValue": 1, "contractEndDate": None,
        "icon": "📰", "currency": "CZK",
        "dismissedUntil": None, "lastNotifiedDate": None,
        "remindersEnabled": True, "reminderType": "ONE_WEEK",
        "customReminderDays": None, "reminderDaysBefore": 1,
        "reminderTimeHour": 6, "reminderIntervalMonths": None,
    },
]

valid_full_events = [
    {"id": 101, "subscriptionId": 1, "subscriptionName": "Netflix Standard", "eventType": "CREATED", "timestamp": T_2024_01_01, "details": None},
    {"id": 102, "subscriptionId": 1, "subscriptionName": "Netflix Standard", "eventType": "EDITED", "timestamp": T_2025_01_01, "details": "Cena upravena"},
    {"id": 103, "subscriptionId": 4, "subscriptionName": "AWS Cloud", "eventType": "SUSPENDED", "timestamp": T_2025_06_01, "details": None},
    {"id": 104, "subscriptionId": 4, "subscriptionName": "AWS Cloud", "eventType": "RESUMED", "timestamp": T_2025_06_01, "details": None},
    {"id": 105, "subscriptionId": 8, "subscriptionName": "Stará knihovna", "eventType": "TERMINATED", "timestamp": T_2025_01_01, "details": None},
    {"id": 106, "subscriptionId": 8, "subscriptionName": "Stará knihovna", "eventType": "RESTORED", "timestamp": T_2025_06_01, "details": None},
    {"id": 107, "subscriptionId": None, "subscriptionName": "Smazaný service", "eventType": "DELETED", "timestamp": T_2025_06_01, "details": None},
    {"id": 108, "subscriptionId": 2, "subscriptionName": "Spotify Premium", "eventType": "REMINDER_SENT", "timestamp": T_2025_06_01, "details": None},
    {"id": 109, "subscriptionId": 2, "subscriptionName": "Spotify Premium", "eventType": "REMINDER_ACTION", "timestamp": T_2025_06_01, "details": "Snooze 1 den"},
    {"id": 110, "subscriptionId": 3, "subscriptionName": "Fitlab Gym", "eventType": "REMINDER_CONFIG", "timestamp": T_2025_06_01, "details": None},
]

valid_full_body = {
    "schemaVersion": 1,
    "app": "substrack",
    "appVersion": "1.0.0-test",
    "createdAt": T_2025_06_01,
    "counts": {"sub": 9, "events": 10},
    "checksum": "",
    "preferences": {
        "theme": "DARK",
        "language": "cs",
        "currency": "CZK",
        "sort": {"key": "EXPIRY_DATE", "direction": "ASCENDING"},
    },
    "subscriptions": valid_full_subscriptions,
    "events": valid_full_events,
}
valid_full_body["checksum"] = checksum_of(valid_full_body)

# ── legacy.json — old format, no checksum ────────────────────────────
legacy = {
    "schemaVersion": 1,
    "app": "substrack",
    "appVersion": "0.9.0",
    "createdAt": T_2024_01_01,
    "counts": {"sub": 3, "events": 0},
    "preferences": {
        "theme": "SYSTEM",
        "language": "system",
        "currency": "CZK",
        "sort": {"key": "EXPIRY_DATE", "direction": "ASCENDING"},
    },
    "subscriptions": [
        {
            "id": 1, "name": "Retro TV", "paymentAmount": 199.0,
            "isActive": True, "startDate": T_2024_01_01,
            "paymentFrequency": "MONTHLY", "contractDurationType": "MONTHS",
            "contractDurationValue": 12, "contractEndDate": None,
            "icon": "📺", "currency": "CZK",
            "dismissedUntil": None, "lastNotifiedDate": None,
            "remindersEnabled": True, "reminderType": "TWO_WEEKS",
            "customReminderDays": None,
            # reminderDaysBefore / reminderTimeHour / reminderIntervalMonths
            # intentionally missing -> Gson defaults (14 / 12 / null)
        },
        {
            "id": 2, "name": "Retro Magazín", "paymentAmount": 89.0,
            "isActive": False, "startDate": T_2024_01_01,
            "paymentFrequency": "WEEKLY", "contractDurationType": "MONTHS",
            "contractDurationValue": 6, "contractEndDate": None,
            "icon": "📖", "currency": "CZK",
            "dismissedUntil": None, "lastNotifiedDate": None,
            "remindersEnabled": True, "reminderType": "ONE_WEEK",
            "customReminderDays": None,
        },
        {
            "id": 3, "name": "Retro Rádio", "paymentAmount": 49.0,
            # isActive missing -> defaults to ACTIVE
            "startDate": T_2024_01_01,
            "paymentFrequency": "MONTHLY", "contractDurationType": "INDEFINITE",
            "contractDurationValue": 1, "contractEndDate": None,
            "icon": "📻", "currency": "CZK",
            "dismissedUntil": None, "lastNotifiedDate": None,
            "remindersEnabled": False, "reminderType": "TWO_WEEKS",
            "customReminderDays": None,
        },
    ],
    # "events" intentionally missing -> Gson default (empty list)
}

# ── edge_cases.json — skip-with-warning paths ────────────────────────
edge_cases = {
    "schemaVersion": 1,
    "app": "substrack",
    "appVersion": "1.0.0-test",
    "createdAt": T_2025_06_01,
    "counts": {"sub": 6, "events": 3},
    "preferences": {
        "theme": "LIGHT",
        "language": "en",
        "currency": "EUR",
        "sort": {"key": "EXPIRY_DATE", "direction": "ASCENDING"},
    },
    "subscriptions": [
        {   # unknown paymentFrequency -> skipped
            "id": 10, "name": "Fortnightly Box", "paymentAmount": 100.0,
            "status": "ACTIVE", "startDate": T_2024_01_01,
            "paymentFrequency": "FORTNIGHTLY", "contractDurationType": "MONTHS",
            "contractDurationValue": 1, "contractEndDate": None,
            "icon": "📦", "currency": "CZK", "remindersEnabled": True,
            "reminderType": "TWO_WEEKS", "reminderDaysBefore": 14,
            "reminderTimeHour": 12,
        },
        {   # unknown contractDurationType -> skipped
            "id": 11, "name": "Weird Duration", "paymentAmount": 50.0,
            "status": "ACTIVE", "startDate": T_2024_01_01,
            "paymentFrequency": "MONTHLY", "contractDurationType": "FORTNIGHTS",
            "contractDurationValue": 1, "contractEndDate": None,
            "icon": "⏳", "currency": "CZK", "remindersEnabled": True,
            "reminderType": "TWO_WEEKS", "reminderDaysBefore": 14,
            "reminderTimeHour": 12,
        },
        {   # unknown reminderType -> skipped
            "id": 12, "name": "Odd Reminder", "paymentAmount": 60.0,
            "status": "ACTIVE", "startDate": T_2024_01_01,
            "paymentFrequency": "MONTHLY", "contractDurationType": "MONTHS",
            "contractDurationValue": 1, "contractEndDate": None,
            "icon": "🔔", "currency": "CZK", "remindersEnabled": True,
            "reminderType": "DAILY", "reminderDaysBefore": 14,
            "reminderTimeHour": 12,
        },
        {   # unknown status -> warning, falls back to legacy/default (ACTIVE)
            "id": 13, "name": "Paused Account", "paymentAmount": 70.0,
            "status": "PAUSED", "startDate": T_2024_01_01,
            "paymentFrequency": "MONTHLY", "contractDurationType": "MONTHS",
            "contractDurationValue": 1, "contractEndDate": None,
            "icon": "⏸️", "currency": "CZK", "remindersEnabled": True,
            "reminderType": "TWO_WEEKS", "reminderDaysBefore": 14,
            "reminderTimeHour": 12,
        },
        {   # duplicate id 14 -> second one skipped
            "id": 14, "name": "Valid One", "paymentAmount": 80.0,
            "status": "ACTIVE", "startDate": T_2024_01_01,
            "paymentFrequency": "MONTHLY", "contractDurationType": "MONTHS",
            "contractDurationValue": 1, "contractEndDate": None,
            "icon": "✅", "currency": "CZK", "remindersEnabled": True,
            "reminderType": "TWO_WEEKS", "reminderDaysBefore": 14,
            "reminderTimeHour": 12,
        },
        {   # duplicate id 14 again -> skipped
            "id": 14, "name": "Valid One Copy", "paymentAmount": 80.0,
            "status": "ACTIVE", "startDate": T_2024_01_01,
            "paymentFrequency": "MONTHLY", "contractDurationType": "MONTHS",
            "contractDurationValue": 1, "contractEndDate": None,
            "icon": "✅", "currency": "CZK", "remindersEnabled": True,
            "reminderType": "TWO_WEEKS", "reminderDaysBefore": 14,
            "reminderTimeHour": 12,
        },
    ],
    "events": [
        {"id": 201, "subscriptionId": 13, "subscriptionName": "Paused Account",
         "eventType": "EXPLODED", "timestamp": T_2025_06_01, "details": None},
        {"id": 202, "subscriptionId": 14, "subscriptionName": "Valid One",
         "eventType": "CREATED", "timestamp": T_2024_01_01, "details": None},
        {"id": 202, "subscriptionId": 14, "subscriptionName": "Valid One",
         "eventType": "EDITED", "timestamp": T_2025_01_01, "details": None},
    ],
}

# ── invalid_checksum.json — valid structure, wrong checksum ──────────
invalid_checksum = dict(valid_full_body)
invalid_checksum["checksum"] = "0" * 64

# ── invalid_app.json — wrong app id ──────────────────────────────────
invalid_app = {
    "schemaVersion": 1,
    "app": "othersync",
    "appVersion": "1.0.0",
    "createdAt": T_2025_06_01,
    "counts": {"sub": 0, "events": 0},
    "checksum": "",
    "preferences": {
        "theme": "SYSTEM", "language": "system", "currency": "CZK",
        "sort": {"key": "EXPIRY_DATE", "direction": "ASCENDING"},
    },
    "subscriptions": [],
    "events": [],
}

# ── invalid_schema.json — unsupported schema version ─────────────────
invalid_schema = {
    "schemaVersion": 999,
    "app": "substrack",
    "appVersion": "1.0.0",
    "createdAt": T_2025_06_01,
    "counts": {"sub": 0, "events": 0},
    "checksum": "",
    "preferences": {
        "theme": "SYSTEM", "language": "system", "currency": "CZK",
        "sort": {"key": "EXPIRY_DATE", "direction": "ASCENDING"},
    },
    "subscriptions": [],
    "events": [],
}

# ── empty.json — minimal valid backup with valid checksum ────────────
empty_body = {
    "schemaVersion": 1,
    "app": "substrack",
    "appVersion": "1.0.0-test",
    "createdAt": T_2025_06_01,
    "counts": {"sub": 0, "events": 0},
    "checksum": "",
    "preferences": {
        "theme": "SYSTEM",
        "language": "system",
        "currency": "CZK",
        "sort": {"key": "EXPIRY_DATE", "direction": "ASCENDING"},
    },
    "subscriptions": [],
    "events": [],
}
empty_body["checksum"] = checksum_of(empty_body)


def main():
    write_json("valid_full.json", valid_full_body)
    write_json("legacy.json", legacy)
    write_json("edge_cases.json", edge_cases)
    write_json("invalid_checksum.json", invalid_checksum)
    write_json("invalid_app.json", invalid_app)
    write_json("invalid_schema.json", invalid_schema)
    write_json("invalid_json.json", {"broken": True})  # placeholder, overwritten below
    with open(os.path.join(HERE, "invalid_json.json"), "w", encoding="utf-8") as f:
        f.write("{ this is not valid JSON at all !!!\n")
    write_json("empty.json", empty_body)

    print("Generated files:")
    for name in sorted(os.listdir(HERE)):
        if name.endswith(".json"):
            print(f"  {name}")
    print(f"\nvalid_full checksum: {valid_full_body['checksum']}")
    print(f"empty checksum:      {empty_body['checksum']}")


if __name__ == "__main__":
    main()