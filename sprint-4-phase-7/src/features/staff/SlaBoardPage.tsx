import { useCallback, useEffect, useState } from "react";
import type {
  OnDutyStaffOption,
  SlaBoardResponse,
  SlaBoardRow,
  UserRole
} from "../../types/domain";
import {
  ApiClientError,
  getOnDutyStaff,
  getSlaBoard,
  reassignStaffRequest,
  updateRequestPriority
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import StatusBadge from "../../components/shared/StatusBadge";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface SlaBoardPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
}

export default function SlaBoardPage({ venueId, venueName, roles }: SlaBoardPageProps) {
  const canView = roles.some((r) =>
    ["SUPERVISOR", "VENUE_MANAGER", "TENANT_ADMIN"].includes(r)
  );

  const [board, setBoard] = useState<SlaBoardResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [deptFilter, setDeptFilter] = useState("ALL");
  const [breachedOnly, setBreachedOnly] = useState(false);

  // Reassign modal
  const [reassignTarget, setReassignTarget] = useState<SlaBoardRow | null>(null);
  const [staffOptions, setStaffOptions] = useState<OnDutyStaffOption[]>([]);
  const [selectedUserId, setSelectedUserId] = useState("");
  const [reassignBusy, setReassignBusy] = useState(false);

  // Details modal
  const [detailTarget, setDetailTarget] = useState<SlaBoardRow | null>(null);

  const loadBoard = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await getSlaBoard(venueId);
      setBoard(data);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Unable to load SLA board." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId]);

  useEffect(() => {
    if (canView) loadBoard();
    else setLoading(false);
  }, [canView, loadBoard]);

  async function openReassign(row: SlaBoardRow) {
    setReassignTarget(row);
    const list = await getOnDutyStaff(row.department).catch(() => []);
    setStaffOptions(list);
    setSelectedUserId(list.find((s) => s.onDuty)?.userId || list[0]?.userId || "");
  }

  async function handleConfirmReassign() {
    if (!reassignTarget || !selectedUserId) return;
    setReassignBusy(true);
    try {
      await reassignStaffRequest(reassignTarget.requestId, selectedUserId);
      setSuccessMsg(`Reassigned ${reassignTarget.room} (${reassignTarget.type}).`);
      setReassignTarget(null);
      await loadBoard();
    } catch (err) {
      if (err instanceof ApiClientError) setError({ message: err.errorData.message, traceId: err.errorData.traceId });
    } finally {
      setReassignBusy(false);
    }
  }

  async function handleRaisePriority(row: SlaBoardRow) {
    try {
      await updateRequestPriority(row.requestId, "HIGH");
      setSuccessMsg(`Raised priority for ${row.room} (${row.type}) to HIGH.`);
      await loadBoard();
    } catch (err) {
      if (err instanceof ApiClientError) setError({ message: err.errorData.message, traceId: err.errorData.traceId });
    }
  }

  if (!canView || error?.status === 403) {
    return <AccessDeniedState message="Supervisor, Venue Manager or Tenant Admin permission is required to view the SLA board." />;
  }

  const rows = (board?.rows || []).filter((r) => {
    if (deptFilter !== "ALL" && r.department !== deptFilter) return false;
    if (breachedOnly && r.level === "NONE" && r.remainingMinutes >= 0) return false;
    return true;
  });

  const overdueCount = board?.tiles.breached || 0;

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">SLA Board — {venueName}</h2>
          <p className="muted">Sorted by risk. Monitor breaches, reassign staff, and escalate overdue requests.</p>
        </div>
        <button type="button" className="secondary-button vn-touch-target" onClick={loadBoard}>
          Refresh
        </button>
      </div>

      {overdueCount > 0 && (
        <Alert
          type="error"
          message={`${overdueCount} ${overdueCount === 1 ? "request is" : "requests are"} overdue`}
        />
      )}
      {successMsg && <Alert type="success" message={successMsg} onDismiss={() => setSuccessMsg("")} />}
      {error && <Alert type="error" message={error.message} traceId={error.traceId} actionLabel="Retry" onAction={loadBoard} />}

      {board && (
        <div className="vn-kpi-grid">
          <div className="panel-card vn-kpi-card">
            <span className="muted">Open</span>
            <strong>{board.tiles.open}</strong>
          </div>
          <div className="panel-card vn-kpi-card">
            <span className="muted">Due soon (&lt;10 min)</span>
            <strong>{board.tiles.dueSoon}</strong>
          </div>
          <div className="panel-card vn-kpi-card">
            <span className="muted">Breached</span>
            <strong className={board.tiles.breached > 0 ? "vn-text-danger" : ""}>{board.tiles.breached}</strong>
          </div>
          <div className="panel-card vn-kpi-card">
            <span className="muted">Unassigned</span>
            <strong>{board.tiles.unassigned}</strong>
          </div>
        </div>
      )}

      <div className="vn-filter-row">
        <select
          aria-label="Filter by department"
          className="vn-touch-target"
          value={deptFilter}
          onChange={(e) => setDeptFilter(e.target.value)}
        >
          <option value="ALL">All departments</option>
          <option value="Housekeeping">Housekeeping</option>
          <option value="Maintenance">Maintenance</option>
          <option value="Room service">Room service</option>
          <option value="Amenities">Amenities</option>
        </select>
        <label className="vn-checkbox-row" htmlFor="sla-breached-only">
          <input
            id="sla-breached-only"
            type="checkbox"
            checked={breachedOnly}
            onChange={(e) => setBreachedOnly(e.target.checked)}
          />
          <span>Breached only</span>
        </label>
      </div>

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading SLA board…" />
      ) : rows.length === 0 ? (
        <EmptyState title="No matching requests" message="All open requests are within SLA filters." icon="✓" />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Room</th>
                <th>Type</th>
                <th>Assigned to</th>
                <th>Status</th>
                <th>Remaining</th>
                <th>Level</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.requestId}>
                  <td><strong>{row.room}</strong></td>
                  <td>
                    {row.type}
                    {row.priority === "HIGH" && <div><StatusBadge status="HIGH" /></div>}
                  </td>
                  <td>{row.assignedTo || "Unassigned"}</td>
                  <td><StatusBadge status={row.status} /></td>
                  <td className={row.remainingMinutes < 0 ? "vn-text-danger" : ""}>
                    {row.remainingMinutes < 0
                      ? `Overdue ${Math.abs(row.remainingMinutes)} min`
                      : `${row.remainingMinutes} min`}
                  </td>
                  <td><StatusBadge status={row.level} /></td>
                  <td>
                    <div className="vn-row-actions">
                      <button type="button" className="secondary-button vn-touch-target" onClick={() => openReassign(row)}>
                        Reassign
                      </button>
                      {row.priority !== "HIGH" && (
                        <button type="button" className="secondary-button vn-touch-target" onClick={() => handleRaisePriority(row)}>
                          Raise priority
                        </button>
                      )}
                      <button type="button" className="secondary-button vn-touch-target" onClick={() => setDetailTarget(row)}>
                        Open details
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <Modal isOpen={Boolean(reassignTarget)} onClose={() => setReassignTarget(null)} title="Reassign request">
        {reassignTarget && (
          <div className="vn-stack">
            <p className="muted">
              {reassignTarget.room} · {reassignTarget.type} ({reassignTarget.department})
            </p>
            <div className="vn-field">
              <label htmlFor="reassign-select">Staff member</label>
              <select
                id="reassign-select"
                className="vn-touch-target"
                value={selectedUserId}
                onChange={(e) => setSelectedUserId(e.target.value)}
              >
                {staffOptions.map((s) => (
                  <option key={s.userId} value={s.userId}>
                    {s.name} ({s.onDuty ? "On duty" : "Off duty"} · {s.openTaskCount} open)
                  </option>
                ))}
              </select>
            </div>
            <div className="vn-confirm-actions">
              <button type="button" className="secondary-button vn-touch-target" onClick={() => setReassignTarget(null)}>
                Cancel
              </button>
              <button type="button" className="primary-button vn-touch-target" disabled={reassignBusy || !selectedUserId} onClick={handleConfirmReassign}>
                {reassignBusy ? "Assigning…" : "Reassign"}
              </button>
            </div>
          </div>
        )}
      </Modal>

      <Modal isOpen={Boolean(detailTarget)} onClose={() => setDetailTarget(null)} title="Request details">
        {detailTarget && (
          <div className="vn-stack">
            <p><strong>Room:</strong> {detailTarget.room}</p>
            <p><strong>Service:</strong> {detailTarget.type} ({detailTarget.department})</p>
            <p><strong>Assigned to:</strong> {detailTarget.assignedTo || "Unassigned"}</p>
            <p><strong>Note:</strong> {detailTarget.note || "No note"}</p>
            <p><strong>SLA Level:</strong> {detailTarget.level}</p>
            <button type="button" className="secondary-button vn-touch-target" onClick={() => setDetailTarget(null)}>
              Close
            </button>
          </div>
        )}
      </Modal>
    </div>
  );
}
