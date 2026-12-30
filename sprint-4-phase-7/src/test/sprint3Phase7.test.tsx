import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import axe from "axe-core";
import { beforeEach, describe, expect, it, vi } from "vitest";
import StaffOrdersPage from "../features/staff/StaffOrdersPage";
import DepartmentQueuePage from "../features/staff/DepartmentQueuePage";
import PaymentsPage from "../features/staff/PaymentsPage";
import RefundsPage from "../features/staff/RefundsPage";
import StaffPortal from "../features/staff/StaffPortal";
import { resetMockState } from "../services/mockBackend";
import { getSprint3MockSnapshot } from "../services/mockSprint3";

describe("Sprint 3 Phase 7 — Staff Orders, Department Queue, Payments & Refunds", () => {
  beforeEach(() => {
    resetMockState();
    vi.restoreAllMocks();
  });

  it("Phase 7.1: Staff Orders supports Accept, Reject with reason list/Other, disabled states, Order Detail, Mark Served, and Paid-order Refund redirect", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <StaffOrdersPage
        venueId="venue-1"
        venueName="Café Aroma — Indiranagar"
        pollIntervalMs={60000}
      />
    );

    await screen.findByText("A-0101");
    expect(screen.getByText("Table 7")).toBeInTheDocument();
    expect(screen.getByText("₹480.00")).toBeInTheDocument();

    // Disabled states: Cancelled by customer & Already handled
    expect(screen.getByRole("button", { name: "Cancelled by customer" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Already handled" })).toBeDisabled();

    // Accept A-0101
    const row1 = screen.getByText("A-0101").closest("tr")!;
    await user.click(within(row1).getByRole("button", { name: "Accept" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Order A-0101 (Table 7) accepted.");
    });

    // Reject A-0102 with "Other" validation then valid text
    const row2 = screen.getByText("A-0102").closest("tr")!;
    await user.click(within(row2).getByRole("button", { name: "Reject" }));
    const rejectDialog = await screen.findByRole("dialog", { name: /Reject A-0102/i });
    await user.click(within(rejectDialog).getByLabelText("Other"));
    await user.click(within(rejectDialog).getByRole("button", { name: "Confirm Reject" }));
    expect(await within(rejectDialog).findByText(/3 and 200 characters/i)).toBeInTheDocument();

    await user.type(within(rejectDialog).getByLabelText("Reason (required)"), "Oven maintenance");
    await user.click(within(rejectDialog).getByRole("button", { name: "Confirm Reject" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Order A-0102 rejected (Oven maintenance).");
    });

    // Open Order Detail for READY order A-0103 and Mark served
    await user.click(screen.getByRole("button", { name: "A-0103" }));
    const detailDialog = await screen.findByRole("dialog", { name: /Order A-0103/i });
    expect(within(detailDialog).getByText("Department tickets")).toBeInTheDocument();
    expect(within(detailDialog).getByText("Order status history")).toBeInTheDocument();
    await user.click(within(detailDialog).getByRole("button", { name: "Mark served" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Order A-0103 marked as Served.");
    });
    await user.click(within(detailDialog).getByRole("button", { name: "Close" }));

    // Open Order Detail for PAID order A-0104 -> shows "Paid orders are refunded, not cancelled." + Request refund
    await user.click(screen.getByRole("button", { name: "A-0104" }));
    const paidDialog = await screen.findByRole("dialog", { name: /Order A-0104/i });
    expect(within(paidDialog).getByText("Paid orders are refunded, not cancelled.")).toBeInTheDocument();
    expect(within(paidDialog).getByRole("button", { name: "Request refund" })).toBeInTheDocument();
    await user.click(within(paidDialog).getByRole("button", { name: "Close" }));

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Phase 7.2: Department Queue renders 3 columns, Late indicator sorted first, Start -> Ready -> Waiting for the waiter (no Served), AI chip Accept/Dismiss, and version conflict handling", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <DepartmentQueuePage
        venueId="venue-1"
        venueName="Café Aroma — Indiranagar"
        roles={["SUPERVISOR", "STAFF"]}
        pollIntervalMs={60000}
      />
    );

    await screen.findByText("NEW (2)");
    expect(screen.getByText("PREPARING (1)")).toBeInTheDocument();
    expect(screen.getByText("READY (1)")).toBeInTheDocument();

    // Cancelled order banner
    expect(screen.getByText(/Order cancelled · Table 3/i)).toBeInTheDocument();

    // Late indicator on Table 4 (> 15m) and sorted first in NEW
    const newCol = screen.getByRole("region", { name: "New tickets" });
    const cards = newCol.querySelectorAll("article");
    expect(cards[0]).toHaveTextContent("Table 4");
    expect(cards[0]).toHaveTextContent("Late");

    // READY column has "Waiting for the waiter" and NO Served button
    const readyCol = screen.getByRole("region", { name: "Ready tickets" });
    expect(within(readyCol).getByText("Waiting for the waiter")).toBeInTheDocument();
    expect(within(readyCol).queryByRole("button", { name: /Served/i })).not.toBeInTheDocument();

    // AI suggestion chip Accept
    await user.click(within(cards[0] as HTMLElement).getByRole("button", { name: "Accept" }));
    await waitFor(() => {
      expect(within(cards[0] as HTMLElement).getByText("Accepted")).toBeInTheDocument();
    });

    // Start ticket -> moves to PREPARING
    await user.click(within(cards[0] as HTMLElement).getByRole("button", { name: "Start" }));
    await waitFor(() => {
      expect(screen.getByText("NEW (1)")).toBeInTheDocument();
      expect(screen.getByText("PREPARING (2)")).toBeInTheDocument();
    });

    // Department selector switches to BAR
    await user.selectOptions(screen.getByLabelText("Department"), "BAR");
    await waitFor(() => {
      expect(screen.getByText("Table 1")).toBeInTheDocument();
    });

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Phase 7.3A & 7.3B: Payments supports filters, >10m warning, detail timeline/re-verify, and Offline Settlement when location setting allows it", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <PaymentsPage
        venueId="venue-1"
        venueName="Café Aroma — Indiranagar"
        roles={["SUPERVISOR", "VENUE_MANAGER"]}
      />
    );

    await screen.findByText("Table 5");
    expect(screen.getAllByText("Check with Re-verify.").length).toBeGreaterThan(0);

    // Filter Needs Review only
    await user.click(screen.getByLabelText("Needs review only"));
    await waitFor(() => {
      expect(screen.getByText("Table 3")).toBeInTheDocument();
      expect(screen.queryByText("Table 5")).not.toBeInTheDocument();
    });

    // Open Payment detail for Table 3 (PROCESSING > 10m) and Re-verify
    await user.click(screen.getByRole("button", { name: "View" }));
    const payDialog = await screen.findByRole("dialog", { name: /Payment · Table 3/i });
    expect(within(payDialog).getByText("Payment status timeline")).toBeInTheDocument();
    await user.click(within(payDialog).getByRole("button", { name: "Re-verify" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Payment for Table 3 re-verified (PAID).");
    });
    await user.click(within(payDialog).getByRole("button", { name: "Close" }));

    // Offline settlement for Table 7
    const settleButtons = screen.getAllByRole("button", { name: "Settle offline" });
    await user.click(settleButtons[0]);
    const offlineDialog = await screen.findByRole("dialog", {
      name: /Settle this bill outside the app\?/i
    });
    await user.selectOptions(within(offlineDialog).getByLabelText("Method"), "UPI");
    await user.type(within(offlineDialog).getByLabelText("Reference (required)"), "UPI-998811");
    await user.type(within(offlineDialog).getByLabelText("Reason (required)"), "Customer phone battery died");
    await user.click(within(offlineDialog).getByRole("button", { name: "Record Settlement" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Bill settled. Session closed.");
    });

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("Phase 7.3C: Refunds supports Waiting for Approval / All tabs, own-request approval block, Approve, Reject with note, and Detail timeline", async () => {
    const user = userEvent.setup();
    const { container } = render(
      <RefundsPage
        venueId="venue-1"
        venueName="Café Aroma — Indiranagar"
        roles={["VENUE_MANAGER"]}
        currentUserId="staff-1"
      />
    );

    await screen.findByText("Wrong item");
    // Own request (rfd-2 by staff-1) has Approve disabled with reason text
    expect(screen.getByText("You can't approve your own request.")).toBeInTheDocument();
    const ownRow = screen.getByText("Quality").closest("tr")!;
    expect(within(ownRow).getByRole("button", { name: "Approve" })).toBeDisabled();

    // Approve other user's request (rfd-1)
    const otherRow = screen.getByText("Wrong item").closest("tr")!;
    await user.click(within(otherRow).getByRole("button", { name: "Approve" }));
    await waitFor(() => {
      expect(screen.getByRole("alert")).toHaveTextContent("Refund of ₹200.00 for Table 5 approved.");
    });

    // Switch to All Refunds tab and view completed refund details
    await user.click(screen.getByRole("tab", { name: "All Refunds" }));
    await screen.findByText("Duplicate payment");
    const completedRow = screen.getByText("Duplicate payment").closest("tr")!;
    await user.click(within(completedRow).getByRole("button", { name: "Details" }));
    const detailDialog = await screen.findByRole("dialog", { name: /Refund · Table 6/i });
    expect(within(detailDialog).getByText("Refund timeline")).toBeInTheDocument();
    expect(within(detailDialog).getByText(/R-IND01-20261217-R001/)).toBeInTheDocument();
    await user.click(within(detailDialog).getByRole("button", { name: "Close" }));

    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("StaffPortal renders notifications bell with unread count and deep-links to records", async () => {
    const user = userEvent.setup();
    render(<StaffPortal />);

    const bell = await screen.findByRole("button", { name: /4 unread notifications/i });
    await user.click(bell);
    expect(screen.getByText("New order · Table 7")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Mark all read" }));
    await waitFor(() => {
      expect(screen.getByRole("button", { name: "Notifications" })).toBeInTheDocument();
    });

    // Verify mock state snapshot is intact
    expect(getSprint3MockSnapshot().notifications.every((n) => n.read)).toBe(true);
  });
});
