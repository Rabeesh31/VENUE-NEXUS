import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import axe from "axe-core";
import { beforeEach, describe, expect, it, vi } from "vitest";
import CustomerPortal from "../features/customer/CustomerPortal";
import { getMockStateSnapshot, resetMockState } from "../services/mockBackend";
import * as apiClient from "../services/apiClient";

describe("Sprint 2 Phase 7 — Customer Flow (Steps 7.1, 7.2, 7.3, 7.7)", () => {
  beforeEach(() => {
    resetMockState();
    vi.restoreAllMocks();
  });

  it("renders Menu Screen with header, End Session, cart count, sticky categories, tags, unavailable item, and Suggested for you slot", async () => {
    const { container } = render(<CustomerPortal />);

    expect(await screen.findByText("Masala Dosa")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "End Session" })).toBeInTheDocument();
    expect(screen.getByTestId("header-cart-count")).toHaveTextContent("0");
    // Sprint 4 UI/UX 5.1: Suggested for you slot is hidden when ai.recommendations flag is OFF
    expect(screen.queryByTestId("suggested-for-you-slot")).not.toBeInTheDocument();

    // Unavailable item disabled with explicit text
    expect(screen.getByText("Ragi Mudde & Saaru")).toBeInTheDocument();
    const unavailBtn = screen.getByRole("button", { name: "Currently unavailable" });
    expect(unavailBtn).toBeDisabled();

    // Sticky category chips & keyboard navigation
    const toolbar = screen.getByRole("toolbar", { name: "Menu categories" });
    const firstChip = within(toolbar).getByRole("button", { name: "All items" });
    firstChip.focus();
    const user = userEvent.setup();
    await user.keyboard("{ArrowRight}");
    expect(within(toolbar).getByRole("button", { name: "South Indian" })).toHaveAttribute(
      "aria-pressed",
      "true"
    );

    // Accessibility check
    const results = await axe.run(container);
    expect(results.violations).toEqual([]);
  });

  it("supports menu search and empty state with Clear search", async () => {
    const user = userEvent.setup();
    render(<CustomerPortal />);
    await screen.findByText("Masala Dosa");

    const search = screen.getByPlaceholderText(/Search dishes or tags/i);
    await user.type(search, "xyznonexistentdish");

    expect(screen.getByText("No items match your search.")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Clear search" }));
    expect(screen.getByText("Masala Dosa")).toBeInTheDocument();
  });

  it("enforces Idempotency-Key deduplication on repeated order submission", async () => {
    await apiClient.addToCustomerCart("menu-1", 1, "");
    const key = "11111111-2222-4333-8444-555555555555";
    const first = await apiClient.placeCustomerOrder(
      [{ menuItemId: "menu-1", quantity: 1, expectedPricePaise: 18000 }],
      key
    );
    const second = await apiClient.placeCustomerOrder(
      [{ menuItemId: "menu-1", quantity: 1, expectedPricePaise: 18000 }],
      key
    );
    expect(second.orderId).toBe(first.orderId);
    expect(second.orderNumber).toBe(first.orderNumber);
    const orders = await apiClient.getCustomerOrders();
    expect(orders).toHaveLength(1);
  });

  it("clamps cart quantity at 20, removes items, and disables Place order while submitting", async () => {
    const user = userEvent.setup();
    // Seed cart directly at 19 items
    await apiClient.addToCustomerCart("menu-1", 19, "");
    await apiClient.addToCustomerCart("menu-6", 1, "");

    render(<CustomerPortal />);
    await screen.findByText("Masala Dosa");

    await user.click(screen.getByRole("button", { name: /Open cart/i }));
    const dialog = await screen.findByRole("dialog", { name: "Your Cart" });

    // Increment to 20 -> + button becomes disabled
    const incBtn = within(dialog).getByRole("button", { name: "Increase Masala Dosa quantity" });
    await user.click(incBtn);
    await waitFor(() => {
      expect(within(dialog).getByTestId("qty-menu-1")).toHaveTextContent("20");
      expect(incBtn).toBeDisabled();
    });

    // Remove Filter Coffee
    await user.click(within(dialog).getByRole("button", { name: "Remove Filter Coffee from cart" }));
    await waitFor(() => {
      expect(within(dialog).queryByText("Filter Coffee")).toBeNull();
    });

    // Place order button shows disabled "Placing your order…" while promise is pending
    let resolveOrder!: (val: Awaited<ReturnType<typeof apiClient.placeCustomerOrder>>) => void;
    const pendingPromise = new Promise<Awaited<ReturnType<typeof apiClient.placeCustomerOrder>>>(
      (res) => {
        resolveOrder = res;
      }
    );
    const origPlace = apiClient.placeCustomerOrder;
    vi.spyOn(apiClient, "placeCustomerOrder").mockImplementationOnce(() => pendingPromise);

    const placeBtn = within(dialog).getByRole("button", { name: "Place order" });
    await user.click(placeBtn);

    const submittingBtn = await within(dialog).findByRole("button", { name: "Placing your order…" });
    expect(submittingBtn).toBeDisabled();

    const realOrder = await origPlace(
      [{ menuItemId: "menu-1", quantity: 20, expectedPricePaise: 18000 }],
      "22222222-3333-4444-8555-666666666666"
    );
    resolveOrder(realOrder);
    expect(await screen.findByText(/Order ORD-/)).toBeInTheDocument();
  });

  it("supports Cart steppers (1-20), notes, remove, server-confirmed total, idempotent order submit, and Order Placed screen", async () => {
    const user = userEvent.setup();

    render(<CustomerPortal />);
    await screen.findByText("Masala Dosa");

    await user.click(screen.getByRole("button", { name: "Add Masala Dosa to cart" }));
    await waitFor(() => {
      expect(screen.getByTestId("header-cart-count")).toHaveTextContent("1");
    });

    await user.click(screen.getByRole("button", { name: /Open cart/i }));
    const dialog = await screen.findByRole("dialog", { name: "Your Cart" });
    expect(within(dialog).getByTestId("cart-server-total")).toHaveTextContent("Total ₹180.00");

    // Stepper lower bound at 1
    const decBtn = within(dialog).getByRole("button", { name: "Decrease Masala Dosa quantity" });
    expect(decBtn).toBeDisabled();

    // Increment to 2
    const incBtn = within(dialog).getByRole("button", { name: "Increase Masala Dosa quantity" });
    await user.click(incBtn);
    await waitFor(() => {
      expect(within(dialog).getByTestId("qty-menu-1")).toHaveTextContent("2");
      expect(within(dialog).getByTestId("cart-server-total")).toHaveTextContent("Total ₹360.00");
    });

    // Notes update
    const notesInput = within(dialog).getByLabelText("Notes (optional)");
    await user.type(notesInput, "Extra crisp");
    await user.tab();

    // Wait for recalculation to finish before placing order
    const placeBtn = within(dialog).getByRole("button", { name: "Place order" });
    await waitFor(() => expect(placeBtn).toBeEnabled());
    await user.click(placeBtn);

    // Order Placed Screen (Step 7.3)
    expect(await screen.findByText(/Order ORD-/)).toBeInTheDocument();
    expect(screen.getByText("Note: Extra crisp")).toBeInTheDocument();
    const idempotencyKeys = Object.keys(getMockStateSnapshot().idempotencyMap);
    expect(idempotencyKeys).toHaveLength(1);
    expect(idempotencyKeys[0]).toMatch(/^sess-active-t7:[0-9a-f-]{36}$/i);
    expect(screen.getByText("Order received")).toBeInTheDocument();
    expect(screen.getByTestId("order-total-amount")).toHaveTextContent("₹360.00");
    expect(screen.getByText(/2 × Masala Dosa/)).toBeInTheDocument();

    // View orders
    await user.click(screen.getByRole("button", { name: "View orders" }));
    expect(await screen.findByRole("dialog", { name: "Your Orders" })).toBeInTheDocument();
    await user.keyboard("{Escape}");

    // End Session unpaid-orders dialog focuses safe Keep browsing option
    const endSessionButtons = screen.getAllByRole("button", { name: "End Session" });
    await user.click(endSessionButtons[endSessionButtons.length - 1]);
    const confirmDialog = await screen.findByRole("alertdialog", { name: "End your session?" });
    expect(
      within(confirmDialog).getByText(/Your orders stay with the restaurant for billing/i)
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(within(confirmDialog).getByRole("button", { name: "Keep browsing" })).toHaveFocus();
    });
    await user.click(within(confirmDialog).getByRole("button", { name: "Keep browsing" }));

    // Add more items goes back to menu
    await user.click(screen.getByRole("button", { name: "Add more items" }));
    expect(await screen.findByText("Filter Coffee")).toBeInTheDocument();
  });

  it("handles unavailable-item, price-changed, and session-ended errors in Cart", async () => {
    const user = userEvent.setup();
    render(<CustomerPortal />);
    await screen.findByText("Masala Dosa");

    await user.click(screen.getByRole("button", { name: "Add Masala Dosa to cart" }));
    await waitFor(() => {
      expect(screen.getByTestId("header-cart-count")).toHaveTextContent("1");
    });

    // 1. Price changed before submit
    const snap = getMockStateSnapshot();
    const dosa = snap.menuItems.find((m) => m.id === "menu-1")!;
    dosa.pricePaise = 21000;

    await user.click(screen.getByRole("button", { name: /Open cart/i }));
    await user.click(screen.getByRole("button", { name: "Place order" }));
    expect(await screen.findByText("Prices were updated. Please review your cart.")).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByTestId("cart-server-total")).toHaveTextContent("Total ₹210.00");
    });

    // 2. Item becomes unavailable before submit
    dosa.available = false;
    await user.click(screen.getByRole("button", { name: "Place order" }));
    expect(
      await screen.findByText("Masala Dosa is no longer available. We removed it from your cart.")
    ).toBeInTheDocument();

    // 3. Session expired during cart operation
    await user.click(screen.getByRole("button", { name: "Browse menu" }));
    await user.click(screen.getByRole("button", { name: "Add Filter Coffee to cart" }));
    await waitFor(() => {
      expect(screen.getByTestId("header-cart-count")).toHaveTextContent("1");
    });
    snap.session.state = "EXPIRED";
    await user.click(screen.getByRole("button", { name: /Open cart/i }));
    await user.click(screen.getByRole("button", { name: "Place order" }));
    expect(await screen.findByText("Session ended due to inactivity")).toBeInTheDocument();
  });
});
