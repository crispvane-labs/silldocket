# SillDocket

**SillDocket** is a privacy-first, Markdown-first Android wishlist application that stores one portable Markdown (`.md`) note per saved product link and its metadata.

## Core Principles

- **One Markdown Note per Product:** Saves every wishlist item (title, merchant store, product link, source price + ISO currency code, tags, target buy date, pinned state, and filenotes) as a clean YAML-frontmatter Markdown (`.md`) file in `Documents/SillDocket` by default, or in any user-selected alternate folder (such as Google Drive via Android Storage Access Framework) with live bi-directional sync.
- **Zero-PII & Local-First:** No account creation, no analytics, and no ads.
- **High-Contrast Accessible Monochrome UI:** Pure black-and-white interface across Light, Dark, and Auto (system) appearance modes, with full-color rendering reserved for product photos and user-attached media.
- **Compliance First:** Targets Android 16 (`API 36`), `minSdk 26`, 16 KB ELF page-size alignment, and R8 full-mode shrinking.

## Public Documentation & Privacy

Public documentation and privacy pages are staged for `https://crispvanelabs.com/silldocket`.
