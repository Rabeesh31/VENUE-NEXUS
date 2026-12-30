# VENUE NEXUS — Sprint 4, Phase 7 Delivery

**Owner:** Yuvan Nandan  
**Branch:** `sprint-4-phase-7`  
**Scope:** Steps 7.1 – 7.6 (Hotel Guest Portal, Reception Stays, Request & Resource Types, Staff Task Queue & SLA Board, Automation Rules, Reports & CSV, Command Centre, Settings, AI Screens, Quality & Accessibility)

## Quick Start

```powershell
cd sprint-4-phase-7
npm.cmd install
copy .env.example .env
npm.cmd run dev
```

By default, `.env.example` enables `VITE_USE_MOCK_API=true` so all Phase 7 screens can be demonstrated and tested standalone without a live backend. Demo room stay code for **Room 204**: `483920`.

To connect to a live Spring Boot / Kong backend, set:

```env
VITE_API_BASE_URL=http://localhost:8080
VITE_USE_MOCK_API=false
```

## Verification Scripts

```powershell
npm.cmd run typecheck
npm.cmd test
npm.cmd run build
```

## Structure

- `src/features/hotel/` — `HotelGuestPortal.tsx` (Task 7.1)
- `src/features/staff/` — `StaysPage.tsx`, `RequestTypesPage.tsx`, `ResourceTypesPage.tsx` (Task 7.2); `TaskQueuePage.tsx`, `SlaBoardPage.tsx` (Task 7.3); `AutomationPage.tsx`, `ReportsPage.tsx`, `CommandCentrePage.tsx`, `LocationSettingsPage.tsx` (Task 7.4); `AiSettingsPage.tsx` (Task 7.5); plus all preserved Sprint 2 & Sprint 3 staff screens
- `src/features/ai/` — `AiAssistantSheet.tsx`, `SuggestedForYouSlot.tsx` (Task 7.5)
- `src/features/customer/` — Preserved Sprint 2 & 3 restaurant customer portal integrated with Sprint 4 AI slots
- `src/components/shared/` — Shared accessible UI components (`StatusBadge`, `Modal`, `ConfirmDialog`, `Alert`, `EmptyState`, `LoadingSkeleton`, `AccessDeniedState`, `EndSessionDialog`)
- `src/services/` — `apiClient.ts`, `mockBackend.ts`, `mockSprint3.ts`, `mockSprint4.ts`
- `src/test/` — `sprint4Phase7.test.tsx`, `sprint3Phase7.test.tsx`, `sprint3Phase7_4_5.test.tsx`, `customerFlow.test.tsx`, `staffScreens.test.tsx`

## External Service Dependencies (Live Mode)

When running with `VITE_USE_MOCK_API=false`, the following backend / infrastructure services are required:
- Spring Boot backend serving `/api/v1/**` (with Sprint 4 migrations `V018–V023` & RLS)
- Keycloak OIDC (`venue-nexus` realm with TOTP MFA for privileged roles)
- Python / FastAPI `ai-service` (rule-based recommendations & menu/services assistant; flags default OFF)
- Redpanda (domain events for automation & reports) and MinIO (receipts / QR sheets / exports)
