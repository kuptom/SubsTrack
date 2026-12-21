#!/usr/bin/env bash
#
# SubsTrack — build APK + aktualizace F-Droid repa + deploy na GitHub Pages
#
# Predpoklady:
#   - fdroidserver v $FDROID_VENV (vychozi: ~/.venvs/fdroid)
#   - Android SDK v $ANDROID_HOME (vychozi: ~/Android/sdk)
#   - Spousteny setup-local.sh (fdroid/config.yml + keystore.p12 existuji)
#   - Pro deploy: $PAGES_REPO_DIR = lokalni klon GitHub Pages repa
#     (napr. ~/substrack-fdroid-pages, ktery slouzi jako site root)
#
# Prepinace:
#   --dry-run   Pripravi repo, ale nedeployuje
#   --deploy    Zkopiruje repo/ do Pages klonu + git commit (push spusti uzivatel)
#   --no-build  Preskoci gradle build (pouze fdroid update z existujiciho APK)
#
# Pouziti:
#   bash scripts/fdroid/build-and-deploy.sh --dry-run
#   bash scripts/fdroid/build-and-deploy.sh --deploy
#

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

FDROID_VENV="${FDROID_VENV:-$HOME/.venvs/fdroid}"
FDROID_BIN="$FDROID_VENV/bin/fdroid"
SDK_PATH="${ANDROID_HOME:-$HOME/Android/sdk}"
FDROID_DIR="${FDROID_DIR:-$PROJECT_ROOT/fdroid}"
PAGES_REPO_DIR="${PAGES_REPO_DIR:-}"

DRY_RUN=true
DEPLOY=false
NO_BUILD=false

for arg in "$@"; do
    case $arg in
        --dry-run)  DRY_RUN=true ;;
        --deploy)   DRY_RUN=false; DEPLOY=true ;;
        --no-build) NO_BUILD=true ;;
        *) echo "Neznama volba: $arg"; exit 1 ;;
    esac
done

log() { echo "[INFO]  $*"; }
ok()  { echo "[OK]    $*"; }
err() { echo "[CHYBA] $*" >&2; }

# ---------------------------------------------------------------------------
# Kontroly
# ---------------------------------------------------------------------------

if [ ! -x "$FDROID_BIN" ]; then
    err "fdroidserver nenalezen: $FDROID_BIN"
    exit 1
fi

if [ ! -f "$FDROID_DIR/config.yml" ]; then
    err "$FDROID_DIR/config.yml neexistuje — spust nejdrive setup-local.sh"
    exit 1
fi

# ---------------------------------------------------------------------------
# 1. Build APK
# ---------------------------------------------------------------------------

APK_SRC="$PROJECT_ROOT/app/build/outputs/apk/release/app-release.apk"

if [ "$NO_BUILD" = false ]; then
    log "Buildim release APK..."
    (cd "$PROJECT_ROOT" && ./gradlew assembleRelease -q)

    if [ ! -f "$APK_SRC" ]; then
        err "APK nenalezen: $APK_SRC"
        exit 1
    fi

    # Overit, ze je APK podepsane (release keystore musi existovat)
    KEYSTORE="$PROJECT_ROOT/new_release.jks"
    if [ ! -f "$KEYSTORE" ]; then
        err "Keystore $KEYSTORE neexistuje — APK by bylo nepodepsane!"
        err "F-Droid repo muze obsahovat jen PODEPSANE APK."
        exit 1
    fi
    ok "APK build hotov, keystore prítomen"
else
    if [ ! -f "$APK_SRC" ]; then
        err "--no-build ale APK neexistuje: $APK_SRC"
        exit 1
    fi
    log "--no-build: pouzivam existujici APK"
fi

# ---------------------------------------------------------------------------
# 2. Pripravit fdroid/ strukturu
# ---------------------------------------------------------------------------

mkdir -p "$FDROID_DIR/repo" "$FDROID_DIR/metadata"
cp "$APK_SRC" "$FDROID_DIR/repo/app-release.apk"

# Metadata pro lokalni binarni repo (bez Builds sekce)
META_SRC="$PROJECT_ROOT/docs/fdroid/binary-repo-metadata.yml"
if [ -f "$META_SRC" ]; then
    cp "$META_SRC" "$FDROID_DIR/metadata/com.substrack.yml"
fi

# ---------------------------------------------------------------------------
# 3. fdroid update — vygeneruje index, ikony, podpis repu
# ---------------------------------------------------------------------------

log "Spoustim fdroid update..."
cd "$FDROID_DIR"
ANDROID_HOME="$SDK_PATH" "$FDROID_BIN" update

if [ ! -f "$FDROID_DIR/repo/index.xml" ]; then
    err "index.xml nebyl vygenerovan — zkontroluj vypis vyse."
    exit 1
fi
ok "Repo index vygenerovan"

# Zobrazit, co je v repu
log "Obsah repo/:"
ls -lh "$FDROID_DIR/repo/" | grep -E "index|apk|icons" || true

# ---------------------------------------------------------------------------
# 4. Deploy na GitHub Pages
# ---------------------------------------------------------------------------

if [ "$DEPLOY" = false ]; then
    log "Dry-run dokonceno. Repo pripraveno v: $FDROID_DIR/repo"
    log "Pro deploy: PAGES_REPO_DIR=~/substrack-fdroid-pages bash scripts/fdroid/build-and-deploy.sh --deploy"
    exit 0
fi

if [ -z "$PAGES_REPO_DIR" ]; then
    err "--deploy ale PAGES_REPO_DIR neni nastaven."
    err "Vytvor lokalni klon Pages repa: git clone https://github.com/kuptom/substrack-fdroid.git ~/substrack-fdroid-pages"
    err "Pak: PAGES_REPO_DIR=~/substrack-fdroid-pages bash $0 --deploy"
    exit 1
fi

if [ ! -d "$PAGES_REPO_DIR/.git" ]; then
    err "PAGES_REPO_DIR ($PAGES_REPO_DIR) neni git repo."
    exit 1
fi

log "Deployuji do Pages repa: $PAGES_REPO_DIR"

# Spravna struktura: <pages-repo>/fdroid/repo/...
# (URL bude https://kuptom.github.io/substrack-fdroid/fdroid/repo/)
DEST="$PAGES_REPO_DIR/fdroid/repo"
mkdir -p "$DEST"

# Smazat starou obsah krome .git (bezrm je nebezpecne — pouzijeme find)
find "$DEST" -mindepth 1 -maxdepth 1 ! -name ".git" -exec rm -rf {} + 2>/dev/null || true

# Zkopirovane vsech generovanych souboru (index, APK, ikony...)
cp -r "$FDROID_DIR/repo/." "$DEST/"

cd "$PAGES_REPO_DIR"
git add -A
if git diff --cached --quiet; then
    ok "Zadne zmeny — repozitář uz je aktualni."
    exit 0
fi

git commit -m "repo: update $(date -u +%Y-%m-%d) ($(grep -m1 'versionName' "$FDROID_DIR/metadata/com.substrack.yml" 2>/dev/null || echo 'substrack'))"
ok "Commit vytvoren. Spust push manualne:"
log "  cd $PAGES_REPO_DIR && git push"
log ""
log "Po pushu bude repo dostupne na:"
log "  https://kuptom.github.io/substrack-fdroid/fdroid/repo/"