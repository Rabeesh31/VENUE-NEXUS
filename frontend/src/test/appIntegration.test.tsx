import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it } from "vitest";
import App from "../App.tsx";
import { resetMockState } from "../services/mockBackend";

describe("Sprint 1 and Sprint 2 application integration", () => {
  beforeEach(() => {
    window.history.replaceState({}, "", "/");
    localStorage.clear();
    resetMockState();
  });

  it("keeps the Sprint 1 sign-in clean and opens the customer demo from the workspace", async () => {
    const user = userEvent.setup();
    localStorage.setItem("venue_nexus_access_token", "test-token");
    localStorage.setItem(
      "venue_nexus_user",
      JSON.stringify({
        id: "staff-1",
        name: "Workspace Admin",
        email: "admin@example.test",
        roles: ["TENANT_ADMIN"],
        venueIds: ["venue-1"]
      })
    );

    render(<App />);

    expect(await screen.findByRole("heading", { name: "Overview" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Jump to/ })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Log out" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Open customer demo" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Customer Portal" }));

    expect(await screen.findByRole("heading", { name: "Table 7" })).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Back to workspace" }));
    expect(await screen.findByRole("heading", { name: "Overview" })).toBeInTheDocument();
  });

  it("shows only the Sprint 1 sign-in controls when unauthenticated", async () => {
    render(<App />);

    expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Sign in" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Open customer demo" })).not.toBeInTheDocument();
  });

  it("opens customer check-in from a scanned QR URL without staff sign-in", async () => {
    window.history.replaceState({}, "", "/t/live-qr-token");

    render(<App />);

    expect(await screen.findByRole("heading", { name: "Customer QR Check-In" })).toBeInTheDocument();
    expect(screen.getByLabelText("QR Token")).toHaveValue("live-qr-token");
  });

  it("opens venue operations within the authenticated workspace", async () => {
    const user = userEvent.setup();
    localStorage.setItem("venue_nexus_access_token", "test-token");
    localStorage.setItem(
      "venue_nexus_user",
      JSON.stringify({
        id: "staff-1",
        name: "Workspace Admin",
        email: "admin@example.test",
        roles: ["TENANT_ADMIN"],
        venueIds: ["venue-1"]
      })
    );

    render(<App />);

    expect(await screen.findByRole("heading", { name: "Overview" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Venue Operations" }));

    expect(await screen.findByRole("heading", { name: "Staff Orders" })).toBeInTheDocument();
    expect(screen.getByLabelText("Active venue")).toHaveValue("venue-1");
    await user.click(screen.getByRole("button", { name: /Venue & Tables/i }));
    expect(await screen.findByRole("heading", { level: 1, name: "Venue & Tables" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /Catalogue/i }));
    expect(await screen.findByRole("heading", { name: "Catalogue Management" })).toBeInTheDocument();
  });
});
