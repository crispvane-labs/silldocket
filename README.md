# SillDocket

**SillDocket** is a privacy-first, Markdown-first Android wishlist application that stores one portable Markdown (`.md`) note per saved product link and its metadata.

## Core Principles

- **One Editable Markdown Note per Product:** Saves every wishlist item as a single structured Markdown (`.md`) template with headers for every form section (`## Product Title`, `## Product Link`, `## Merchant Store Name`, `## Product Image URL`, `## Price`, `## Currency Code`, `## Tags`, `## Target Buy Date`, `## Pinned`, and `## User's Notes` at the bottom) in `Documents/SillDocket` by default, or in any user-selected alternate folder (such as Google Drive via Android Storage Access Framework) with live bi-directional sync.
- **Zero-PII & Local-First:** No account creation, no analytics, and no ads.
- **High-Contrast Accessible Monochrome UI:** Pure black-and-white interface across Light, Dark, and Auto (system) appearance modes, with full-color rendering reserved for remote product preview images.
- **Compliance First:** Targets Android 16 (`API 36`), `minSdk 26`, 16 KB ELF page-size alignment, and R8 full-mode shrinking.

## Public Documentation & Privacy

Public documentation and privacy pages are staged for `https://crispvanelabs.com/silldocket`.
