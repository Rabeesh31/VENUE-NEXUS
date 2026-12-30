import { useCallback, useEffect, useState } from "react";
import type { StaffTaskItem } from "../../types/domain";
import {
  ApiClientError,
  getStaffTasks,
  transitionStaffTask,
  updateStaffAvailability
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import StatusBadge from "../../components/shared/StatusBadge";

interface TaskQueuePageProps {
  venueId: string;
  venueName: string;
}

function formatDueText(dueAt: string): { text: string; overdue: boolean } {
  const diffMin = Math.round((new Date(dueAt).getTime() - Date.now()) / 60_000);
  if (diffMin < 0) return { text: `Overdue ${Math.abs(diffMin)} min`, overdue: true };
  return { text: `Due in ${diffMin} min`, overdue: false };
}

export default function TaskQueuePage({ venueId, venueName }: TaskQueuePageProps) {
  const [tasks, setTasks] = useState<StaffTaskItem[]>([]);
  const [onDuty, setOnDuty] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [busyId, setBusyId] = useState<string | null>(null);
  const [dutyBusy, setDutyBusy] = useState(false);
  const [liveMessage, setLiveMessage] = useState("");
  const [deptFilter, setDeptFilter] = useState("ALL");
  const [search, setSearch] = useState("");
  const [isOffline, setIsOffline] = useState(
    typeof navigator !== "undefined" ? !navigator.onLine : false
  );

  useEffect(() => {
    const onOnline = () => setIsOffline(false);
    const onOffline = () => setIsOffline(true);
    window.addEventListener("online", onOnline);
    window.addEventListener("offline", onOffline);
    return () => {
      window.removeEventListener("online", onOnline);
      window.removeEventListener("offline", onOffline);
    };
  }, []);

  const loadTasks = useCallback(async (silent = false) => {
    if (!silent) setLoading(true);
    try {
      const res = await getStaffTasks(venueId);
      setTasks(res.tasks);
      setOnDuty(res.onDuty);
      if (!silent) setError("");
    } catch (err) {
      if (!silent) {
        if (err instanceof ApiClientError) setError(err.errorData.message);
        else setError("Could not load task queue.");
      }
    } finally {
      if (!silent) setLoading(false);
    }
  }, [venueId]);

  useEffect(() => {
    loadTasks(false);
    const timer = window.setInterval(() => loadTasks(true), 5000);
    return () => window.clearInterval(timer);
  }, [loadTasks]);

  async function handleToggleDuty() {
    setDutyBusy(true);
    setError("");
    try {
      const res = await updateStaffAvailability(!onDuty);
      setOnDuty(res.onDuty);
      setLiveMessage(
        res.onDuty
          ? "You will receive tasks while On duty."
          : "You are now Off duty."
      );
    } catch (err) {
      if (err instanceof ApiClientError) setError(err.errorData.message);
      else setError("Could not update availability.");
    } finally {
      setDutyBusy(false);
    }
  }

  async function handleAction(task: StaffTaskItem, action: "accept" | "start" | "complete") {
    setBusyId(task.taskId);
    setError("");
    try {
      const updated = await transitionStaffTask(task.taskId, action, task.version);
      setTasks((prev) => prev.map((t) => (t.taskId === task.taskId ? updated : t)));
      setLiveMessage(`${task.room} ${task.type} marked ${updated.status.replace("_", " ")}.`);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.errorData.message);
        if (err.errorData.status === 409) {
          await loadTasks(true);
        }
      } else {
        setError("Could not update task.");
      }
    } finally {
      setBusyId(null);
    }
  }

  const filtered = tasks.filter((t) => {
    if (t.status === "CANCELLED") return false;
    if (deptFilter !== "ALL" && t.department !== deptFilter) return false;
    if (search.trim()) {
      const q = search.toLowerCase();
      return (
        t.room.toLowerCase().includes(q) ||
        t.type.toLowerCase().includes(q) ||
        (t.note || "").toLowerCase().includes(q)
      );
    }
    return true;
  });

  const colNew = filtered.filter((t) => t.status === "NEW" || t.status === "REOPENED");
  const colInProgress = filtered.filter(
    (t) => t.status === "ACCEPTED" || t.status === "IN_PROGRESS"
  );
  const colDone = filtered.filter((t) => t.status === "DONE" || t.status === "CONFIRMED");

  const renderCard = (t: StaffTaskItem) => {
    const due = formatDueText(t.dueAt);
    return (
      <article key={t.taskId} className={`panel-card vn-task-card ${due.overdue ? "is-overdue" : ""}`}>
        <div className="vn-order-status-row">
          <strong>{t.room} · {t.type}</strong>
          {t.priority === "HIGH" && <StatusBadge status="HIGH" />}
        </div>

        {t.note && <p className="muted">{t.note}</p>}

        <div className="vn-task-meta">
          <span className={due.overdue ? "vn-text-danger" : "muted"}>
            <span aria-hidden="true">{due.overdue ? "⚠ " : "⏱ "}</span>
            {due.text}
          </span>
          <StatusBadge status={t.status} />
        </div>

        {t.unassigned ? (
          <div className="vn-unassigned-tag">Unassigned — take it</div>
        ) : (
          <div className="muted">Assigned to: {t.assignedToName || "Staff"}</div>
        )}

        <div className="vn-confirm-actions">
          {(t.status === "NEW" || t.status === "REOPENED") && (
            <button
              type="button"
              className="primary-button vn-touch-target"
              disabled={busyId === t.taskId}
              onClick={() => handleAction(t, "accept")}
            >
              Accept
            </button>
          )}
          {t.status === "ACCEPTED" && (
            <button
              type="button"
              className="primary-button vn-touch-target"
              disabled={busyId === t.taskId}
              onClick={() => handleAction(t, "start")}
            >
              Start
            </button>
          )}
          {t.status === "IN_PROGRESS" && (
            <button
              type="button"
              className="primary-button vn-touch-target"
              disabled={busyId === t.taskId}
              onClick={() => handleAction(t, "complete")}
            >
              Complete
            </button>
          )}
        </div>
      </article>
    );
  };

  return (
    <div className="vn-stack">
      <div className="vn-sr-only" aria-live="polite" aria-atomic="true">
        {liveMessage}
      </div>

      {isOffline && (
        <Alert type="warning" message="You are offline. Showing the last list." />
      )}

      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Task Queue — {venueName}</h2>
          <p className="muted">
            {onDuty ? "You will receive tasks while On duty." : "Switch On duty to receive automatic assignments."}
          </p>
        </div>

        <div className="vn-toolbar-actions">
          <label className="vn-toggle-label panel-card vn-duty-toggle" htmlFor="staff-on-duty">
            <input
              id="staff-on-duty"
              type="checkbox"
              checked={onDuty}
              disabled={dutyBusy}
              onChange={handleToggleDuty}
            />
            <strong>{onDuty ? "On duty" : "Off duty"}</strong>
          </label>
          <button type="button" className="secondary-button vn-touch-target" onClick={() => loadTasks(false)}>
            Refresh
          </button>
        </div>
      </div>

      <div className="vn-filter-row">
        <label htmlFor="task-search" className="vn-sr-only">Search tasks</label>
        <input
          id="task-search"
          type="search"
          className="vn-touch-target"
          placeholder="Search room, type or note…"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
        />
        <select
          aria-label="Filter tasks by department"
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
      </div>

      {error && <Alert type="error" message={error} onDismiss={() => setError("")} />}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading tasks…" />
      ) : (
        <div className="vn-board-grid">
          <section className="vn-board-col" aria-label="New tasks">
            <h3 className="vn-subheading">New ({colNew.length})</h3>
            {colNew.length === 0 ? (
              <EmptyState title="No new tasks" message="New guest requests appear here." />
            ) : (
              colNew.map(renderCard)
            )}
          </section>

          <section className="vn-board-col" aria-label="In progress tasks">
            <h3 className="vn-subheading">In progress ({colInProgress.length})</h3>
            {colInProgress.length === 0 ? (
              <EmptyState title="Nothing in progress" message="Accepted tasks appear here." />
            ) : (
              colInProgress.map(renderCard)
            )}
          </section>

          <section className="vn-board-col" aria-label="Done today tasks">
            <h3 className="vn-subheading">Done today ({colDone.length})</h3>
            {colDone.length === 0 ? (
              <EmptyState title="No completed tasks" message="Completed tasks appear here." />
            ) : (
              colDone.map(renderCard)
            )}
          </section>
        </div>
      )}
    </div>
  );
}
