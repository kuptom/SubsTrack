#!/usr/bin/env bash
#
# SubsTrack — jednorázový setup vlastního F-Droid repa (fdroidserver 2.4.x)
#
# Co dělá:
#   1. Zkontroluje fdroidserver + Android SDK
#   2. Spustí `fdroid init` (VYGENERUJE repo keystore + config.yml)
#   3. Přidá repo_name/description/icon do config.yml
#   4. Připraví metadata/ a repo/ adresáře
#
# CO SE vygeneruje (ZÁLOHOVAT do KeePass — viz docs/fdroid/KEY-BACKUP.md):
#   - fdroid/keystore.p12   ← REPO podepisovací klíč (podepisuje index repu)
#   - fdroid/config.yml     ← OBSAHUJE HESLA KEBSTORE — NIKDY NEZVEŘEJNIT
#   - (APK se podepisuje stávajícím new_release.jks — ten zálohovat taky!)
#
# Použití:
#   bash scripts/fdroid/setup-local.sh
#

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

# Konfigurace přes environment (zadat před spuštěním, pokud se liší)
FDROID_VENV="${FDROID_VENV:-$HOME/.venvs/fdroid}"
FDROID_BIN="$FDROID_VENV/bin/fdroid"
SDK_PATH="${ANDROID_HOME:-$HOME/Android/sdk}"
FDROID_DIR="${FDROID_DIR:-$PROJECT_ROOT/fdroid}"

log() { echo "[INFO]  $*"; }
ok()  { echo "[OK]    $*"; }
err() { echo "[CHYBA] $*" >&2; }

# ---------------------------------------------------------------------------
# 1. Kontroly
# ---------------------------------------------------------------------------

if [ ! -x "$FDROID_BIN" ]; then
    err "fdroidserver nenalezen: $FDROID_BIN"
    err "Nainstaluj: python3 -m venv ~/.venvs/fdroid && ~/.venvs/fdroid/bin/pip install fdroidserver"
    exit 1
fi
ok "fdroidserver: $("$FDROID_BIN" --version 2>&1 | head -1)"

if [ ! -d "$SDK_PATH" ]; then
    err "Android SDK nenalezen: $SDK_PATH (nastav ANDROID_HOME)"
    exit 1
fi
ok "Android SDK: $SDK_PATH"

if [ -f "$FDROID_DIR/config.yml" ]; then
    err "$FDROID_DIR/config.yml již existuje — repo už bylo inicializováno."
    err "Pokud chceš přegenerovat, smaž ručně $FDROID_DIR (A NEJDRIV ZALOHUJ KLÍČE!)"
    exit 1
fi

# ---------------------------------------------------------------------------
# 2. fdroid init — vygeneruje keystore.p12 + config.yml
# ---------------------------------------------------------------------------

mkdir -p "$FDROID_DIR"
cd "$FDROID_DIR"

log "Spouštím fdroid init (generuje repo keystore + config.yml)..."
ANDROID_HOME="$SDK_PATH" "$FDROID_BIN" init

if [ ! -f "$FDROID_DIR/keystore.p12" ] || [ ! -f "$FDROID_DIR/config.yml" ]; then
    err "fdroid init nesel do konce — zkontroluj výše."
    exit 1
fi
ok "Vygenerováno: keystore.p12 + config.yml"

# ---------------------------------------------------------------------------
# 3. Doplnit config.yml (repo_name, popis, ikona)
# ---------------------------------------------------------------------------

ICON_SRC="$PROJECT_ROOT/fastlane/metadata/android/en-US/images/icon.png"
if [ -f "$ICON_SRC" ]; then
    cp "$ICON_SRC" "$FDROID_DIR/repo-icon.png"
fi

{
    echo "repo_name: SubsTrack Repository"
    echo "repo_description: |"
    echo "  Vlastni F-Droid repo aplikace SubsTrack."
    echo "  Offline tracker predplatneho — bez reklam, bez sledovani."
    if [ -f "$FDROID_DIR/repo-icon.png" ]; then
        echo "repo_icon: repo-icon.png"
    fi
    echo "disabled: false"
    echo "upstream: https://f-droid.org"
    echo "archive_older: 0"
} >> "$FDROID_DIR/config.yml"
ok "Config doplnen (repo_name, popis, ikona)"

# ---------------------------------------------------------------------------
# 4. Adresáře repo/ a metadata/
# ---------------------------------------------------------------------------

mkdir -p "$FDROID_DIR/repo" "$FDROID_DIR/metadata"

# Metadata pro lokalni binarni repo (bez Builds sekce)
META_SRC="$PROJECT_ROOT/docs/fdroid/binary-repo-metadata.yml"
if [ -f "$META_SRC" ]; then
    cp "$META_SRC" "$FDROID_DIR/metadata/com.substrack.yml"
    ok "Metadata zkopírována do metadata/com.substrack.yml"
fi

# ---------------------------------------------------------------------------
# 5. Shrnutí + varování
# ---------------------------------------------------------------------------

cat << EOF

===========================================================================
  SETUP DOKONČEN — $FDROID_DIR
===========================================================================

  SOUBORY, KTERÉ MUSÍŠ ZÁLOHOVAT DO KEEPASS (docs/fdroid/KEY-BACKUP.md):

  1. $FDROID_DIR/keystore.p12      ← REPO KLÍČ (podepisuje index repu)
     + keystorepass / keypass z config.yml
  2. $FDROID_DIR/config.yml        ← OBSAHUJE HESLA — NIKDY NEZVEŘEJŇOVAT!
  3. $PROJECT_ROOT/new_release.jks ← APK KLÍČ (podepisuje aplikaci)
     + storePassword / keyPassword z local.properties

  DALŠÍ KROKY:
  1. Zalohuj klíče do KeePass (docs/fdroid/KEY-BACKUP.md)
  2. Vytvoř GitHub repo pro Pages (např. 'substrack-fdroid')
  3. Build:  bash scripts/fdroid/build-and-deploy.sh --dry-run
  4. Deploy: bash scripts/fdroid/build-and-deploy.sh --deploy

===========================================================================
EOF