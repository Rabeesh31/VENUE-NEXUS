import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import type {
  DepartmentQueueResponse,
  DepartmentQueueTicket,
  TicketStatus,
  UserRole
} from "../../types/domain";
import {
  ApiClientError,
  getDepartmentQueue,
  respondToAiSuggestion,
  updateTicketStatus
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface DepartmentQueuePageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
  pollIntervalMs?: number;
}

export default function DepartmentQueuePage({
  venueId,
  venueName,
  roles,
  pollIntervalMs = 5000
}: DepartmentQueuePageProps) {
  const isSupervisorOrManager = roles.some((r) =>
    ["SUPERVISOR", "VENUE_MANAGER", "TENANT_ADMIN"].includes(r)
  );

  const [queueData, setQueueData] = useState<DepartmentQueueResponse | null>(null);
  const [selectedDept, setSelectedDept] = useState<string>("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [isOffline, setIsOffline] = useState(false);
  const [conflictMsg, setConflictMsg] = useState("");
  const [busyTicketId, setBusyTicketId] = useState<string | null>(null);
  const [busyAiId, setBusyAiId] = useState<string | null>(null);
  const [announcement, setAnnouncement] = useState("");
  const [dismissedCancelledIds, setDismissedCancelledIds] = useState<Set<string>>(new Set());

  const prevTicketIdsRef = useRef<Set<string>>(new Set());
  const initialLoadRef = useRef(true);

  const loadQueue = useCallback(
    async (silent = false) => {
      if (!silent) setLoading(true);
      setError(null);
      try {
        if (typeof navigator !== "undefined" && navigator.onLine === false) {
          setIsOffline(true);
          if (!silent) setLoading(false);
          return;
        }

        const data = await getDepartmentQueue(venueId, selectedDept || undefined);
        setIsOffline(false);
        setQueueData(data);

        if (!selectedDept && data.assignedDepartments.length > 0) {
          setSelectedDept(data.assignedDepartments[0]);
        }

        const currentIds = data.tickets.map((t) => t.ticketId);
        if (!initialLoadRef.current) {
          const newCount = currentIds.filter((id) => !prevTicketIdsRef.current.has(id)).length;
          if (newCount > 0) {
            setAnnouncement(
              `${newCount} new ${newCount === 1 ? "ticket" : "tickets"} in queue.`
            );
          }
        }
        prevTicketIdsRef.current = new Set(currentIds);
        initialLoadRef.current = false;
      } catch (err) {
        if (err instanceof ApiClientError) {
          setError({
            status: err.errorData.status,
            message: err.errorData.message,
            traceId: err.errorData.traceId
          });
        } else {
          setIsOffline(true);
        }
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [venueId, selectedDept]
  );

  useEffect(() => {
    initialLoadRef.current = true;
    prevTicketIdsRef.current = new Set();
    loadQueue(false);
  }, [loadQueue]);

  useEffect(() => {
    const timer = window.setInterval(() => {
      loadQueue(true);
    }, pollIntervalMs);
    return () => window.clearInterval(timer);
  }, [pollIntervalMs, loadQueue]);

  async function handleMoveTicket(ticket: DepartmentQueueTicket, nextStatus: TicketStatus) {
    setBusyTicketId(ticket.ticketId);
    setConflictMsg("");
    setError(null);
    try {
      await updateTicketStatus(ticket.ticketId, nextStatus, ticket.version);
      setAnnouncement(
        `${ticket.resourceName} (${ticket.orderNumber}) moved to ${nextStatus.toLowerCase()}.`
      );
      await loadQueue(true);
    } catch (err) {
      if (err instanceof ApiClientError && err.errorData.status === 409) {
        setConflictMsg("Already updated by someone else.");
        await loadQueue(true);
      } else if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setIsOffline(true);
      }
    } finally {
      setBusyTicketId(null);
    }
  }

  async function handleAiRespond(suggestionId: string, accepted: boolean) {
    setBusyAiId(suggestionId);
    try {
      await respondToAiSuggestion(suggestionId, accepted);
      await loadQueue(true);
    } catch {
      // Fail open: advisory only
    } finally {
      setBusyAiId(null);
    }
  }

  const availableDepartments = useMemo(() => {
    if (!queueData) return [];
    return isSupervisorOrManager ? queueData.departments : queueData.assignedDepartments;
  }, [queueData, isSupervisorOrManager]);

  const activeDepartment = selectedDept || availableDepartments[0] || "";

  const ticketsForDepartment = useMemo(() => {
    if (!queueData) return [];
    return queueData.tickets.filter((t) =>
      activeDepartment ? t.department === activeDepartment : true
    );
  }, [queueData, activeDepartment]);

  const newTickets = useMemo(() => {
    return ticketsForDepartment
      .filter((t) => t.status === "NEW")
      .sort((a, b) => {
        if (a.late !== b.late) return a.late ? -1 : 1;
        return b.ageMinutes - a.ageMinutes;
      });
  }, [ticketsForDepartment]);

  const preparingTickets = useMemo(
    () => ticketsForDepartment.filter((t) => t.status === "PREPARING"),
    [ticketsForDepartment]
  );

  const readyTickets = useMemo(
    () => ticketsForDepartment.filter((t) => t.status === "READY"),
    [ticketsForDepartment]
  );

  const visibleCancelled = useMemo(() => {
    if (!queueData) return [];
    return queueData.recentlyCancelled.filter((c) => !dismissedCancelledIds.has(c.orderId));
  }, [queueData, dismissedCancelledIds]);

  if (error?.status === 403) {
    return <AccessDeniedState message={error.message} />;
  }

  const noDepartmentAssigned =
    !loading &&
    queueData &&
    !isSupervisorOrManager &&
    queueData.assignedDepartments.length === 0;

  return (
    <div className="vn-stack">
      <div className="vn-sr-only" role="status" aria-live="polite">
        {announcement}
      </div>

      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">
            Department Queue {activeDepartment ? `— ${activeDepartment}` : ""}
          </h2>
          <p className="muted">
            {venueName} · Live kitchen &amp; station board (refreshes every 5s)
          </p>
        </div>

        <div className="vn-toolbar-actions">
          {isSupervisorOrManager && availableDepartments.length > 0 && (
            <div className="location-control">
              <label htmlFor="dept-queue-selector">Department</label>
              <select
                id="dept-queue-selector"
                className="vn-touch-target"
                value={activeDepartment}
                onChange={(e) => setSelectedDept(e.target.value)}
              >
                {availableDepartments.map((dept) => (
                  <option key={dept} value={dept}>
                    {dept}
                  </option>
                ))}
              </select>
            </div>
          )}

          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={() => loadQueue(false)}
          >
            Refresh
          </button>
        </div>
      </div>

      {isOffline && (
        <Alert
          type="warning"
          message="You are offline. Showing the last list."
          actionLabel="Retry"
          onAction={() => loadQueue(false)}
        />
      )}

      {conflictMsg && (
        <Alert
          type="warning"
          message={conflictMsg}
          onDismiss={() => setConflictMsg("")}
        />
      )}

      {error && (
        <Alert
          type="error"
          message={error.message}
          traceId={error.traceId}
          actionLabel="Retry"
          onAction={() => loadQueue(false)}
        />
      )}

      {visibleCancelled.map((c) => (
        <Alert
          key={c.orderId}
          type="info"
          message={`Order cancelled · ${c.resourceName}`}
          onDismiss={() =>
            setDismissedCancelledIds((prev) => new Set(prev).add(c.orderId))
          }
        />
      ))}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading department queue…" />
      ) : noDepartmentAssigned ? (
        <Alert type="warning" message="No department assigned. Ask your manager." />
      ) : (
        <div className="vn-queue-board">
          {/* Column 1: NEW */}
          <section className="vn-queue-column" aria-label="New tickets">
            <header className="vn-queue-col-header">
              <h3>NEW ({newTickets.length})</h3>
            </header>
            {newTickets.length === 0 ? (
              <p className="vn-queue-empty muted">Nothing here.</p>
            ) : (
              <div className="vn-queue-cards">
                {newTickets.map((ticket) => (
                  <article
                    key={ticket.ticketId}
                    className={`vn-ticket-card ${ticket.late ? "is-late" : ""}`}
                  >
                    <div className="vn-ticket-top">
                      <div>
                        <strong>{ticket.resourceName}</strong>
                        <span className="muted"> · {ticket.orderNumber}</span>
                      </div>
                      <div className="vn-ticket-age">
                        {ticket.late && (
                          <span className="vn-badge vn-badge-danger">
                            <span className="vn-badge-icon" aria-hidden="true">⚠</span>
                            <span className="vn-badge-text">Late</span>
                          </span>
                        )}
                        <span className="muted">{ticket.ageMinutes}m</span>
                      </div>
                    </div>

                    <ul className="vn-ticket-items">
                      {ticket.items.map((item, idx) => (
                        <li key={idx}>
                          <strong>{item.quantity}×</strong> {item.name}
                          {item.notes && <div className="vn-ticket-note">{item.notes}</div>}
                        </li>
                      ))}
                    </ul>

                    {queueData?.aiRoutingEnabled && ticket.aiSuggestion && (
                      <div className="vn-ai-chip">
                        <div className="vn-ai-chip-text">
                          <span className="vn-ai-label">AI-generated</span>
                          <span>AI suggestion: {ticket.aiSuggestion.reason}</span>
                        </div>
                        {ticket.aiSuggestion.accepted === null ? (
                          <div className="vn-ai-chip-actions">
                            <button
                              type="button"
                              className="secondary-button vn-touch-target"
                              disabled={busyAiId === ticket.aiSuggestion.id}
                              onClick={() => handleAiRespond(ticket.aiSuggestion!.id, true)}
                            >
                              Accept
                            </button>
                            <button
                              type="button"
                              className="secondary-button vn-touch-target"
                              disabled={busyAiId === ticket.aiSuggestion.id}
                              onClick={() => handleAiRespond(ticket.aiSuggestion!.id, false)}
                            >
                              Dismiss
                            </button>
                          </div>
                        ) : (
                          <span className="muted">
                            {ticket.aiSuggestion.accepted ? "Accepted" : "Dismissed"}
                          </span>
                        )}
                      </div>
                    )}

                    <button
                      type="button"
                      className="primary-button vn-touch-target vn-full-width"
                      disabled={busyTicketId === ticket.ticketId}
                      onClick={() => handleMoveTicket(ticket, "PREPARING")}
                    >
                      {busyTicketId === ticket.ticketId ? "Starting…" : "Start"}
                    </button>
                  </article>
                ))}
              </div>
            )}
          </section>

          {/* Column 2: PREPARING */}
          <section className="vn-queue-column" aria-label="Preparing tickets">
            <header className="vn-queue-col-header">
              <h3>PREPARING ({preparingTickets.length})</h3>
            </header>
            {preparingTickets.length === 0 ? (
              <p className="vn-queue-empty muted">Nothing here.</p>
            ) : (
              <div className="vn-queue-cards">
                {preparingTickets.map((ticket) => (
                  <article key={ticket.ticketId} className="vn-ticket-card">
                    <div className="vn-ticket-top">
                      <div>
                        <strong>{ticket.resourceName}</strong>
                        <span className="muted"> · {ticket.orderNumber}</span>
                      </div>
                      <span className="muted">{ticket.ageMinutes}m</span>
                    </div>

                    <ul className="vn-ticket-items">
                      {ticket.items.map((item, idx) => (
                        <li key={idx}>
                          <strong>{item.quantity}×</strong> {item.name}
                          {item.notes && <div className="vn-ticket-note">{item.notes}</div>}
                        </li>
                      ))}
                    </ul>

                    <button
                      type="button"
                      className="primary-button vn-touch-target vn-full-width"
                      disabled={busyTicketId === ticket.ticketId}
                      onClick={() => handleMoveTicket(ticket, "READY")}
                    >
                      {busyTicketId === ticket.ticketId ? "Updating…" : "Ready"}
                    </button>
                  </article>
                ))}
              </div>
            )}
          </section>

          {/* Column 3: READY */}
          <section className="vn-queue-column" aria-label="Ready tickets">
            <header className="vn-queue-col-header">
              <h3>READY ({readyTickets.length})</h3>
            </header>
            {readyTickets.length === 0 ? (
              <p className="vn-queue-empty muted">Nothing here.</p>
            ) : (
              <div className="vn-queue-cards">
                {readyTickets.map((ticket) => (
                  <article key={ticket.ticketId} className="vn-ticket-card is-ready">
                    <div className="vn-ticket-top">
                      <div>
                        <strong>{ticket.resourceName}</strong>
                        <span className="muted"> · {ticket.orderNumber}</span>
                      </div>
                      <span className="muted">{ticket.ageMinutes}m</span>
                    </div>

                    <ul className="vn-ticket-items">
                      {ticket.items.map((item, idx) => (
                        <li key={idx}>
                          <strong>{item.quantity}×</strong> {item.name}
                          {item.notes && <div className="vn-ticket-note">{item.notes}</div>}
                        </li>
                      ))}
                    </ul>

                    <div className="vn-waiting-waiter">Waiting for the waiter</div>
                  </article>
                ))}
              </div>
            )}
          </section>
        </div>
      )}
    </div>
  );
}
