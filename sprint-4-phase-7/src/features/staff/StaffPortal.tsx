import { useCallback, useEffect, useState } from "react";
import type { StaffNotification, StaffUser, VenueLocation } from "../../types/domain";
import {
  ApiClientError,
  getStaffCurrentUser,
  getStaffNotifications,
  getStaffVenues,
  markNotificationRead
} from "../../services/apiClient";
import { formatRelativeTime } from "../../utils/format";
import PendingActivationsPage from "./PendingActivationsPage";
import VenueAndTablesPage from "./VenueAndTablesPage";
import CatalogueManagementPage from "./CatalogueManagementPage";
import StaffOrdersPage from "./StaffOrdersPage";
import DepartmentQueuePage from "./DepartmentQueuePage";
import PaymentsPage from "./PaymentsPage";
import RefundsPage from "./RefundsPage";
import LiveOperationsPage from "./LiveOperationsPage";
import RecoveryPanelPage from "./RecoveryPanelPage";
import LocationSettingsPage from "./LocationSettingsPage";
import StaffDepartmentsPage from "./StaffDepartmentsPage";
import AiSettingsPage from "./AiSettingsPage";
import StaysPage from "./StaysPage";
import RequestTypesPage from "./RequestTypesPage";
import ResourceTypesPage from "./ResourceTypesPage";
import TaskQueuePage from "./TaskQueuePage";
import SlaBoardPage from "./SlaBoardPage";
import AutomationPage from "./AutomationPage";
import ReportsPage from "./ReportsPage";
import CommandCentrePage from "./CommandCentrePage";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Alert from "../../components/shared/Alert";

type StaffTab =
  | "command-centre"
  | "stays"
  | "tasks"
  | "sla"
  | "automation"
  | "reports"
  | "request-types"
  | "resource-types"
  | "live"
  | "orders"
  | "queue"
  | "payments"
  | "refunds"
  | "recovery"
  | "pending"
  | "tables"
  | "catalogue"
  | "departments"
  | "settings"
  | "ai";

const NAV_TABS: Array<{ id: StaffTab; label: string; shortLabel: string }> = [
  { id: "command-centre", label: "Command Centre", shortLabel: "Cmd" },
  { id: "stays", label: "Stays (Reception)", shortLabel: "Stays" },
  { id: "tasks", label: "Task Queue", shortLabel: "Tasks" },
  { id: "sla", label: "SLA Board", shortLabel: "SLA" },
  { id: "automation", label: "Automation Rules", shortLabel: "Auto" },
  { id: "reports", label: "Reports", shortLabel: "Reports" },
  { id: "request-types", label: "Request Types", shortLabel: "ReqTypes" },
  { id: "resource-types", label: "Resource Types", shortLabel: "ResTypes" },
  { id: "live", label: "Live Operations", shortLabel: "Live" },
  { id: "orders", label: "Staff Orders", shortLabel: "Orders" },
  { id: "queue", label: "Department Queue", shortLabel: "Queue" },
  { id: "payments", label: "Payments", shortLabel: "Payments" },
  { id: "refunds", label: "Refunds", shortLabel: "Refunds" },
  { id: "recovery", label: "Recovery Panel", shortLabel: "Recovery" },
  { id: "pending", label: "Pending Activations", shortLabel: "Pending" },
  { id: "tables", label: "Venue & Tables", shortLabel: "Tables" },
  { id: "catalogue", label: "Catalogue", shortLabel: "Menu" },
  { id: "departments", label: "Staff Departments", shortLabel: "Depts" },
  { id: "settings", label: "Location Settings", shortLabel: "Settings" },
  { id: "ai", label: "AI Settings", shortLabel: "AI" }
];

