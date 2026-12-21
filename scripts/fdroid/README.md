# SubsTrack F-Droid Repository Scripts

Scripts for building and hosting a **custom F-Droid repository** on GitHub Pages.

## Verified flow (fdroidserver 2.4.6)

Tested end-to-end in a sandbox on 2026-12-21:

1. `fdroid init` generates `keystore.p12` (**repo signing key** — signs the
   repo index) + `config.yml` with random passwords.
2. The APK is signed separately by Gradle with `new_release.jks`
   (**APK signing key**). `fdroid update` does NOT re-sign the APK — it
   indexes the existing signature.
3. `fdroid update` generates `index.xml`, `index.jar`, `index-v1/v2`,
   icons etc. into `repo/`.
4. Metadata lives in `metadata/com.substrack.yml` (the `Builds:` section is
   harmless for binary repos).

## Keys — what to back up (see docs/fdroid/KEY-BACKUP.md)

| Key | Signs | Where | Back up when |
|-----|-------|-------|--------------|
| `new_release.jks` + passwords | APK (app updates!) | project root + `local.properties` | already exists — verify KeePass backup |
| `fdroid/keystore.p12` + passwords | repo index | `fdroid/` | **immediately after `fdroid init`** |
| GitHub PAT/SSH | push to Pages repo | — | when created |

**Never** put `config.yml`, `keystore.p12`, `*.jks` or `local.properties`
on the web server or in git.

## Scripts

### `setup-local.sh` — one-time initialization
- Checks fdroidserver (`~/.venvs/fdroid`) + Android SDK
- Runs `fdroid init` → generates `keystore.p12` + `config.yml`
- Appends repo_name/description/icon config
- Prepares `repo/` and `metadata/` directories

```bash
bash scripts/fdroid/setup-local.sh
```

Env overrides: `FDROID_VENV`, `ANDROID_HOME`, `FDROID_DIR`.

### `build-and-deploy.sh` — build + repo update + deploy
- Builds release APK (`./gradlew assembleRelease`, signed by Gradle if
  `new_release.jks` exists; fails if it doesn't — F-Droid repos need signed APKs)
- Copies APK + metadata into `fdroid/`
- Runs `fdroid update` → generates repo index
- `--deploy`: copies `repo/` contents into a local clone of the GitHub
  Pages repo and commits (push is left to you)

```bash
# Dry run (build + prepare repo, no deploy)
bash scripts/fdroid/build-and-deploy.sh --dry-run

# Full deploy (needs PAGES_REPO_DIR = local clone of the Pages repo)
PAGES_REPO_DIR=~/substrack-fdroid-pages bash scripts/fdroid/build-and-deploy.sh --deploy

# Skip Gradle build (reuse existing APK)
bash scripts/fdroid/build-and-deploy.sh --dry-run --no-build
```

## GitHub Pages setup

1. Create repo `substrack-fdroid` on GitHub, enable Pages (from `main`, root).
2. Clone it locally: `git clone … ~/substrack-fdroid-pages`
3. The deploy step puts generated files under `<pages-repo>/fdroid/repo/`,
   so the final URL is:
   `https://kuptom.github.io/substrack-fdroid/fdroid/repo/`
4. In the F-Droid client: Repositories → Add → that URL.
   The client will ask you to confirm the repo key fingerprint — compare
   it with the fingerprint of `keystore.p12` (see KEY-BACKUP.md).

## Directory layout (local, gitignored)

```
fdroid/
├── config.yml          # repo config + keystore passwords (SECRET)
├── keystore.p12        # repo signing key (SECRET)
├── repo-icon.png       # repo icon
├── repo/               # GENERATED: APK + index files + icons → this is deployed
│   ├── app-release.apk
│   ├── index.xml / index.jar / index-v1.json / index-v2.json
│   └── icons*/ …
└── metadata/
    └── com.substrack.yml
```

Only `repo/` contents ever go to GitHub. Everything else stays local.

## CI

`.github/workflows/fdroid-build.yml` only verifies the release build
(unsigned, no keys). Deploying from CI with keystores in GitHub Secrets
is **not recommended** — F-Droid docs: repo keys must never be on a public
server. Build + push locally.

## Testing locally

Add `file:///absolute/path/to/fdroid/repo` as a repo in the F-Droid client
to test before deploying to GitHub Pages.