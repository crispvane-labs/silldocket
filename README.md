# SillDocket

**SillDocket** is a privacy-first, Markdown-first Android wishlist application that stores one portable Markdown (`.md`) note per saved product link and its metadata.

## Core Principles

- **One Editable Markdown Note per Product:** Saves every wishlist item as a single structured Markdown (`.md`) template with headers for every form section (`## Product Title`, `## Product Link`, `## Merchant Store Name`, `## Price`, `## Currency Code`, `## Tags`, `## Target Buy Date`, `## Pinned`, and `## User's Notes` at the bottom) in `Documents/SillDocket` by default, or in any user-selected alternate folder (such as Google Drive via Android Storage Access Framework) with live bi-directional sync.
- **Privacy-First Link Ingestion & RAM-Only Screenshot OCR:** Strips tracking/referral parameters from product URLs, enforces SSRF/DNS-rebinding and redirect caps, and supports Play-compliant RAM-only on-device OCR (Google Play Services ML Kit Text Recognition) when users explicitly share or pick a product screenshot—never saving any image files to local storage.
- **Zero-PII & Local-First:** No account creation, no first-party analytics, no remote product image loading, and no ads. (Google's ML Kit component sends its own SDK diagnostics to Google; see `PRIVACY.md` section 4.)
- **High-Contrast Accessible Monochrome UI:** Pure black-and-white interface across Light, Dark, and Auto (system) appearance modes with 4-rounded-corner buttons and `✓ ` active prefixes.
- **Compliance First:** Targets Android 16 (`API 36`), `minSdk 26`, 16 KB ELF page-size alignment, and R8 full-mode shrinking.
- **Deletion-Safe Sync:** Folder sync decisions are made by a pure, unit-tested planner (`MarkdownSyncPlanner`); deleted items leave a short-lived local tombstone so a stale note can never bring them back.

## Public Documentation & Privacy

Public documentation and privacy pages are staged for `https://crispvanelabs.com/silldocket`.

## Build & Verify

```
./gradlew testDebugUnitTest lintRelease assembleDebug assembleRelease bundleRelease
```

- Requires JDK 21 and the Android SDK (platform 36, build-tools 36.0.0) with `ANDROID_HOME` set.
- Release outputs are unsigned by default; set `SILLDOCKET_RELEASE_STORE_FILE`, `SILLDOCKET_RELEASE_STORE_PASSWORD`, `SILLDOCKET_RELEASE_KEY_ALIAS`, and `SILLDOCKET_RELEASE_KEY_PASSWORD` in your local CI/shell environment to sign with your own upload key before distribution.
- The Room schema is exported to `app/schemas/` and the full `1 → 6` migration path (including with `PRAGMA foreign_keys = ON`) is exercised by `MigrationSqlTest`.
- Security controls and known limitations are listed in `SECURITY.md`; the complete dependency inventory is in `sbom.cdx.json` and `THIRD_PARTY_NOTICES.md`.
