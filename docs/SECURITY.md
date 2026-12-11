# Security and isolation

RB00 has no network permission, services, receivers, exported IPC endpoints, hooks, storage permission, or account credentials. The exported launcher activity ignores incoming extras. It queries only official Instagram package metadata and reports presence, not compatibility or login status. All actions are unavailable at this milestone.

Later milestones must verify callers and account identity, scope hooks to official Instagram, fail closed for unverified app versions, and preserve native authorization and expiration semantics. No extraction or retention of restricted media. The optional bridge must not modify InstaDMX Go, database schema or synchronization engines. Its versioned adapter must have a graceful absent-module fallback.

RB02 adds only user-requested public package metadata and read-only installed APK hashing, with exact version/signer/base-and-split evidence and fixed package-scoped resolver probes. Reports are transient and copied only on explicit request. Candidate names and matching handlers are not compatibility approval, publisher verification, account binding or navigation authorization. No additional permissions, hook, IPC or private data access is introduced.
