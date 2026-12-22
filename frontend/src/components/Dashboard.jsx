import { useState } from "react";
import Sidebar from "./Sidebar";
import Icon from "./Icon";
import { getNavItems } from "../navigation";
import LocationSwitcher from "./LocationSwitcher";
import SpaceHierarchyPage from "../features/hierarchy/SpaceHierarchyPage";
import DepartmentsPage from "../features/departments/DepartmentsPage";
import ResourcesPage from "../features/resources/ResourcesPage";
import QrManagementPage from "../features/qr/QrManagementPage";
import LocationsPage from "../features/hierarchy/LocationsPage";
import OrganisationsPage from "../features/hierarchy/OrganisationsPage";
import TenantsPage from "../features/hierarchy/TenantsPage";
import StaffManagementPage from "../features/staff/StaffManagementPage";
import StaffPortal from "../features/staff/StaffPortal";

export default function Dashboard({ user, onLogout, onOpenCustomerPortal }) {
  const [activePage, setActivePage] = useState("Overview");
  const [activeLocation, setActiveLocation] = useState(null);
  const roles = Array.isArray(user.roles) ? user.roles : [];
  const navItems = getNavItems(roles);
  const locationName = activeLocation?.name || activeLocation?.location_name || "";

  function go(label) {
    setActivePage(label);
  }

  function handleLocationChanged(location) {
    setActiveLocation(location || null);
    // Location-specific data should be re-fetched by the page that owns it.
    // Do not keep displaying data from the previous location.
  }

  return (
    <div className="app-shell">
      <Sidebar
        roles={roles}
        activePage={activePage}
        user={user}
        onNavigate={go}
        onLogout={onLogout}
      />
      <main className="main-panel">
        <header className="topbar">
          <div className="topbar-title">
            <p className="crumb">Venue Nexus</p>
            <h1>{activePage}</h1>
          </div>
        </header>

        <section className="content-area">
          {activePage !== "Venue Operations" && (
            <div className="workspace-context">
              <div className="workspace-context-copy">
                <span className="eyebrow">Location scope</span>
                <p>{locationName ? `Showing data for ${locationName}` : "Select a location to see its data."}</p>
              </div>
              <LocationSwitcher onLocationChanged={handleLocationChanged} />
            </div>
          )}

          {activePage === "Overview" && (
            <>
              {!locationName && (
                <p className="notice" role="status">
                  No active location yet. Pick one above and every page will show only that site&apos;s data.
                </p>
              )}
              <div className="workspace-section-heading">
                <div>
                  <span className="eyebrow">Workspace</span>
                  <h2>Venue tools</h2>
                  <p className="muted">Choose a section to manage your venue.</p>
                </div>
              </div>
              <h3 className="section-title">Sections</h3>
              <div className="action-grid">
                {onOpenCustomerPortal && (
                  <button
                    className="action-tile customer-portal-tile"
                    aria-label="Customer Portal"
                    onClick={onOpenCustomerPortal}
                  >
                    <span className="action-icon"><Icon name="qr" size={22} /></span>
                    <span className="action-text">
                      <strong>Customer Portal</strong>
                      <small>Preview the guest check-in and ordering flow</small>
                    </span>
                    <Icon name="arrow" size={18} />
                  </button>
                )}
                {navItems.filter((item) => item.label !== "Overview").map((item) => (
                  <button key={item.label}
                    className="action-tile"
                    onClick={() => go(item.label)}>
                    <span className="action-icon"><Icon name={item.icon} size={22} /></span>
                    <span className="action-text">
                      <strong>{item.label}</strong>
                      <small>{item.blurb}</small>
                    </span>
                    <Icon name="arrow" size={18} />
                  </button>
                ))}
              </div>
            </>
          )}

          {activePage === "Space Hierarchy" && (
            <SpaceHierarchyPage activeLocation={activeLocation} roles={roles} />
          )}

          {activePage === "Departments" && (
            <DepartmentsPage activeLocation={activeLocation} roles={roles} />
          )}

          {activePage === "Resources" && (
            <ResourcesPage
              activeLocation={activeLocation}
              roles={roles}
              onNavigateToQr={() => go("QR Management")}
            />
          )}

          {activePage === "QR Management" && (
            <QrManagementPage activeLocation={activeLocation} roles={roles} />
          )}

          {activePage === "Locations" && (
            <LocationsPage activeLocation={activeLocation} roles={roles} />
          )}

          {activePage === "Organisations" && (
            <OrganisationsPage activeLocation={activeLocation} roles={roles} />
          )}

          {activePage === "Tenants" && (
            <TenantsPage user={user} roles={roles} />
          )}

          {activePage === "Staff Management" && (
            <StaffManagementPage activeLocation={activeLocation} />
          )}

          {activePage === "Venue Operations" && (
            <StaffPortal embedded initialVenueId={activeLocation?.id} />
          )}
        </section>
      </main>
    </div>
  );
}