# RavenBridge roadmap

| ID | Scope | Status |
|---|---|---|
| RB00 | Independent Android app, package visibility diagnostics and hosted CI | Merged via PR #1; hosted PR CI passed; device pending |
| RB00-HF01 | Hosted SDK tool discovery and explicit required-CI policy | Merged via PR #1; hosted PR CI passed |
| RB00-HF02 | API 26/27 navigation-bar theme compatibility | Merged via PR #1; hosted PR CI passed |
| RB01 | Vector 2.2+ / libxposed API 102 | Merged via PR #2; hosted PR CI passed; device pending |
| RB02 | Version-qualified Instagram navigation discovery | Merged via PR #2; hosted PR CI passed; actual target discovery/device evidence pending |
| RB03 | Authenticated, versioned IPC | Client enrollment and call-only protocol implemented; hosted CI run 49403674439 passed; device acceptance pending |
| RB04 | Open exact private and group chats | Exact IG459 route, explicit approvals and account-match guard implemented; hosted CI run 49403674439 passed; device acceptance pending |
| RB05 | Account matching and multi-account support | Session-bound confirmation and bounded manual account switching implemented; hosted CI run 49403674439 passed; device acceptance pending |
| RB05-HF01 | Fix hosted Lint crash on digit-prefixed DEX names | Exact declared-member enumeration implemented; hosted CI passed; device acceptance pending |
| RB06 | Navigate to specific messages | Protocol 3 and native scroll request implemented; hosted CI run 49391808577 passed; device acceptance pending |
| RB07 | Authorized native temporary-media viewer | User-controlled native handoff implemented; direct viewer invocation unverified/disabled; hosted CI run 49403674439 passed; device acceptance pending |
| RB08 | Native authorized replay and composer | User-controlled native replay/item and composer/thread handoffs implemented; direct replay/composer invocation disabled/unverified; hosted CI run 49403674439 passed; device acceptance pending |
| RB09 | Return navigation and state reconciliation | Protocol 6 local request receipts and trusted-client public launcher return implemented; hosted/device pending; exact screen restoration and native outcomes unverified |
| RB10 | Material 3 configuration and diagnostics | Material3 day/night configuration, grouped controls, and privacy-bounded local diagnostics implemented; hosted build, visual and device acceptance pending |
| RB11 | Minimal fork-owned InstaDMX adapter | Planned |
| RB12 | Upstream compatibility and regressions | Planned |
| RB13 | Physical device qualification and independent signed releases | Planned |

No milestone status implies a successful hosted build or device acceptance. RB01 onward must use the independently qualified source and native Devtool lifecycle. No local Gradle on Termux.
