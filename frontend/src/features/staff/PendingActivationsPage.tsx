import { useCallback, useEffect, useRef, useState } from "react";
import type { PendingTableActivation, RejectReason } from "../../types/domain";
import {
  ApiClientError,
  confirmTableActivation,
  getPendingTableActivations,
  rejectTableActivation
} from "../../services/apiClient";
import { formatRelativeTime } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import StatusBadge from "../../components/shared/StatusBadge";
import Modal from "../../components/shared/Modal";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface PendingActivationsPageProps {
  venueId: string;
  venueName: string;
  pollIntervalMs?: number;
}

const REJECT_REASONS: Array<{ value: RejectReason; label: string }> = [
  { value: "WRONG_TABLE", label: "Wrong table" },
  { value: "NOT_PRESENT", label: "Not present" },
  { value: "OTHER", label: "Other" }
];

export default function PendingActivationsPage({
  venueId,
  venueName,
  pollIntervalMs = 5000
}: PendingActivationsPageProps) {
  const [requests, setRequests] = useState<PendingTableActivation[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [busyId, setBusyId] = useState<string | null>(null);

  const [autoRefresh, setAutoRefresh] = useState(true);
  const [soundEnabled, setSoundEnabled] = useState(false);
  const [announcement, setAnnouncement] = useState("");

  // Reject dialog state
  const [rejectTarget, setRejectTarget] = useState<PendingTableActivation | null>(null);
  const [rejectReason, setRejectReason] = useState<RejectReason>("WRONG_TABLE");
  const [rejectNote, setRejectNote] = useState("");
  const [rejectError, setRejectError] = useState("");

  const knownRequestedIdsRef = useRef<Set<string>>(new Set());
  const initialLoadRef = useRef(true);

  const playChime = useCallback(() => {
    try {
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (!AudioCtx) return;
      const ctx = new AudioCtx();
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "sine";
      osc.frequency.value = 660;
      gain.gain.value = 0.05;
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      osc.stop(ctx.currentTime + 0.15);
    } catch {
      // Ignore audio failures in unsupported environments
    }
  }, []);

  const loadPending = useCallback(
    async (silent = false) => {
      if (!silent) setLoading(true);
      setError(null);
      try {
        const list = await getPendingTableActivations(venueId);
        setRequests(list);

        const activeIds = list.filter((r) => r.status === "REQUESTED").map((r) => r.sessionId);
        if (!initialLoadRef.current) {
          const newCount = activeIds.filter((id) => !knownRequestedIdsRef.current.has(id)).length;
          if (newCount > 0) {
            setAnnouncement(
              `${newCount} new table activation ${newCount === 1 ? "request" : "requests"} received.`
            );
            if (soundEnabled) playChime();
          }
        }
        knownRequestedIdsRef.current = new Set(activeIds);
        initialLoadRef.current = false;
      } catch (err) {
        if (err instanceof ApiClientError) {
          setError({
            status: err.errorData.status,
            message: err.errorData.message,
            traceId: err.errorData.traceId
          });
        } else {
          setError({ message: "Unable to load pending table activations." });
        }
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [venueId, soundEnabled, playChime]
  );

  useEffect(() => {
    initialLoadRef.current = true;
    knownRequestedIdsRef.current = new Set();
    loadPending(false);
  }, [loadPending]);

  useEffect(() => {
    if (!autoRefresh || rejectTarget) return;
    const timer = window.setInterval(() => {
      loadPending(true);
    }, pollIntervalMs);
    return () => window.clearInterval(timer);
  }, [autoRefresh, rejectTarget, pollIntervalMs, loadPending]);

  async function handleConfirm(item: PendingTableActivation) {
    setBusyId(item.sessionId);
    setError(null);
    setSuccessMsg("");
    try {
      await confirmTableActivation(item.sessionId, item.version);
      setRequests((prev) =>
        prev.map((r) =>
          r.sessionId === item.sessionId
            ? { ...r, status: "ALREADY_HANDLED", handledReason: "Already handled" }
            : r
        )
      );
      const msg = `${item.tableName} confirmed and activated.`;
      setSuccessMsg(msg);
      setAnnouncement(msg);
    } catch (err) {
      if (err instanceof ApiClientError) {
        if (err.errorData.code === "INVALID_TRANSITION" || err.errorData.status === 409) {
          const staleReason = err.errorData.message || "Already handled";
          setRequests((prev) =>
            prev.map((r) =>
              r.sessionId === item.sessionId
                ? {
                    ...r,
                    status: staleReason === "Expired" ? "EXPIRED" : "ALREADY_HANDLED",
                    handledReason: staleReason
                  }
                : r
            )
          );
          setAnnouncement(`${item.tableName}: ${staleReason}`);
        } else {
          setError({
            status: err.errorData.status,
            message: err.errorData.message,
            traceId: err.errorData.traceId
          });
        }
      } else {
        setError({ message: "Could not confirm this table activation." });
      }
    } finally {
      setBusyId(null);
    }
  }

  function openRejectModal(item: PendingTableActivation) {
    setRejectTarget(item);
    setRejectReason("WRONG_TABLE");
    setRejectNote("");
    setRejectError("");
  }

  async function handleRejectSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!rejectTarget) return;
    if (rejectReason === "OTHER" && !rejectNote.trim()) {
      setRejectError("Please provide a short note when selecting Other.");
      return;
    }

    setBusyId(rejectTarget.sessionId);
    setRejectError("");

    try {
      await rejectTableActivation(
        rejectTarget.sessionId,
        rejectTarget.version,
        rejectReason,
        rejectNote
      );
      setRequests((prev) =>
        prev.map((r) =>
          r.sessionId === rejectTarget.sessionId
            ? { ...r, status: "ALREADY_HANDLED", handledReason: "Rejected" }
            : r
        )
      );
      const msg = `Request for ${rejectTarget.tableName} rejected.`;
      setSuccessMsg(msg);
      setAnnouncement(msg);
      setRejectTarget(null);
    } catch (err) {
      if (err instanceof ApiClientError) {
        if (err.errorData.code === "INVALID_TRANSITION" || err.errorData.status === 409) {
          const staleReason = err.errorData.message || "Already handled";
          setRequests((prev) =>
            prev.map((r) =>
              r.sessionId === rejectTarget.sessionId
                ? {
                    ...r,
                    status: staleReason === "Expired" ? "EXPIRED" : "ALREADY_HANDLED",
                    handledReason: staleReason
                  }
                : r
            )
          );
          setRejectTarget(null);
          setError({ message: `${rejectTarget.tableName}: ${staleReason}`, traceId: err.errorData.traceId });
        } else {
          setRejectError(err.errorData.message);
        }
      } else {
        setRejectError("Could not reject this request.");
      }
    } finally {
      setBusyId(null);
    }
  }

  if (error?.status === 403) {
    return <AccessDeniedState message={error.message} />;
  }

  const pendingCount = requests.filter((r) => r.status === "REQUESTED").length;

  return (
    <section className="vn-feature-container" aria-label="Pending table activations">
      <div className="vn-feature-header">
        <div>
          <h2>
            Pending Table Activations{" "}
            <span className="vn-pill" aria-label={`${pendingCount} pending`}>
              {pendingCount}
            </span>
          </h2>
          <p className="muted">
            Confirm guests physically seated at <strong>{venueName}</strong>.
          </p>
        </div>

        <div className="vn-header-actions">
          <label className="vn-toggle-chip vn-touch-target">
            <input
              type="checkbox"
              checked={autoRefresh}
              onChange={(e) => setAutoRefresh(e.target.checked)}
            />
            <span>Auto-refresh (5s)</span>
          </label>
          <label className="vn-toggle-chip vn-touch-target">
            <input
              type="checkbox"
              checked={soundEnabled}
              onChange={(e) => setSoundEnabled(e.target.checked)}
            />
            <span>Sound alert</span>
          </label>
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={() => loadPending(false)}
          >
            Refresh
          </button>
        </div>
      </div>

      {/* Polite live region for automatic refresh announcements */}
      <div className="vn-sr-only" role="status" aria-live="polite" aria-atomic="true">
        {announcement}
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
          onAction={() => loadPending(false)}
          onDismiss={() => setError(null)}
        />
      )}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading pending table activations…" />
      ) : requests.length === 0 ? (
        <EmptyState
          title="No pending table requests"
          message="New guest check-in requests will appear here automatically."
          icon="🔔"
        />
      ) : (
        <>
          {/* Tablet & Desktop Table */}
          <div className="vn-table-wrapper vn-staff-table-desktop">
            <table className="vn-table" aria-label="Pending table activation requests">
              <thead>
                <tr>
                  <th scope="col">Table</th>
                  <th scope="col">Requested</th>
                  <th scope="col">Mobile</th>
                  <th scope="col">Status</th>
                  <th scope="col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {requests.map((item) => {
                  const isRequested = item.status === "REQUESTED";
                  const isBusy = busyId === item.sessionId;
                  const disabledReason =
                    item.status === "EXPIRED"
                      ? "Expired"
                      : item.handledReason || "Already handled";

                  return (
                    <tr key={item.sessionId}>
                      <td>
                        <strong>{item.tableName}</strong>
                      </td>
                      <td className="muted">{formatRelativeTime(item.requestedAt)}</td>
                      <td>
                        <code>{item.maskedMobile}</code>
                      </td>
                      <td>
                        <StatusBadge
                          status={item.status}
                          labelOverride={isRequested ? "Requested" : disabledReason}
                        />
                      </td>
                      <td>
                        {isRequested ? (
                          <div className="vn-row-actions">
                            <button
                              type="button"
                              className="primary-button vn-touch-target"
                              disabled={isBusy}
                              onClick={() => handleConfirm(item)}
                              aria-label={`Confirm ${item.tableName}`}
                            >
                              {isBusy ? "Confirming…" : "Confirm"}
                            </button>
                            <button
                              type="button"
                              className="secondary-button vn-touch-target"
                              disabled={isBusy}
                              onClick={() => openRejectModal(item)}
                              aria-label={`Reject ${item.tableName}`}
                            >
                              Reject
                            </button>
                          </div>
                        ) : (
                          <span className="muted" aria-label={`${item.tableName}: ${disabledReason}`}>
                            {disabledReason} (disabled)
                          </span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          {/* Mobile Card List (<= 599px) */}
          <div className="vn-staff-cards-mobile">
            {requests.map((item) => {
              const isRequested = item.status === "REQUESTED";
              const isBusy = busyId === item.sessionId;
              const disabledReason =
                item.status === "EXPIRED" ? "Expired" : item.handledReason || "Already handled";

              return (
                <article key={item.sessionId} className="vn-mobile-staff-card">
                  <div className="vn-mobile-staff-card-top">
                    <strong>{item.tableName}</strong>
                    <span className="muted">{formatRelativeTime(item.requestedAt)}</span>
                  </div>
                  <p className="muted">
                    <code>{item.maskedMobile}</code>
                  </p>
                  <StatusBadge
                    status={item.status}
                    labelOverride={isRequested ? "Requested" : disabledReason}
                  />
                  {isRequested ? (
                    <div className="vn-row-actions">
                      <button
                        type="button"
                        className="primary-button vn-touch-target"
                        disabled={isBusy}
                        onClick={() => handleConfirm(item)}
                        aria-label={`Confirm ${item.tableName}`}
                      >
                        {isBusy ? "Confirming…" : "Confirm"}
                      </button>
                      <button
                        type="button"
                        className="secondary-button vn-touch-target"
                        disabled={isBusy}
                        onClick={() => openRejectModal(item)}
                        aria-label={`Reject ${item.tableName}`}
                      >
                        Reject
                      </button>
                    </div>
                  ) : (
                    <p className="muted">{disabledReason}</p>
                  )}
                </article>
              );
            })}
          </div>
        </>
      )}

      {/* Reject Reason Dialog */}
      <Modal
        isOpen={Boolean(rejectTarget)}
        onClose={() => !busyId && setRejectTarget(null)}
        title={`Reject ${rejectTarget?.tableName || "request"}`}
        maxWidth="460px"
      >
        <form onSubmit={handleRejectSubmit} className="vn-form">
          {rejectError && <Alert type="error" message={rejectError} />}

          <fieldset className="vn-fieldset">
            <legend>Reason for rejection</legend>
            {REJECT_REASONS.map((r) => (
              <label key={r.value} className="vn-radio-option vn-touch-target">
                <input
                  type="radio"
                  name="rejectReason"
                  value={r.value}
                  checked={rejectReason === r.value}
                  onChange={() => setRejectReason(r.value)}
                />
                <span>{r.label}</span>
              </label>
            ))}
          </fieldset>

          <div className="vn-form-group">
            <label htmlFor="rejectNote">
              Additional note {rejectReason === "OTHER" && <span className="vn-required">*</span>}
            </label>
            <input
              id="rejectNote"
              type="text"
              className="vn-touch-target"
              placeholder="Optional note for audit log"
              value={rejectNote}
              onChange={(e) => setRejectNote(e.target.value)}
            />
          </div>

          <div className="vn-form-actions">
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={() => setRejectTarget(null)}
              disabled={Boolean(busyId)}
            >
              Cancel
            </button>
            <button
              type="submit"
              className="danger-button vn-touch-target"
              disabled={Boolean(busyId)}
            >
              {busyId ? "Rejecting…" : "Confirm Reject"}
            </button>
          </div>
        </form>
      </Modal>
    </section>
  );
}
