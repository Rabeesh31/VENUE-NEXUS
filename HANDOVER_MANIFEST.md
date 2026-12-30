# Sprint 4 Phase 3 — Backend Handover Manifest (for Rithik)

**Owner:** Steffina  
**Handover folder:** `sprint4/phase3/handover/`  
**Flyway migrations included:** **NONE** (final numbers `V021`–`V026` come from Kavisharmitha separately; `V021` RLS merges first).  
**GitHub pushed:** **NO**.

## 1. Base Commits
| Branch | Base Commit SHA | Date |
|--------|-----------------|------|
| `main` | `955987a777e710358d6accee71b79743ccf87da5` | 2026-12-22 |
| `feature/sprint3-phase3` | `94fbb22968b7b5a4529ede167f21a5c94e07996d` | 2026-12-21 |
| `feature/sprint-4-database-foundation` | `ad092522119324e9e234955987cb12fd341caa30` | 2026-12-28 |

## 2. Separate `pom.xml` Patches (apply in order as separate commits)
1. `patches/0001-bump-spring-boot-3.5.16.patch` — base: `main@955987a777e710358d6accee71b79743ccf87da5`
   - Bumps Spring Boot parent `3.3.0` → `3.5.16` and `springdoc.version` `2.5.0` → `2.8.9` only.
2. `patches/0002-add-oauth2-resource-server.patch` — applies after `0001`
   - Adds `org.springframework.boot:spring-boot-starter-oauth2-resource-server` (Boot-managed version).

## 3. Modified Existing Files (`handover/backend/`)
| File | Base Commit | Minimal Change |
|------|-------------|----------------|
| `src/main/java/com/venuenexus/security/SecurityConfig.java` | `main@955987a777` | Orders chains (`@Order(1)` public/webhooks/health, `@Order(4)` `/api/v1/**` Keycloak JWT in `release`/`demo` or local JWT in `local`/`test`, `@Order(5)` deny-all); Swagger local/test only; `demo-otp` denied in `release`/`demo`; adds `StaffContextFilter`; keeps `passwordEncoder()` |
| `src/main/java/com/venuenexus/audit/model/AuditEventType.java` | `main@955987a777` | Adds `STAY_CREATED`, `STAY_ENDED`, `AUDIT_VERIFIED` |
| `src/main/java/com/venuenexus/audit/port/AuditLogStore.java` | `main@955987a777` | Adds default `findKnownTenantIds()` |
| `src/main/java/com/venuenexus/audit/adapter/InMemoryAuditLogStore.java` | `main@955987a777` | Implements `findKnownTenantIds()` |
| `src/main/java/com/venuenexus/audit/adapter/JdbcAuditLogStore.java` | `main@955987a777` | Implements `findKnownTenantIds()` |
| `src/main/java/com/venuenexus/audit/service/AuditLogService.java` | `main@955987a777` | Adds `verify(UUID)`, `recordVerification(...)`, `knownTenantIds()`, `VerifyResult`; keeps `verifyChain(UUID)` |
| `src/main/java/com/venuenexus/common/error/ErrorCode.java` | `main@955987a777` | Adds `STAY_CODE_INVALID` (401), `STAY_LOCKED` (423), `STAY_NOT_ACTIVE` (409), `STAY_SESSION_LIMIT` (409) |
| `src/main/java/com/venuenexus/stay/repository/StayRepository.java` | `s4db@ad09252211` | Adds `@Lock(LockModeType.PESSIMISTIC_WRITE)` `findActiveForUpdate(tenantId, resourceId, status)` |
| `src/main/resources/application.yml` | `main@955987a777` | Adds `spring.security.oauth2.resourceserver.jwt.*`, `security.keycloak.audience`, `nexus.rls.enabled`, `nexus.stay.*`, `nexus.audit.verify-cron` |

