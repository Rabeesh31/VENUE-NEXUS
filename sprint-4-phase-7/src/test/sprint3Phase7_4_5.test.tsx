import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import axe from "axe-core";
import { beforeEach, describe, expect, it, vi } from "vitest";
import LiveOperationsPage from "../features/staff/LiveOperationsPage";
import RecoveryPanelPage from "../features/staff/RecoveryPanelPage";
import LocationSettingsPage from "../features/staff/LocationSettingsPage";
import StaffDepartmentsPage from "../features/staff/StaffDepartmentsPage";
import AiSettingsPage from "../features/staff/AiSettingsPage";
import CatalogueManagementPage from "../features/staff/CatalogueManagementPage";
import { resetMockState } from "../services/mockBackend";
import { getSprint3MockSnapshot } from "../services/mockSprint3";

describe("Sprint 3 Phase 7.4 & 7.5 — Recovery, Live Ops, Settings, AI & Stock", () => {
  beforeEach(() => {
    resetMockState();
    vi.restoreAllMocks();
  });

  it("Phase 7.4 Live Operations Dashboard renders all 11 tiles, venue selector, Updated indicator, and navigates on click", async () => {
    const user = userEvent.setup();
    const onNavigateTab = vi.fn();
    const onSelectVenue = vi.fn();
    const { container } = render(
      <LiveOperationsPage
        venues={[
          { id: "venue-1", name: "Café Aroma — Indiranagar", timezone: "Asia/Kolkata", currency: "INR", status: "ACTIVE" },
          { id: "venue-2", name: "Café Aroma — Koramangala", timezone: "Asia/Kolkata", currency: "INR", status: "ACTIVE" }
        ]}
        activeVenueId="venue-1"
        onSelectVenue={onSelectVenue}
        onNavigateTab={onNavigateTab}
        pollIntervalMs={60000}
      />
    );

    await screen.findByText("Open Tables");
    const expectedTiles = [
      "Open Tables",
      "Pending Confirmations",
      "Orders Waiting",
      "Preparing",
      "Ready",
      "Late Tickets",
      "Unpaid Total",
      "Paid Today",
      "Failed Payments Today",
      "Refunds Waiting for Approval",
      "Needs Review"
    ];
    for (const label of expectedTiles) {
      expect(screen.getByText(label)).toBeInTheDocument();
    }
    expect(screen.getByText(/Updated \d+ s ago/i)).toBeInTheDocument();

    // Click Needs Review tile -> navigates to recovery
    await user.click(screen.getByText("Needs Review"));
    expect(onNavigateTab).toHaveBeenCalledWith("recovery");

    // Venue selector
    await user.selectOptions(screen.getByLabelText("Venue"), "venue-2");
    expect(onSelectVenue).toHaveBeenCalledWith("venue-2");

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Phase 7.4 Supervisor Recovery Panel shows Needs Attention, Run Reconciliation, Close Table with reason, and Audit History", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <RecoveryPanelPage
        venueId="venue-1"
        venueName="Café Aroma — Indiranagar"
        roles={["SUPERVISOR"]}
      />
    );

    await screen.findByText(/Payment needs review · Table 3/i);
    expect(screen.getByText(/Last reconciliation run:/i)).toBeInTheDocument();

    // Run reconciliation
    await user.click(screen.getByRole("button", { name: "Run reconciliation" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent(/Reconciliation finished: OK/i);
    });

    // Close table with mandatory reason
    const closeButtons = screen.getAllByRole("button", { name: "Close table" });
    await user.click(closeButtons[0]);
    const dialog = await screen.findByRole("alertdialog", { name: "Close table" });
    expect(
      within(dialog).getByText("Closing the table ends the session. Unpaid orders stay on the bill for staff.")
    ).toBeInTheDocument();

    await user.click(within(dialog).getByRole("button", { name: "Confirm Close table" }));
    expect(await within(dialog).findByText(/at least 3 characters/i)).toBeInTheDocument();

    await user.type(within(dialog).getByLabelText(/Reason/i), "Guest settled at counter");
    await user.click(within(dialog).getByRole("button", { name: "Confirm Close table" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Done. This was recorded.");
    });

    // Appears in audit history
    expect(screen.getByText("Reason: Guest settled at counter")).toBeInTheDocument();

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Phase 7.5 Location Settings validates 0-90 refund window, shows read-only Payment mode, and saves", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <LocationSettingsPage
        venueId="venue-2"
        venueName="Café Aroma — Koramangala"
        roles={["VENUE_MANAGER"]}
      />
    );

    const offlineCheckbox = await screen.findByLabelText("Offline settlement");
    expect(offlineCheckbox).not.toBeChecked();
    expect(screen.getByLabelText("Payment mode")).toHaveAttribute("readonly");

    // Invalid refund window > 90
    const windowInput = screen.getByLabelText(/Refund window/i);
    await user.clear(windowInput);
    await user.type(windowInput, "120");
    await user.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("Enter a number from 0 to 90.")).toBeInTheDocument();

    // Valid save
    await user.clear(windowInput);
    await user.type(windowInput, "14");
    await user.click(offlineCheckbox);
    await user.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Settings saved.");
    });
    expect(getSprint3MockSnapshot().locationSettings["venue-2"].refundWindowDays).toBe(14);
    expect(getSprint3MockSnapshot().locationSettings["venue-2"].offlineSettlementEnabled).toBe(true);

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Phase 7.5 Staff Department Assignment toggles Kitchen/Bar/Dessert and persists", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <StaffDepartmentsPage
        venueId="venue-1"
        venueName="Café Aroma — Indiranagar"
        roles={["VENUE_MANAGER"]}
      />
    );

    await screen.findByText("Vikram Patel");
    const vikramRow = screen.getByText("Vikram Patel").closest("tr")!;
    await user.click(within(vikramRow).getByLabelText("Kitchen"));
    await user.click(within(vikramRow).getByLabelText("Bar"));
    await user.click(within(vikramRow).getByRole("button", { name: "Save" }));

    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Departments saved for Vikram Patel.");
    });
    const vikram = getSprint3MockSnapshot().staffMembers.find((m) => m.id === "staff-3")!;
    expect(vikram.departments).toEqual(["KITCHEN", "BAR"]);

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Phase 7.5 AI Settings enforces AI_ADMIN, defaults OFF, confirms before enabling, and records changedBy", async () => {
    const user = userEvent.setup();

    // Non-AI_ADMIN sees access denied
    const { unmount } = render(<AiSettingsPage roles={["VENUE_MANAGER", "STAFF"]} />);
    expect(screen.getByText(/AI_ADMIN permission/i)).toBeInTheDocument();
    unmount();

    // TENANT_ADMIN sees switches defaulting to OFF
    const { container } = render(<AiSettingsPage roles={["TENANT_ADMIN"]} />);
    const routingSwitch = await screen.findByLabelText(
      "Order routing suggestions for Café Aroma — Indiranagar"
    );
    expect(routingSwitch).not.toBeChecked();

    await user.click(routingSwitch);
    const confirmModal = await screen.findByRole("dialog", {
      name: /Turn on Order routing suggestions for Café Aroma — Indiranagar\?/i
    });
    expect(
      within(confirmModal).getByText(/Suggestions are advisory and use only menu and order items/i)
    ).toBeInTheDocument();
    await user.click(within(confirmModal).getByRole("button", { name: "Turn on" }));

    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent(/changed by Yuvan Nandan/i);
    });
    expect(routingSwitch).toBeChecked();

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Optional Stock field in Catalogue displays Sold out at 0 and Leave empty for unlimited helper", async () => {
    const user = userEvent.setup();
    render(
      <CatalogueManagementPage
        venueId="venue-1"
        venueName="Café Aroma — Indiranagar"
      />
    );

    await screen.findByText("Sold out");
    expect(screen.getByText("15 left")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "+ Add Menu Item" }));
    expect(screen.getByText("Leave empty for unlimited.")).toBeInTheDocument();
    expect(screen.getByLabelText("Stock count (optional)")).toBeInTheDocument();
  });
});
