import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import axe from "axe-core";
import { beforeEach, describe, expect, it, vi } from "vitest";
import PendingActivationsPage from "../features/staff/PendingActivationsPage";
import VenueAndTablesPage from "../features/staff/VenueAndTablesPage";
import CatalogueManagementPage from "../features/staff/CatalogueManagementPage";
import { getMockStateSnapshot, resetMockState } from "../services/mockBackend";
import * as apiClient from "../services/apiClient";
import { ApiClientError } from "../services/apiClient";

describe("Sprint 2 Phase 7 — Staff & Admin Screens (Steps 7.4, 7.5, 7.6, 7.7)", () => {
  beforeEach(() => {
    resetMockState();
    vi.restoreAllMocks();
  });

  it("Step 7.4: renders Pending Activations with masked mobile, Confirm/Reject with reason list, Expired state, and live region", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <PendingActivationsPage
        venueId="venue-1"
        venueName="Café Aroma — Indiranagar"
        pollIntervalMs={60000}
      />
    );

    await screen.findAllByText("Table 8");
    expect(screen.getAllByText("+91 •••••• 3210").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Expired").length).toBeGreaterThan(0);

    // Confirm Table 8
    const confirmButtons = screen.getAllByRole("button", { name: "Confirm Table 8" });
    await user.click(confirmButtons[0]);
    await waitFor(() => {
      expect(screen.getByRole("status")).toHaveTextContent("Table 8 confirmed and activated.");
    });
    expect(screen.getAllByText("Already handled").length).toBeGreaterThan(0);

    // Reject Table 9 with reason list
    const rejectButtons = screen.getAllByRole("button", { name: "Reject Table 9" });
    await user.click(rejectButtons[0]);
    const dialog = await screen.findByRole("dialog", { name: /Reject Table 9/i });
    await user.click(within(dialog).getByLabelText("Not present"));
    await user.click(within(dialog).getByRole("button", { name: "Confirm Reject" }));
    await waitFor(() => {
      expect(screen.getByRole("status")).toHaveTextContent("Request for Table 9 rejected.");
    });

    // Live region announcement on auto-refresh
    const snap = getMockStateSnapshot();
    snap.pendingActivations.unshift({
      sessionId: "sess-pend-new",
      venueId: "venue-1",
      resourceId: "res-t10",
      tableName: "Table 10",
      requestedAt: new Date().toISOString(),
      maskedMobile: "+91 •••••• 9988",
      status: "REQUESTED",
      version: 1
    });
    await user.click(screen.getByRole("button", { name: "Refresh" }));
    await waitFor(() => {
      expect(screen.getByRole("status")).toHaveTextContent("1 new table activation request received.");
    });

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Step 7.5: Venue and Tables supports Issue QR, Revoke with danger confirm, Re-issue, A4 print sheet, and no token in storage", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <VenueAndTablesPage
        venues={[
          { id: "venue-1", name: "Café Aroma — Indiranagar", timezone: "Asia/Kolkata", currency: "INR", status: "ACTIVE" }
        ]}
        activeVenueId="venue-1"
        onSelectVenue={() => {}}
      />
    );

    await screen.findAllByText("Table 7");
    expect(screen.getAllByText("In use").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Out of service").length).toBeGreaterThan(0);

    // Issue QR for Table 8 (currently NONE)
    const table8Row = screen.getAllByRole("row").find((r) => r.textContent?.includes("Table 8"))!;
    await user.click(within(table8Row).getByRole("button", { name: "Issue QR" }));
    const qrModal = await screen.findByRole("dialog", { name: /QR Code — Table 8/i });
    expect(within(qrModal).getByText("Scan to order")).toBeInTheDocument();
    await user.click(within(qrModal).getByRole("button", { name: "Done" }));

    // Ensure no raw QR token was leaked into localStorage or sessionStorage
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);

    // A4 print sheet download on active Table 7
    const table7Row = screen.getAllByRole("row").find((r) => r.textContent?.includes("Table 7"))!;
    await user.click(within(table7Row).getByRole("button", { name: "A4 Print Sheet" }));
    const sheetModal = await screen.findByRole("dialog", { name: /A4 QR Print Sheet — Table 7/i });
    expect(within(sheetModal).getByRole("button", { name: "Download A4 Sheet" })).toBeInTheDocument();
    await user.click(within(sheetModal).getByRole("button", { name: "Done" }));

    // Revoke QR on Table 7 with danger confirm & safe Cancel focus
    await user.click(within(table7Row).getByRole("button", { name: "Revoke" }));
    const confirmDialog = await screen.findByRole("alertdialog", { name: "Revoke QR code?" });
    expect(
      within(confirmDialog).getByText(
        "Revoking stops this code from working immediately and ends any open session."
      )
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(within(confirmDialog).getByRole("button", { name: "Cancel" })).toHaveFocus();
    });
    await user.click(within(confirmDialog).getByRole("button", { name: "Revoke" }));
    expect(await screen.findByText("QR revoked for Table 7.")).toBeInTheDocument();

    // After revocation, A4 Print Sheet is no longer offered on Table 7
    expect(within(table7Row).queryByRole("button", { name: "A4 Print Sheet" })).toBeNull();

    // Re-issue QR on Table 8 (currently ACTIVE v1 -> v2)
    const table8RowAfter = screen.getAllByRole("row").find((r) => r.textContent?.includes("Table 8"))!;
    await user.click(within(table8RowAfter).getByRole("button", { name: "Re-issue" }));
    const reissueConfirm = await screen.findByRole("dialog", { name: "Re-issue QR code?" });
    await user.click(within(reissueConfirm).getByRole("button", { name: "Re-issue" }));
    const reissuedModal = await screen.findByRole("dialog", { name: /QR Code — Table 8/i });
    await user.click(within(reissuedModal).getByRole("button", { name: "Done" }));
    expect(await screen.findByText("QR re-issued for Table 8 (v2).")).toBeInTheDocument();

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Step 7.6: Catalogue Management supports inline validation, create item, search, and quick availability toggle", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <CatalogueManagementPage venueId="venue-1" venueName="Café Aroma — Indiranagar" />
    );

    await screen.findByText("Masala Dosa");

    // Quick availability toggle
    const toggle = screen.getByRole("switch", { name: "Toggle availability for Masala Dosa" });
    expect(toggle).toHaveAttribute("aria-checked", "true");
    await user.click(toggle);
    await waitFor(() => {
      expect(toggle).toHaveAttribute("aria-checked", "false");
    });

    // Open Add Menu Item modal & trigger inline validation
    await user.click(screen.getByRole("button", { name: "+ Add Menu Item" }));
    const modal = await screen.findByRole("dialog", { name: "Add Menu Item" });
    await user.click(within(modal).getByRole("button", { name: "Create Item" }));

    expect(within(modal).getByText("Item name is required.")).toBeInTheDocument();
    expect(within(modal).getByText(/Enter a valid price in ₹/i)).toBeInTheDocument();

    // Fill valid item and save
    await user.type(within(modal).getByLabelText(/Item Name/i), "Mango Lassi");
    await user.type(within(modal).getByLabelText(/Price \(₹\)/i), "150.50");
    await user.click(within(modal).getByLabelText("Veg"));
    await user.click(within(modal).getByRole("button", { name: "Create Item" }));

    expect(await screen.findByText("Mango Lassi")).toBeInTheDocument();
    expect(screen.getByText("₹150.50")).toBeInTheDocument();

    // Search
    await user.type(screen.getByPlaceholderText(/Search by item name/i), "Mango");
    expect(screen.getByText("Mango Lassi")).toBeInTheDocument();
    expect(screen.queryByText("Filter Coffee")).toBeNull();

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Step 7.7: handles 403 permission-denied and 500 API error with traceId safely", async () => {
    vi.spyOn(apiClient, "getPendingTableActivations").mockRejectedValueOnce(
      new ApiClientError({
        status: 403,
        code: "FORBIDDEN",
        message: "You do not have permission to view pending activations.",
        traceId: "tr-perm-403"
      })
    );

    const { unmount } = render(
      <PendingActivationsPage venueId="venue-1" venueName="Café Aroma — Indiranagar" />
    );
    expect(await screen.findByText("Access denied")).toBeInTheDocument();
    unmount();

    vi.spyOn(apiClient, "getStaffCatalogue").mockRejectedValueOnce(
      new ApiClientError({
        status: 500,
        code: "INTERNAL_ERROR",
        message: "Temporary service error. Please retry.",
        traceId: "tr-api-500"
      })
    );
    render(<CatalogueManagementPage venueId="venue-1" venueName="Café Aroma — Indiranagar" />);
    expect(await screen.findByText("Temporary service error. Please retry.")).toBeInTheDocument();
    expect(screen.getByText("tr-api-500")).toBeInTheDocument();
  });
});