### Additional manual edits required in `phase_1` / `main` during merge (not copied to avoid clobbering Sprint 3 code)
1. **`SessionSecurityConfig.java`** (`@Order(2)` and `@Order(3)`): Keep `.csrf(AbstractHttpConfigurer::disable)` (fix B-4 from DB branch) and keep `phase_1`'s `hasAnyRole("CUSTOMER_SESSION", "ORDER_VIEW")`.
2. **`SessionActivityFilter.java`**: Set `TenantContext` from session credential `tid` before `findSession`, clear in `finally`.
3. **`CustomerSession.java`**, **`CustomerSessionRepository.java`**, **`SessionService.java`**, **`SessionServiceImpl.java`**: Add `stayId`, `sessionKind` (default `GUEST_TABLE`), `createStaySession(Stay)`, and `revokeByStay(UUID, UUID)` (reference implementation in `sprint4/phase3/src/main/java/com/venuenexus/session/`).
4. **Property names**: In `phase_1`, `application.yml` uses `nexus.security.scan-context-signing-key: ${NEXUS_SCAN_CONTEXT_SIGNING_KEY:}` and `nexus.security.otp-pepper: ${OTP_PEPPER:}` — update `StayVerificationService` / `ScanContextVerifier` wiring to reuse those keys.
5. **`AuthController.java`**: Add `@Profile({"local", "test"})`.
6. **`docs/api-contract.md`**: Add the 4 stay error codes so `ErrorCodeContractSyncTest` passes.
7. **`docker-compose.sprint2.yml`**: Replace `KC_BOOTSTRAP_ADMIN_*` with `KEYCLOAK_ADMIN` / `KEYCLOAK_ADMIN_PASSWORD` for Keycloak 25.0 (B-5).
8. **CI**: Add a job running `scripts/keycloak-login-test.sh`.
9. **Observability**: Wire `infra/observability/alert-audit-chain.yml` (`audit_chain_broken > 0`).

## 4. New Files (`handover/backend/`)
### Main (`src/main/`)
- `security/StaffPermission.java` (from `feature/sprint3-phase3@94fbb22968` + `AUDIT_VERIFY_TENANT`, `AUDIT_VERIFY_PLATFORM`)
- `security/RolePermissionMatrix.java` (from `feature/sprint3-phase3@94fbb22968` + explicit audit permissions, no `EnumSet.allOf`)
- `security/KeycloakJwtAuthenticationConverter.java` (from `feature/sprint3-phase3@94fbb22968` + `hasUnknownRole`)
- `security/StaffContextFilter.java` (from `feature/sprint3-phase3@94fbb22968`, fixed `com.venuenexus.common.error.ErrorCode` import, populates & clears both context sets + `CurrentStaff`, checks `AppUserStatusPort`)
- `security/AppUserStatusPort.java`
- `security/ProfileGuard.java`
- `security/KeycloakJwtConfig.java`
- `security/rls/TenantAwareJpaTransactionManager.java`
- `security/rls/RlsConfig.java`
- `security/rls/TenantJobRunner.java`
- `identity/api/StaffMeController.java`
- `stay/config/StayProperties.java`
- `stay/service/StayCodeService.java`
- `stay/service/StayVerificationService.java`
- `stay/api/PublicStayController.java`
- `stay/api/dto/VerifyStayRequest.java`
- `stay/api/dto/VerifyStayResponse.java`
- `audit/api/AuditVerifyController.java`
- `audit/service/AuditVerifyJob.java`
- `src/main/resources/application-release.yml`

### Tests (`src/test/`)
- `security/PermissionMatrixTest.java`
- `security/RealmExportTest.java`
- `security/StaffContextFilterTest.java`
- `security/LocalLoginDisabledTest.java`
- `security/StaffMeTest.java`
- `security/rls/TenantContextPostgresTest.java` (`@Disabled` — requires Docker / PostgreSQL 16)
- `stay/StayCodeServiceTest.java`
- `stay/StayVerificationIntegrationTest.java`
- `stay/StayParallelAttemptsTest.java`
- `audit/AuditVerifyIntegrationTest.java` (includes explicit test that `PLATFORM_ADMIN` reads platform chain, `TENANT_ADMIN` cannot, and `AUDIT_VERIFIED` is recorded)
- `securityregression/RoleMatrixTest.java`
- `securityregression/TokenConfusionAndCorsTest.java`
- `securityregression/WebhookAbuseTest.java` (`@Disabled` — requires webhook controller)
- `src/test/resources/security/role-matrix.csv`

## 5. Non-`backend/` Artifacts (`handover/`)
- `infra/keycloak/realm-venue-nexus.json` (`ssoSessionMaxLifespan: 28800`, conditional TOTP browser flow, PKCE S256 clients, UTF-8 without BOM)
- `infra/observability/alert-audit-chain.yml`
- `scripts/keycloak-login-test.sh`

## 6. Team Lead Decisions & Pending Items
- **Audit verification (Team Lead #5):** No separate read-only DB role is used because the audit chain is per tenant. Verification is `@Transactional(readOnly = true)`, records `AUDIT_VERIFIED` on every call, allows platform context to read platform-chain rows, and is tested so a `TENANT_ADMIN` cannot read platform-chain rows.
- **Pending v1.3 definitions (do not guess — awaiting v1.3 zip):** `T-KC-06`, `T-HTL-12`, `T-AUD-04`, `FR-4-36`, `S4-D-13`, `S4-D-14`, `S4-D-15`, `TR-4-21`, `TR-4-22`, `TR-4-23`.
