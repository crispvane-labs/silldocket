# SillDocket

**SillDocket** is a privacy-first, Markdown-first Android wishlist application that stores one portable Markdown (`.md`) note per saved product link and its metadata.

## Core Principles

- **One Editable Markdown Note per Product:** Saves every wishlist item as a single structured Markdown (`.md`) template with headers for every form section (`## Product Title`, `## Product Link`, `## Merchant Store Name`, `## Price`, `## Currency Code`, `## Tags`, `## Target Buy Date`, `## Pinned`, and `## User's Notes` at the bottom) in `Documents/SillDocket` by default, or in any user-selected alternate folder (such as Google Drive via Android Storage Access Framework) with live bi-directional sync.
- **Privacy-First Link Ingestion & RAM-Only Screenshot OCR:** Strips tracking/referral parameters from product URLs, enforces SSRF/DNS-rebinding and redirect caps, and supports Play-compliant RAM-only on-device OCR (Google Play Services ML Kit Text Recognition) when users explicitly share or pick a product screenshot—never saving any image files to local storage.
- **Zero-PII & Local-First:** No account creation, no analytics, no remote product image loading, and no ads.
- **High-Contrast Accessible Monochrome UI:** Pure black-and-white interface across Light, Dark, and Auto (system) appearance modes with 4-rounded-corner buttons and `✓ ` active prefixes.
- **Compliance First:** Targets Android 16 (`API 36`), `minSdk 26`, 16 KB ELF page-size alignment, and R8 full-mode shrinking.

## Public Documentation & Privacy

Public documentation and privacy pages are staged for `https://crispvanelabs.com/silldocket`.
