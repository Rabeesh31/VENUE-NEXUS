import { useState } from "react";
import CustomerPortal from "./features/customer/CustomerPortal";
import StaffPortal from "./features/staff/StaffPortal";

type PortalView = "customer" | "staff";

export default function App() {
  const [view, setView] = useState<PortalView>("customer");

  return (
    <div className="vn-root">
      <div className="vn-mode-switcher" role="region" aria-label="Workspace mode switcher">
        <span className="vn-mode-label">Sprint 2 Phase 7</span>
        <div className="vn-mode-buttons">
          <button
            type="button"
            className={`vn-touch-target ${view === "customer" ? "primary-button" : "secondary-button"}`}
            aria-pressed={view === "customer"}
            onClick={() => setView("customer")}
          >
            Customer Portal
          </button>
          <button
            type="button"
            className={`vn-touch-target ${view === "staff" ? "primary-button" : "secondary-button"}`}
            aria-pressed={view === "staff"}
            onClick={() => setView("staff")}
          >
            Staff &amp; Admin Portal
          </button>
        </div>
      </div>

      {view === "customer" ? <CustomerPortal /> : <StaffPortal />}
    </div>
  );
}
