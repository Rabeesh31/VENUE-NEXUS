# Security Exceptions Register

Active, time-bounded security scanner exceptions approved for `VENUE-NEXUS`. Every exception must be narrowly scoped, backed by evidence, and reviewed before expiry.

## Active Exceptions

### EXC-2026-001 — `CVE-2026-142242` / `GHSA-j78m-9g88-c867`

| Field | Value |
|---|---|
| **Status** | **Approved by Team Lead** |
| **Advisory IDs** | `CVE-2026-142242` / `GHSA-j78m-9g88-c867` |
| **Severity** | `HIGH` (Trivy status: `affected`) |
| **Affected Dependency** | `io.jsonwebtoken:jjwt-impl:0.12.6` (declared in `backend/pom.xml`) |
| **Scanner Rule** | `.trivyignore.yaml` — scoped strictly to `backend/pom.xml` and `pkg:maven/io.jsonwebtoken/jjwt-impl@0.12.6` |
| **Approval Date** | `2026-12-31` |
| **Expiry Date** | `2027-01-14` (exactly 14 days from approval date; Trivy automatically re-fails after expiry) |
| **Approver** | `[Team Lead Name — to be recorded]` |
| **Owner** | Sprint 4 Phase 5 owner / Backend Security |
| **Upstream Fix** | None released yet. Latest on Maven Central is `0.13.0` (still affected). Tracking PR: https://github.com/jwtk/jjwt/pull/1093 |

#### Vulnerability Summary
JJWT `DefaultJwtParser` through `0.13.0` lacks decompression bounds checks when decrypting/decompressing JSON Web Encryption (JWE) payloads (`DEF`/`GZIP`), allowing memory exhaustion (DoS).

#### Justification & Evidence
1. **No upstream patch available:** Both `0.12.7` and `0.13.0` remain affected; `0.13.1` is not released on Maven Central or GitHub releases. Upgrading JJWT today does not remediate the finding.
2. **Specified JWE-related patterns not found:** Searching all `199` files under `backend/src` for `decryptWith|Jwts.ENC|Jwts.KEY|\.zip(` returned zero matches (`git grep` exit code `1`). This pattern search does not exhaustively prove no other JWE or compression code path could exist.
3. **Signed JWS only:** `StaffJwtService.parseAndValidate()` calls `Jwts.parser().verifyWith(secretKey)...parseSignedClaims(jwtString)` only, pinning HS256 signing and never calling `parseEncryptedClaims()` or registering decryption keys.
4. **Automated rejection test:** `StaffJwtServiceTest.testEncryptedJweToken_ThrowsAuthTokenInvalid()` constructs a valid 5-part compressed (`DEF`) JWE (`dir` + `A256GCM`) and verifies `StaffJwtService.parseAndValidate()` rejects it with `ErrorCode.AUTH_TOKEN_INVALID` (`Tests run: 10, Failures: 0, Errors: 0, Skipped: 0`).
5. **No other vulnerabilities suppressed:** Embedded Tomcat `CVE-2026-118028` (`CRITICAL`) was remediated separately by upgrading `<tomcat.version>` to `11.0.30` in `backend/pom.xml` and verified cleared in CI run `52790653543`.

#### Weekly Monitoring Plan
- **Check cadence:** Every week during the 14-day window (**Week 1: `2027-01-07`**, **Week 2 / expiry review: `2027-01-14`**).
- **What to check:**
  1. New releases on https://github.com/jwtk/jjwt/releases and Maven Central for `io.jsonwebtoken:jjwt-impl`.
  2. Status of upstream PR https://github.com/jwtk/jjwt/pull/1093.
  3. Confirm no PR introduces `decryptWith`, `Jwts.ENC`, `Jwts.KEY`, or `.zip(` in `backend/src`.
- **Exit / remediation criteria:**
  - As soon as a patched JJWT version is released and verified, upgrade `jjwt.version` in `backend/pom.xml`, remove `EXC-2026-001` from `.trivyignore.yaml` and `.github/workflows/ci.yml` (`trivyignores`), and re-run Trivy.
  - If no patched version is released by `2027-01-14`, escalate to the Team Lead to either (a) migrate to Spring Security `spring-security-oauth2-jose` (`NimbusJwtEncoder`/`NimbusJwtDecoder`) or (b) formally renew this time-bounded exception with a new justification and expiry date.
