import { useCallback, useEffect, useState } from "react";
import type {
  CreateStayResponse,
  ServiceRequest,
  StayRecord,
  UserRole,
  VenueTableResource
} from "../../types/domain";
import {
  ApiClientError,
  createStaffStay,
  endStaffStay,
  getStaffRooms,
  getStaffStays,
  getStayRequests
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import StatusBadge from "../../components/shared/StatusBadge";
import ConfirmDialog from "../../components/shared/ConfirmDialog";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface StaysPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
}

function formatDateTime(iso: string): string {
  try {
    return new Date(iso).toLocaleString([], {
      day: "2-digit",
      month: "short",
      hour: "2-digit",
      minute: "2-digit"
    });
  } catch {
    return iso;
  }
}

function formatSpacedCode(code: string): string {
  if (code.length === 6) return `${code.slice(0, 3)} ${code.slice(3)}`;
  return code;
}

function defaultDateTimeInput(offsetHours: number): string {
  const d = new Date(Date.now() + offsetHours * 3600_000);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export default function StaysPage({ venueId, venueName, roles }: StaysPageProps) {
  const canManage = roles.some((r) =>
    ["SUPERVISOR", "VENUE_MANAGER", "TENANT_ADMIN"].includes(r)
  );

  const [stays, setStays] = useState<StayRecord[]>([]);
  const [rooms, setRooms] = useState<VenueTableResource[]>([]);
  const [statusFilter, setStatusFilter] = useState<"ALL" | "ACTIVE" | "ENDED">("ALL");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");

  // New Stay dialog
  const [createOpen, setCreateOpen] = useState(false);
  const [resourceId, setResourceId] = useState("");
  const [guestName, setGuestName] = useState("");
  const [bookingRef, setBookingRef] = useState("");
  const [checkInAt, setCheckInAt] = useState(() => defaultDateTimeInput(0));
  const [checkOutAt, setCheckOutAt] = useState(() => defaultDateTimeInput(24));
  const [formError, setFormError] = useState("");
  const [creating, setCreating] = useState(false);

  // One-time code result panel
  const [createdStay, setCreatedStay] = useState<CreateStayResponse | null>(null);
  const [copiedCode, setCopiedCode] = useState(false);
  const [ackGiven, setAckGiven] = useState(false);

  // End stay confirm
  const [endTarget, setEndTarget] = useState<StayRecord | null>(null);
  const [ending, setEnding] = useState(false);

  // View requests modal
  const [requestsTarget, setRequestsTarget] = useState<StayRecord | null>(null);
  const [stayRequests, setStayRequests] = useState<ServiceRequest[]>([]);
  const [loadingReqs, setLoadingReqs] = useState(false);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [stayList, roomList] = await Promise.all([
        getStaffStays(venueId, statusFilter === "ALL" ? undefined : statusFilter),
        getStaffRooms(venueId)
      ]);
      setStays(stayList);
      setRooms(roomList);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load stays." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId, statusFilter]);

  useEffect(() => {
    if (canManage) loadData();
    else setLoading(false);
  }, [canManage, loadData]);

  const occupiedRoomIds = new Set(
    stays.filter((s) => s.status === "ACTIVE").map((s) => s.resourceId)
  );
  const availableRooms = rooms.filter((r) => !occupiedRoomIds.has(r.id));

  async function handleCreateStay(e: React.FormEvent) {
    e.preventDefault();
    setFormError("");
    if (!resourceId) {
      setFormError("Select an available room.");
      return;
    }
    if (!guestName.trim()) {
      setFormError("Enter the guest name.");
      return;
    }
    if (new Date(checkOutAt).getTime() <= new Date(checkInAt).getTime()) {
      setFormError("Check-out must be after check-in.");
      return;
    }
    setCreating(true);
    try {
      const res = await createStaffStay({
        venueId,
        resourceId,
        guestName: guestName.trim(),
        bookingRef: bookingRef.trim() || undefined,
        checkInAt: new Date(checkInAt).toISOString(),
        checkOutAt: new Date(checkOutAt).toISOString()
      });
      setCreateOpen(false);
      setCreatedStay(res);
      setCopiedCode(false);
      setAckGiven(false);
      setResourceId("");
      setGuestName("");
      setBookingRef("");
      await loadData();
    } catch (err) {
      if (err instanceof ApiClientError) setFormError(err.errorData.message);
      else setFormError("Could not create stay.");
    } finally {
      setCreating(false);
    }
  }

  async function handleConfirmEndStay() {
    if (!endTarget) return;
    setEnding(true);
    setError(null);
    try {
      await endStaffStay(endTarget.stayId);
      setSuccessMsg(
        `Stay ended for ${endTarget.roomName}. Guest sessions closed and open requests cancelled.`
      );
      setEndTarget(null);
      await loadData();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Could not end stay." });
      }
      setEndTarget(null);
    } finally {
      setEnding(false);
    }
  }

  async function handleViewRequests(stay: StayRecord) {
    setRequestsTarget(stay);
    setLoadingReqs(true);
    try {
      const list = await getStayRequests(stay.stayId);
      setStayRequests(list);
    } catch {
      setStayRequests([]);
    } finally {
      setLoadingReqs(false);
    }
  }

  async function handleCopyCode(code: string) {
    try {
      await navigator.clipboard.writeText(code);
      setCopiedCode(true);
    } catch {
      setCopiedCode(true);
    }
  }

  if (!canManage || error?.status === 403) {
    return (
      <AccessDeniedState
        message={
          error?.message ||
          "Supervisor, Venue Manager or Tenant Admin permission is required to manage stays."
        }
      />
    );
  }

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Stays (Reception) — {venueName}</h2>
          <p className="muted">
            Create hotel stays, issue one-time 6-digit stay codes, and end stays at check-out.
          </p>
        </div>

        <div className="vn-toolbar-actions">
          <select
            aria-label="Filter stays by status"
            className="vn-touch-target"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value as "ALL" | "ACTIVE" | "ENDED")}
          >
            <option value="ALL">All stays</option>
            <option value="ACTIVE">Active</option>
            <option value="ENDED">Ended</option>
          </select>
          <button
            type="button"
            className="primary-button vn-touch-target"
            onClick={() => {
              setFormError("");
              setResourceId(availableRooms[0]?.id || "");
              setCheckInAt(defaultDateTimeInput(0));
              setCheckOutAt(defaultDateTimeInput(24));
              setCreateOpen(true);
            }}
          >
            New stay
          </button>
        </div>
      </div>

      {successMsg && (
        <Alert type="success" message={successMsg} onDismiss={() => setSuccessMsg("")} />
      )}
      {error && (
        <Alert
          type="error"
          message={error.message}
          traceId={error.traceId}
          actionLabel="Retry"
          onAction={loadData}
        />
      )}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading stays…" />
      ) : stays.length === 0 ? (
        <EmptyState
          title="No stays found"
          message="Create a new stay when a guest checks in."
          icon="🏨"
        />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Room</th>
                <th>Guest</th>
                <th>Check-in / Check-out</th>
                <th>Status</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {stays.map((st) => (
                <tr key={st.stayId}>
                  <td>
                    <strong>{st.roomName}</strong>
                    {st.bookingRef && <div className="muted">{st.bookingRef}</div>}
                  </td>
                  <td>
                    {st.guestName}
                    {st.status === "ACTIVE" && (
                      <div className="muted">{st.activeSessionCount}/4 devices</div>
                    )}
                  </td>
                  <td>
                    <div>{formatDateTime(st.checkInAt)}</div>
                    <div className="muted">to {formatDateTime(st.checkOutAt)}</div>
                  </td>
                  <td>
                    <StatusBadge status={st.status} />
                  </td>
                  <td>
                    <div className="vn-row-actions">
                      <button
                        type="button"
                        className="secondary-button vn-touch-target"
                        onClick={() => handleViewRequests(st)}
                      >
                        View requests ({st.openRequestCount})
                      </button>
                      {st.status === "ACTIVE" && (
                        <button
                          type="button"
                          className="danger-button vn-touch-target"
                          onClick={() => setEndTarget(st)}
                        >
                          End stay
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* New Stay Dialog */}
      <Modal
        isOpen={createOpen}
        onClose={() => (creating ? null : setCreateOpen(false))}
        title="New stay"
      >
        <form onSubmit={handleCreateStay} className="vn-stack" noValidate>
          <div className="vn-field">
            <label htmlFor="stay-room">Room</label>
            <select
              id="stay-room"
              className="vn-touch-target"
              value={resourceId}
              onChange={(e) => setResourceId(e.target.value)}
              disabled={creating}
            >
              {availableRooms.length === 0 ? (
                <option value="">No rooms available</option>
              ) : (
                availableRooms.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.displayName} {r.spaceName ? `(${r.spaceName})` : ""}
                  </option>
                ))
              )}
            </select>
          </div>

          <div className="vn-field">
            <label htmlFor="stay-guest">Guest name</label>
            <input
              id="stay-guest"
              type="text"
              className="vn-touch-target"
              value={guestName}
              onChange={(e) => setGuestName(e.target.value)}
              placeholder="e.g. Meera Krishnan"
              disabled={creating}
            />
          </div>

          <div className="vn-field">
            <label htmlFor="stay-ref">Booking reference (optional)</label>
            <input
              id="stay-ref"
              type="text"
              className="vn-touch-target"
              value={bookingRef}
              onChange={(e) => setBookingRef(e.target.value)}
              placeholder="e.g. BK-9040"
              disabled={creating}
            />
          </div>

          <div className="vn-two-col">
            <div className="vn-field">
              <label htmlFor="stay-checkin">Check-in</label>
              <input
                id="stay-checkin"
                type="datetime-local"
                className="vn-touch-target"
                value={checkInAt}
                onChange={(e) => setCheckInAt(e.target.value)}
                disabled={creating}
              />
            </div>
            <div className="vn-field">
              <label htmlFor="stay-checkout">Check-out</label>
              <input
                id="stay-checkout"
                type="datetime-local"
                className="vn-touch-target"
                value={checkOutAt}
                onChange={(e) => setCheckOutAt(e.target.value)}
                disabled={creating}
              />
            </div>
          </div>

          {formError && <Alert type="error" message={formError} />}

          <div className="vn-confirm-actions">
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={() => setCreateOpen(false)}
              disabled={creating}
            >
              Cancel
            </button>
            <button
              type="submit"
              className="primary-button vn-touch-target"
              disabled={creating || availableRooms.length === 0}
            >
              {creating ? "Creating…" : "Create stay"}
            </button>
          </div>
        </form>
      </Modal>

      {/* One-time Stay Code Result Panel */}
      <Modal
        isOpen={Boolean(createdStay)}
        onClose={() => {
          if (ackGiven) setCreatedStay(null);
        }}
        title="Stay created"
      >
        {createdStay && (
          <div className="vn-stack">
            <p className="muted">
              Room: <strong>{createdStay.roomName}</strong>
            </p>
            <div className="vn-stay-code-panel" role="region" aria-label="One-time stay code">
              <div className="muted">Stay code:</div>
              <div className="vn-stay-code-big">{formatSpacedCode(createdStay.stayCode)}</div>
              <p className="muted">This code is shown only once.</p>
            </div>

            <div className="vn-row-actions">
              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => handleCopyCode(createdStay.stayCode)}
              >
                {copiedCode ? "Copied" : "Copy"}
              </button>
              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => window.print()}
              >
                Print slip
              </button>
            </div>

            <label className="vn-checkbox-row">
              <input
                type="checkbox"
                checked={ackGiven}
                onChange={(e) => setAckGiven(e.target.checked)}
              />
              <span>I have given the code to the guest.</span>
            </label>

            <button
              type="button"
              className="primary-button vn-touch-target"
              disabled={!ackGiven}
              onClick={() => setCreatedStay(null)}
            >
              Close
            </button>
          </div>
        )}
      </Modal>

      {/* End Stay Confirm Dialog */}
      <ConfirmDialog
        isOpen={Boolean(endTarget)}
        title="End stay?"
        message={
          endTarget
            ? `End the stay for ${endTarget.roomName}? The guest will be signed out and open requests will be cancelled.`
            : ""
        }
        confirmLabel="End stay"
        cancelLabel="Keep stay"
        variant="danger"
        isBusy={ending}
        onClose={() => setEndTarget(null)}
        onConfirm={handleConfirmEndStay}
      />

      {/* View Stay Requests Modal */}
      <Modal
        isOpen={Boolean(requestsTarget)}
        onClose={() => setRequestsTarget(null)}
        title={requestsTarget ? `Requests — ${requestsTarget.roomName}` : "Stay requests"}
        maxWidth="540px"
      >
        {loadingReqs ? (
          <LoadingSkeleton rows={3} message="Loading requests…" />
        ) : stayRequests.length === 0 ? (
          <EmptyState title="No requests" message="This stay has no service requests." icon="📋" />
        ) : (
          <div className="vn-stack">
            {stayRequests.map((r) => (
              <div key={r.requestId} className="vn-order-history-card">
                <div className="vn-order-status-row">
                  <strong>{r.typeName}</strong>
                  <StatusBadge status={r.status} />
                </div>
                {r.note && <p className="muted">{r.note}</p>}
                <div className="muted">
                  Team: {r.assignedTeam} {r.assignedToName ? `· ${r.assignedToName}` : "· Unassigned"}
                </div>
              </div>
            ))}
          </div>
        )}
      </Modal>
    </div>
  );
}
