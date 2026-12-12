# Phase 3 and Phase 4 integration assessment

## Inputs inspected

- Base commit: `d5f3c569314dc2f49014fac4584d155c6292e2bd` (`develop`).
- Preserved attempt: `stash@{0}`. Its complete staged, unstaged, and untracked path inventory is in `phase3-phase4-stash-file-report.txt`.
- Candidate source: `VENUE-NEXUS-source/VENUE-NEXUS-INTEGRATED` (enumerated with `rg --files`; source directory was not modified).
- Original backend: 199 files under `backend/src`; candidate contains 152 source/test/resource files. A path comparison finds 45 overlapping paths, 107 candidate-only paths, and 154 original-only paths.

## Findings

1. The stash is a broad backend replacement: 282 paths differ in its index snapshot, with 6,252 insertions and 14,218 deletions. The saved unstaged delta has 11 paths (947 insertions, 35 deletions); its untracked snapshot has 10 audit adapter/service files. There is no need to apply this stash to recover the original files.
2. The candidate `pom.xml` declares Java 25 and compiler release 24. The existing team backend declares Java 21. Keep the existing Java 21 compiler settings and merge only dependency/plugin changes proven necessary by compiling the selected code.
3. The candidate changes `V4__platform_foundation.sql` and supplies `V005__qr_credential.sql`, while the original migration chain has `V5__least_privilege_roles.sql`. Both represent Flyway version 5. Retain the existing V1–V5 history; derive additive migrations after V5 only after reviewing schema prerequisites and data compatibility. Do not rename or edit already released migrations.
4. Candidate and original paths overlap in session, resource/QR, venue, configuration, and application properties. The candidate also omits 154 original paths. Those omissions cover established modules and tests, so copying the candidate tree or applying the stash wholesale would be destructive.
5. The candidate report's claimed isolated-package test result does not validate this Java 21 backend or its existing Flyway V5 migration.
6. `HeaderRequestContextResolver` trusts `X-Tenant-Id`, `X-Actor-Id`, `X-Actor-Role`, `X-Venue-Ids`, and `X-Session-Id` directly when request attributes are absent. A repository search found no candidate filter that populates those attributes from verified credentials. The staff/customer controllers call this resolver, while the existing backend derives staff scope from `StaffJwtFilter`, `CurrentStaff`, and `ScopeContext`. Bringing the candidate controllers and resolver in unchanged would permit caller-controlled tenant/role/session context and break the existing security contract.

## Safe implementation sequence

1. Establish a Java 21 Maven build on the original backend and record the baseline (completed in this workspace; see validation below).
2. Select Phase 3 session and Phase 4 catalogue/cart/order capabilities by behavior and API contract, not by snapshot path. Compare each candidate class against the corresponding original class and preserve original APIs, auth context, audit calls, QR/resource model, venue model, and tests.
3. Add only non-overlapping domain/service/controller files that compile against the existing security and persistence contracts. For overlapping classes, port small behavior changes into the existing implementation and retain old methods/constructors where API compatibility requires them.
4. Replace the candidate header resolver with adapters backed by authenticated `CurrentStaff`/`ScopeContext` for staff requests and a verified customer session credential for customer requests. Add authorization tests proving spoofed tenant, role, venue, and session headers cannot change scope.
5. Retain V1–V5 and add reviewed forward-only migrations beginning at V6. Check all foreign keys and table/column references against the actual V1–V5 schema before applying migrations to a disposable database.
6. Add tests alongside each slice, run the complete Maven verification, inspect the final name-status diff for deletions, then commit on `feature/phase3-phase4-integration` for review.

## Validation performed

- Runtime: Eclipse Temurin Java `21.0.13.1`.
- Maven: cached Apache Maven `3.9.6`.
- `mvn -f backend/pom.xml clean verify`: clean phase failed because Maven could not delete the existing `backend/target/classes/com/venuenexus/audit/adapter` directory, which is marked as a reparse point. No source files were removed by this failure.
- `mvn -f backend/pom.xml verify`: **BUILD SUCCESS**. Maven recompiled 145 main sources and 41 test sources; Surefire reported 212 tests, 0 failures, 0 errors, 11 skipped. Testcontainers integration tests were skipped because Docker was unavailable.
- These results validate the recovered baseline only. No Phase 3/4 implementation was applied or validated yet.
- The Maven wrapper script's PowerShell bootstrap fails with `Cannot index into a null array` in this environment. Running the cached Maven 3.9.6 binary directly with `HOME` set to the user profile worked. The full `clean` phase remains blocked by the protected/reparse-point target directory noted above.

## Incremental implementation status

- Added a verified request context adapter. Staff tenant, actor, role, and hierarchy scope come from the existing `CurrentStaff` and `ScopeContext`, and mismatches fail closed. Customer context is derived from an active persisted session or the existing QR validation service; ordinary tenant/role/venue/session headers are not treated as proof.
- Added customer-route authentication and additive session/OTP persistence models. The session ID is looked up in the database and must be `ACTIVE`, unexpired, and not ended. The credential currently uses the session UUID in `X-Session-Id`; a signed/opaque external credential issuance flow is not implemented.
- Added staff catalogue CRUD using the original `LocationRepository`, `DepartmentRepository`, `ScopeEnforcer`, `PageParams`, and `PageResponse`. Mutations require tenant admin, venue manager, or supervisor authority; venue/department lookups are tenant-scoped.
- Added additive migrations V6–V8; original V1–V5 are unchanged. V6–V7 support OTP/session persistence, but no OTP delivery/verification or session lifecycle service is included yet. V8 creates the menu catalogue.
- Not yet integrated: customer menu API, session lifecycle endpoints/service, server-side cart, order placement, session billing, and associated migrations/tests. The preserved source exposes their contracts, but they must be adapted and tested against this backend's entities and ports before this branch is a complete Phase 3/4 integration.

## Validation performed

- Java: Eclipse Temurin `21.0.13.1`; compiler ran with `release 21`.
- Maven: cached Apache Maven `3.9.6`; wrapper still fails in PowerShell with `Cannot index into a null array`.
- Focused context/auth tests: **25 passed, 0 failed, 0 errors, 0 skipped**, including all 5 architecture rules and the persisted-session/spoofed-header test.
- Full `mvn verify`: **BUILD SUCCESS**, Surefire **231 tests, 0 failures, 0 errors, 11 skipped**. Docker-backed PostgreSQL tests were skipped because Docker is unavailable.
- `mvn clean verify` remains blocked: Maven cannot delete the pre-existing `backend/target/classes/com/venuenexus/audit/adapter` reparse point. Plain `verify` compiled and packaged the code successfully.
- Migration execution against PostgreSQL has not been validated because Docker/PostgreSQL is unavailable. No commit, push, or PR has been created. The implementation remains an incomplete, validated foundation slice and is not ready to represent the requested full integration.
