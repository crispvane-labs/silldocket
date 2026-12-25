# Security Policy — SillDocket

SillDocket follows OWASP MASVS v2.1 and EU Cyber Resilience Act (CRA) Art. 14 vulnerability-handling practices.

## Reporting a Vulnerability

Please report security issues privately through GitHub Private Vulnerability Reporting once published, or via the support contact listed at `https://crispvanelabs.com/silldocket`. Do not disclose unpatched vulnerabilities publicly.

We target initial acknowledgement within 24 hours and remediation assessment within 72 hours for critical or actively exploited issues.

## Security Controls (v0.2.8, cross-AI audited build)

| Area | Control | Where |
|---|---|---|
| SSRF / DNS rebinding | URL must satisfy both `java.net.URI` and OkHttp's parser; userinfo and over-long URLs rejected; IP literals parsed strictly (IPv4 dotted-quad only; IPv6 incl. mapped, compatible, NAT64, 6to4, Teredo); reserved ranges blocked; every resolved address checked by `SafePublicDns`; the connected peer address re-checked in a network interceptor | `WishlistValidators`, `ProductLinkFetcher` |
| Redirects | Followed manually, max 5, each hop re-validated and re-sanitised | `ProductLinkFetcher` |
| Response handling | HTML/XHTML content types only, 2 MiB cap, declared charset honoured, call is cancellable | `ProductLinkFetcher` |
| Tracking parameters | Percent-decoded and stripped before the first request, after every redirect, on share extraction, and on post save | `WishlistValidators.sanitizeTrackingParams`, `SharedLinkExtractor`, `WishlistRepository` |
| Share intents | `text/plain` and `image/*` only; processed once (not on recreation or Recents relaunch); text bounded; image URIs must be foreign `content://` | `ShareIntentPolicy`, `MainActivity` |
| OCR | RAM only, software bitmaps, strip tiling, recogniser always closed, bitmap recycled only after recognition has finished | `ScreenshotOcrExtractor` |
| Markdown sync | Note file names validated (single segment, no traversal); single-line fields cannot inject sections; deterministic IDs; deletion tombstones; size and count caps | `MarkdownNoteCodec`, `MarkdownSyncPlanner`, `MarkdownFolderSyncEngine` |
| Storage | No backup or device transfer, no exported providers, cleartext traffic disabled | `AndroidManifest.xml`, `data_extraction_rules.xml` |
| Database | Migrations 1→6 are plain SQL with temp-table foreign-key backup/restore executed against real SQLite in unit tests (with `PRAGMA foreign_keys = ON` and `OFF`); schema exported to `app/schemas` | `SillDocketMigrationSql`, `MigrationSqlTest` |

## Known Limitations

- When the device routes traffic through an HTTP proxy or VPN, DNS resolution and the final connection happen on the proxy, so the resolved-address and peer-address checks cannot be applied; the literal-host checks still are.
- Release artifacts built without environment signing variables are **unsigned**; configure `SILLDOCKET_RELEASE_STORE_FILE`, `SILLDOCKET_RELEASE_STORE_PASSWORD`, `SILLDOCKET_RELEASE_KEY_ALIAS`, and `SILLDOCKET_RELEASE_KEY_PASSWORD` (or Play App Signing) before distribution.
