# VENUE NEXUS — Sprint 2, Phase 7 Delivery

**Owner:** Yuvan Nandan  
**Scope:** Steps 7.1 – 7.7 (Customer Menu, Cart, Order Placed, Web Staff Pending Activations, Venue & Tables + QR Print Sheet, Catalogue Management, UI States & Accessibility)

## Quick Start

```powershell
cd frontend
npm.cmd install
copy .env.example .env
npm.cmd run dev
```

By default, `.env.example` enables `VITE_USE_MOCK_API=true` so all Phase 7 screens can be demonstrated and tested standalone without a live backend. To connect to a live Spring Boot / Kong backend, set:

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

- `src/features/customer/` — `CustomerPortal.tsx`, `MenuScreen.tsx`, `CartDrawer.tsx`, `OrderPlacedScreen.tsx`
- `src/features/staff/` — `StaffPortal.tsx`, `PendingActivationsPage.tsx`, `VenueAndTablesPage.tsx`, `QrPreviewModal.tsx`, `CatalogueManagementPage.tsx`
- `src/components/shared/` — `Modal.tsx`, `ConfirmDialog.tsx`, `EndSessionDialog.tsx`, `Alert.tsx`, `StatusBadge.tsx`, `EmptyState.tsx`, `LoadingSkeleton.tsx`, `AccessDeniedState.tsx`
- `src/services/` — `apiClient.ts`, `mockBackend.ts`
- `src/test/` — `customerFlow.test.tsx`, `staffScreens.test.tsx`, `setup.ts`