export default function StaffPortal() {
  const [activeTab, setActiveTab] = useState<StaffTab>("stays");
  const [venues, setVenues] = useState<VenueLocation[]>([]);
  const [activeVenueId, setActiveVenueId] = useState<string>("");
  const [staffUser, setStaffUser] = useState<StaffUser | null>(null);
  const [loadingVenues, setLoadingVenues] = useState(true);
  const [venueError, setVenueError] = useState<{ message: string; traceId?: string } | null>(null);

  // Notifications bell state
  const [notifications, setNotifications] = useState<StaffNotification[]>([]);
  const [notifOpen, setNotifOpen] = useState(false);

  // Deep-link target from notifications
  const [targetOrderId, setTargetOrderId] = useState<string | null>(null);
  const [targetPaymentId, setTargetPaymentId] = useState<string | null>(null);
  const [targetRefundId, setTargetRefundId] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    setLoadingVenues(true);
    Promise.all([getStaffVenues(), getStaffCurrentUser().catch(() => null)])
      .then(([list, me]) => {
        if (!active) return;
        setVenues(list);
        if (list.length > 0) setActiveVenueId(list[0].id);
        if (me) setStaffUser(me);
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
  }, []);

  const loadNotifications = useCallback(async () => {
    if (!activeVenueId) return;
    try {
      const list = await getStaffNotifications(activeVenueId);
      setNotifications(list);
    } catch {
      // Non-blocking
    }
  }, [activeVenueId]);

  useEffect(() => {
    loadNotifications();
    const timer = window.setInterval(loadNotifications, 10000);
    return () => window.clearInterval(timer);
  }, [loadNotifications]);

  async function handleNotificationClick(n: StaffNotification) {
    if (!n.read) {
      await markNotificationRead(n.id).catch(() => {});
      setNotifications((prev) =>
        prev.map((item) => (item.id === n.id ? { ...item, read: true } : item))
      );
    }
    setNotifOpen(false);
    if (n.kind === "NEW_ORDER" || n.kind === "TICKET_READY") {
      setTargetOrderId(n.refId);
      setActiveTab("orders");
    } else if (n.kind === "PAYMENT_FAILED" || n.kind === "NEEDS_REVIEW") {
      setTargetPaymentId(n.refId);
      setActiveTab("payments");
    } else if (n.kind === "REFUND_PENDING") {
      setTargetRefundId(n.refId);
      setActiveTab("refunds");
    }
  }

  async function handleMarkAllRead() {
    const unread = notifications.filter((n) => !n.read);
    await Promise.all(unread.map((n) => markNotificationRead(n.id).catch(() => {})));
    setNotifications((prev) => prev.map((n) => ({ ...n, read: true })));
  }

  const activeVenue = venues.find((v) => v.id === activeVenueId) || venues[0];
  const currentRoles = staffUser?.roles || ["VENUE_MANAGER", "SUPERVISOR", "STAFF"];
  const currentUserId = staffUser?.id || "staff-1";
  const unreadCount = notifications.filter((n) => !n.read).length;

  return (
    <div className="app-shell">
      <aside className="sidebar" aria-label="Staff navigation">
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
        <div className="sidebar-bottom">Venue Nexus · Sprint 4</div>
      </aside>

      <main className="main-panel">
        <header className="topbar">
          <div>
            <p className="eyebrow">VENUE NEXUS WORKSPACE</p>
            <h1>
              {NAV_TABS.find((t) => t.id === activeTab)?.label || "Staff Dashboard"}
            </h1>
          </div>

          <div className="vn-topbar-right">
            <div className="vn-notif-wrapper">
              <button
                type="button"
                className="secondary-button vn-touch-target vn-notif-button"
                aria-label={
                  unreadCount > 0
                    ? `${unreadCount} unread notifications`
                    : "Notifications"
                }
                aria-expanded={notifOpen}
                onClick={() => setNotifOpen((prev) => !prev)}
              >
                <span aria-hidden="true">🔔</span>
                {unreadCount > 0 && (
                  <span className="vn-notif-count" aria-hidden="true">
                    {unreadCount}
                  </span>
                )}
              </button>

              {notifOpen && (
                <div className="vn-notif-popover" role="region" aria-label="Staff notifications">
                  <div className="vn-notif-header">
                    <strong>Notifications</strong>
                    {unreadCount > 0 && (
                      <button
                        type="button"
                        className="vn-link-button"
                        onClick={handleMarkAllRead}
                      >
                        Mark all read
                      </button>
                    )}
                  </div>
                  {notifications.length === 0 ? (
                    <p className="muted">No notifications yet.</p>
                  ) : (
                    <ul className="vn-notif-list">
                      {notifications.map((n) => (
                        <li key={n.id}>
                          <button
                            type="button"
                            className={`vn-notif-item ${n.read ? "is-read" : "is-unread"}`}
                            onClick={() => handleNotificationClick(n)}
                          >
                            <span>{n.text}</span>
                            <span className="muted">{formatRelativeTime(n.createdAt)}</span>
                          </button>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}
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
          </div>
        </header>

        <section className="content-area">
          {loadingVenues ? (
            <LoadingSkeleton rows={3} message="Loading venue workspace…" />
          ) : venueError ? (
            <Alert type="error" message={venueError.message} traceId={venueError.traceId} />
          ) : !activeVenue ? (
            <Alert type="warning" message="No venues available for your account." />
          ) : (
            <>
              {activeTab === "command-centre" && (
                <CommandCentrePage
                  roles={currentRoles}
                  onOpenLocation={(locId) => {
                    setActiveVenueId(locId);
                    setActiveTab("live");
                  }}
                />
              )}
              {activeTab === "stays" && (
                <StaysPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
              {activeTab === "tasks" && (
                <TaskQueuePage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                />
              )}
              {activeTab === "sla" && (
                <SlaBoardPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
              {activeTab === "automation" && (
                <AutomationPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
              {activeTab === "reports" && (
                <ReportsPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
              {activeTab === "request-types" && (
                <RequestTypesPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
              {activeTab === "resource-types" && (
                <ResourceTypesPage roles={currentRoles} />
              )}
              {activeTab === "live" && (
                <LiveOperationsPage
                  venues={venues}
                  activeVenueId={activeVenue.id}
                  onSelectVenue={setActiveVenueId}
                  onNavigateTab={(tab) => setActiveTab(tab)}
                />
              )}
              {activeTab === "orders" && (
                <StaffOrdersPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  initialOrderId={targetOrderId}
                  onOrderOpened={() => setTargetOrderId(null)}
                  onNewOrderDetected={loadNotifications}
                />
              )}
              {activeTab === "queue" && (
                <DepartmentQueuePage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
              {activeTab === "payments" && (
                <PaymentsPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                  initialPaymentId={targetPaymentId}
                  onPaymentOpened={() => setTargetPaymentId(null)}
                />
              )}
              {activeTab === "refunds" && (
                <RefundsPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                  currentUserId={currentUserId}
                  initialRefundId={targetRefundId}
                  onRefundOpened={() => setTargetRefundId(null)}
                />
              )}
              {activeTab === "recovery" && (
                <RecoveryPanelPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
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
              {activeTab === "departments" && (
                <StaffDepartmentsPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
              {activeTab === "settings" && (
                <LocationSettingsPage
                  venueId={activeVenue.id}
                  venueName={activeVenue.name}
                  roles={currentRoles}
                />
              )}
              {activeTab === "ai" && <AiSettingsPage roles={currentRoles} />}
            </>
          )}
        </section>
      </main>
    </div>
  );
}
