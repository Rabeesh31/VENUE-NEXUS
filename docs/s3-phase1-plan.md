# Sprint 3 Phase 1 Execution Plan

**Version:** 0.1-DRAFT  
**Status:** DRAFT - baseline and stakeholder confirmations remain open  
**Date:** 17 December 2026  

## Baseline status

The user directed execution to continue without locating the Sprint 2 baseline tag. The
`sprint2-baseline` tag is absent; the current branch is `feature/p1-review-fixes`, with a
large pre-existing dirty worktree. No branch switch, commit, or push is part of this plan.
`mvn -f backend\pom.xml verify` passed on the current worktree (230 tests, 0 failures,
11 skipped); this is not a verification of `develop`. Docker is installed but its daemon is
unavailable, so empty-database migration and Compose health checks are not verified.

The Sprint 3 PRD, TRD, and Implementation Plan are present under the repository-root
`sprint 3\` directory rather than the specified `docs\source\sprint3\` path. The required
Sprint 2 tag and canonical Sprint 3 source directory are not present. Source conflicts and
the proposed handling are recorded in `docs/open-decisions.md`; no missing decision is
treated as approved.

## Execution order

| Step | Scope and deliverables | Files / owners | Dependencies and risks | Verification |
|---|---|---|---|---|
| 1.1 - Contracts | Freeze Sprint 3 API, state machines, webhook and receipt contracts, error aliases/statuses, event and audit types, permission matrix, credentials, OpenAPI and rule-freeze table. | `docs/api-contract.md`, `docs/event-contract.md`, `docs/security.md`, `docs/openapi/venue-nexus-sprint2.yaml`, `docs/sprint3-rule-freeze.md`, `docs/open-decisions.md`, `docs/contract-approval.md`; Rithik. | Must preserve the 7-field error envelope; conflicts I5, I6 and I9 remain visible; no approval may be recorded for stakeholders. | `ErrorCodeContractSyncTest`; OpenAPI lint; review endpoint/credential coverage and all examples; confirm documents remain DRAFT. |
| 1.2 - Day 8 verification | Read-only inventory of Sprint 1/2 dependencies, schema, services, infra, tests and security patterns; record differences and owner/fix location. | `docs/sprint3-day8-verification.md`; Rithik with Kavisharmitha. | No edits to another owner's migrations, identity, order/payment implementation, or app. Empty DB is unavailable while Docker is down. | Verify each row against repository files; mark PASS, DIFFERENCE, or NOT VERIFIED; leave sign-off lines unsigned. |
| 1.3 - Webhook ingress | Rust raw-body HMAC ingress, Redis claim-confirm dedupe, Kafka acknowledged publish, metrics, safe logs, Java fallback and shared fixtures. | `services/webhook-ingress`, backend webhook adapter, `testdata/webhook`, test sender script; Rithik / Monisha. | Cargo/rustc and Docker daemon are not currently available. Kong failover I9 is gated on Team Lead confirmation. No test provider secret is present. | `cargo fmt --check`, `cargo clippy -- -D warnings`, `cargo test`; Java fixture tests; live Redpanda valid/forged/replay/failure and latency drills. |
| 1.4 - Infrastructure and CI | Compose Temporal database, ingress and AI service, receipt bucket/topic initialization, logging stack, Kong limits/CSP, CI lanes/image builds, deployment notes. | `docker-compose.yml`, `infra/`, `.github/workflows/ci.yml`, `.gitleaks.toml`, `docs/deployment.md`; Rithik / PLAT. | Docker daemon unavailable; Razorpay CSP and Kong failover require verification/confirmation; Temporal init scripts do not affect existing volumes. | `docker compose config`; Kong config validation and rate-limit/CSP checks; workflow validation; gitleaks pattern tests; service health checks. |
| 1.5 - AI service | Internal rule-based FastAPI endpoints, strict schemas, token auth, redacted logs; Java allow-list gateway, feature-flag reader, timeout/circuit-breaker/fail-open tests. | `services/ai-service`, `backend/src/main/java/com/venuenexus/ai`, `backend/src/test`; Rithik. | No V015 migration is in scope; JDBC flag reader must use a named test fixture until Kavisharmitha's migration exists. No AI outbound network access. | `ruff`, `pytest`; backend targeted tests including flag-off/no-call, outage, payload-scan, and deterministic routing. |
| 1.6 - Observability and hardening | Register Sprint 3 metrics and zero-valued outbox gauge; typed configuration; dashboards/alerts; Loki scans; defensive sanitization; ArchUnit boundaries; update operational docs. | `NexusMetrics`, `NexusProperties`, `infra/prometheus`, `infra/grafana`, `scripts/loki-scan.sh`, logging/audit sanitizers, `ArchitectureTest`; Rithik. | New startup-validator rules must be listed, not implemented; thresholds and delivery channel are proposals; Loki scan requires Compose. | Targeted Maven tests; ArchUnit; Compose metrics/log checks; secret and sensitive-data scans; forbidden-word docs check. |

## Scope guard

Do not add migrations V011-V016 or JPA entities; change Keycloak mappings or the startup
validator; implement order/ticket/payment/refund/receipt/notification/ops APIs or Temporal
workflows; add client screens; or push to `main`. Existing worktree changes are not to be
discarded. Work on the current branch only until the user separately confirms branch and
integration handling.
