import { useState } from "react";
import CustomerPortal from "./features/customer/CustomerPortal";
import HotelGuestPortal from "./features/hotel/HotelGuestPortal";
import StaffPortal from "./features/staff/StaffPortal";

type PortalView = "customer" | "hotel" | "staff";

export default function App() {
  const [view, setView] = useState<PortalView>("hotel");

  return (
    <div className="vn-root">
      <div className="vn-mode-switcher" role="region" aria-label="Workspace mode switcher">
        <span className="vn-mode-label">Sprint 4 Phase 7</span>
        <div className="vn-mode-buttons">
          <button
            type="button"
            className={`vn-touch-target ${view === "hotel" ? "primary-button" : "secondary-button"}`}
            aria-pressed={view === "hotel"}
            onClick={() => setView("hotel")}
          >
            Hotel Guest Portal
          </button>
          <button
            type="button"
            className={`vn-touch-target ${view === "customer" ? "primary-button" : "secondary-button"}`}
            aria-pressed={view === "customer"}
            onClick={() => setView("customer")}
          >
            Restaurant Portal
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

      {view === "hotel" ? (
        <HotelGuestPortal />
      ) : view === "customer" ? (
        <CustomerPortal />
      ) : (
        <StaffPortal />
      )}
    </div>
  );
}
