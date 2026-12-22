import { useEffect, useState } from "react";
import type { VenueLocation } from "../../types/domain";
import { ApiClientError, getStaffVenues } from "../../services/apiClient";
import PendingActivationsPage from "./PendingActivationsPage";
import VenueAndTablesPage from "./VenueAndTablesPage";
import CatalogueManagementPage from "./CatalogueManagementPage";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Alert from "../../components/shared/Alert";

type StaffTab = "pending" | "tables" | "catalogue";
interface StaffPortalProps {
  embedded?: boolean;
  initialVenueId?: string;
}

const NAV_TABS: Array<{ id: StaffTab; label: string; shortLabel: string }> = [
  { id: "pending", label: "Guest Check-ins", shortLabel: "Guests" },
  { id: "tables", label: "Tables & QR", shortLabel: "Tables" },
  { id: "catalogue", label: "Menu Catalogue", shortLabel: "Menu" }
];

export default function StaffPortal({ embedded = false, initialVenueId }: StaffPortalProps) {
  const [activeTab, setActiveTab] = useState<StaffTab>("pending");
  const [venues, setVenues] = useState<VenueLocation[]>([]);
  const [activeVenueId, setActiveVenueId] = useState<string>("");
  const [loadingVenues, setLoadingVenues] = useState(true);
  const [venueError, setVenueError] = useState<{ message: string; traceId?: string } | null>(null);

  useEffect(() => {
    let active = true;
    setLoadingVenues(true);
    getStaffVenues()
      .then((list) => {
        if (!active) return;
        setVenues(list);
        const preferredVenue = list.find((venue) => venue.id === initialVenueId);
        if (preferredVenue) {
          setActiveVenueId(preferredVenue.id);
        } else if (list.length > 0) {
          setActiveVenueId(list[0].id);
        }
      })
      .catch((err) => {
        if (!active) return;
        if (err instanceof ApiClientError) {
          setVenueError({ message: err.errorData.message, traceId: err.errorData.traceId });
        } else {
          setVenueError({ message: "Could not load venues." });
        }
      })
      .finally(() => {
        if (active) setLoadingVenues(false);
      });

    return () => {
      active = false;
    };
  }, [initialVenueId]);

  const activeVenue = venues.find((v) => v.id === activeVenueId) || venues[0];

  return (
    <div className={embedded ? "sprint2-embedded-shell" : "app-shell"}>
      {!embedded && <aside className="sidebar" aria-label="Staff navigation">
        <div className="sidebar-brand">
          <span className="brand-mark small">VN</span>
          <span>Venue Nexus</span>
        </div>
        <p className="sidebar-caption">STAFF OPERATIONS</p>
        <nav aria-label="Staff sections">
          {NAV_TABS.map((tab) => (
            <button
              key={tab.id}
              type="button"
              className={`nav-item vn-touch-target ${activeTab === tab.id ? "selected" : ""}`}
              aria-current={activeTab === tab.id ? "page" : undefined}
              onClick={() => setActiveTab(tab.id)}
            >
              <span className="nav-dot" aria-hidden="true" />
              <span className="nav-label-full">{tab.label}</span>
              <span className="nav-label-short">{tab.shortLabel}</span>
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">Venue Nexus</div>
      </aside>}

      <main className={embedded ? "sprint2-embedded-panel" : "main-panel"}>
        <header className={embedded ? "sprint2-embedded-header" : "topbar"}>
          <div>
            <p className="eyebrow">VENUE NEXUS WORKSPACE</p>
            <h1>
              {NAV_TABS.find((t) => t.id === activeTab)?.label || "Staff Dashboard"}
            </h1>
          </div>

          {venues.length > 0 && (
            <div className="location-control">
              <label htmlFor="staff-header-venue">Active venue</label>
              <select
                id="staff-header-venue"
                className="vn-touch-target"
                value={activeVenueId}
                onChange={(e) => setActiveVenueId(e.target.value)}
              >
                {venues.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.name}
                  </option>
                ))}
              </select>
            </div>
          )}
        </header>

        {embedded && (
          <nav className="vn-operation-tabs" aria-label="Venue operations">
            {NAV_TABS.map((tab) => (
              <button
                key={tab.id}
                type="button"
                aria-current={activeTab === tab.id ? "page" : undefined}
                onClick={() => setActiveTab(tab.id)}
              >
                {tab.label}
              </button>
            ))}
          </nav>
        )}

        <section className={embedded ? "sprint2-embedded-content" : "content-area"}>
          {loadingVenues ? (
            <LoadingSkeleton rows={3} message="Loading venue workspace…" />
          ) : venueError ? (
            <Alert type="error" message={venueError.message} traceId={venueError.traceId} />
          ) : !activeVenue ? (
            <Alert type="warning" message="No venues available for your account." />
          ) : (
            <>
              {activeTab === "pending" && (
                <PendingActivationsPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                />
              )}
              {activeTab === "tables" && (
                <VenueAndTablesPage
                  venues={venues}
                  activeVenueId={activeVenue.id}
                  onSelectVenue={setActiveVenueId}
                />
              )}
              {activeTab === "catalogue" && (
                <CatalogueManagementPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                />
              )}
            </>
          )}
        </section>
      </main>
    </div>
  );
}
