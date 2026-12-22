import { useCallback, useEffect, useState } from "react";
import type {
  AttentionItem,
  OpsAttentionResponse,
  RecoveryActionType,
  UserRole
} from "../../types/domain";
import {
  ApiClientError,
  closeTableSession,
  getOpsAttention,
  resendReceipt,
  resetStaffTicket,
  reverifyStaffPayment,
  runReconciliation
} from "../../services/apiClient";
import { formatRelativeTime } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import StatusBadge from "../../components/shared/StatusBadge";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface RecoveryPanelPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
}

const ACTION_LABELS: Record<RecoveryActionType, string> = {
  REVERIFY_PAYMENT: "Re-verify payment",
  RESEND_RECEIPT: "Resend receipt",
  RESET_TICKET: "Reset ticket",
  CLOSE_TABLE: "Close table"
};

export default function RecoveryPanelPage({
  venueId,
  venueName,
  roles
}: RecoveryPanelPageProps) {
  const canRecover = roles.some((r) =>
    ["SUPERVISOR", "VENUE_MANAGER", "TENANT_ADMIN"].includes(r)
  );

  const [data, setData] = useState<OpsAttentionResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [runningRecon, setRunningRecon] = useState(false);

  // Action dialog state
  const [dialogTarget, setDialogTarget] = useState<{
    item: AttentionItem;
    action: RecoveryActionType;
  } | null>(null);
  const [reason, setReason] = useState("");
  const [dialogError, setDialogError] = useState("");
  const [busyAction, setBusyAction] = useState(false);

  const loadAttention = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const resp = await getOpsAttention(venueId);
      setData(resp);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load recovery panel." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId]);

  useEffect(() => {
    if (canRecover) {
      loadAttention();
    } else {
      setLoading(false);
    }
  }, [canRecover, loadAttention]);

  async function handleRunReconciliation() {
    setRunningRecon(true);
    setError(null);
    setSuccessMsg("");
    try {
      const run = await runReconciliation(venueId);
      setSuccessMsg(
        `Reconciliation finished: ${run.status} (${run.checkedCount} checked, ${run.mismatchCount} mismatches).`
      );
      await loadAttention();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not run reconciliation." });
      }
    } finally {
      setRunningRecon(false);
    }
  }

  function openActionDialog(item: AttentionItem, action: RecoveryActionType) {
    setDialogTarget({ item, action });
    setReason("");
    setDialogError("");
  }

  async function handleConfirmAction() {
    if (!dialogTarget) return;
    const trimmed = reason.trim();
    if (trimmed.length < 3) {
      setDialogError("A reason (at least 3 characters) is required for audit logging.");
      return;
    }

    setBusyAction(true);
    setDialogError("");
    const { item, action } = dialogTarget;

    try {
      if (action === "REVERIFY_PAYMENT") {
        await reverifyStaffPayment(item.refId);
      } else if (action === "RESEND_RECEIPT") {
        if (!item.receiptId) {
          throw new Error("No receipt is available for this payment.");
        }
        await resendReceipt(item.receiptId);
      } else if (action === "RESET_TICKET") {
        await resetStaffTicket(item.refId, trimmed);
      } else if (action === "CLOSE_TABLE") {
        if (!item.sessionId) {
          throw new Error("No session ID found for this table.");
        }
        await closeTableSession(item.sessionId, trimmed);
      }

      setSuccessMsg("Done. This was recorded.");
      setDialogTarget(null);
      await loadAttention();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setDialogError(err.errorData.message);
      } else if (err instanceof Error) {
        setDialogError(err.message);
      } else {
        setDialogError("Recovery action failed.");
      }
    } finally {
      setBusyAction(false);
    }
  }

  if (!canRecover || error?.status === 403) {
    return (
      <AccessDeniedState
        message={
          error?.message ||
          "Supervisor, Venue Manager, or Tenant Admin permission is required for recovery actions."
        }
      />
    );
  }

  const lastRun = data?.lastReconciliation;

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Supervisor Recovery Panel — {venueName}</h2>
          <p className="muted">
            Resolve stuck payments, failed refunds, delayed tickets, and reconciliation mismatches.
          </p>
        </div>

        <div className="vn-toolbar-actions">
          <button
            type="button"
            className="primary-button vn-touch-target"
            disabled={runningRecon}
            onClick={handleRunReconciliation}
          >
            {runningRecon ? "Running…" : "Run reconciliation"}
          </button>
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={loadAttention}
          >
            Refresh
          </button>
        </div>
      </div>

      {lastRun && (
        <section className="panel-card" aria-label="Last reconciliation run">
          <div className="vn-page-toolbar">
            <div>
              <strong>Last reconciliation run: {lastRun.runDate}</strong>
              <p className="muted">
                Checked {lastRun.checkedCount} payments · {lastRun.mismatchCount} mismatches
                {lastRun.finishedAt ? ` · Finished ${formatRelativeTime(lastRun.finishedAt)}` : ""}
              </p>
            </div>
            <StatusBadge
              status={lastRun.status === "OK" ? "COMPLETED" : lastRun.status === "MISMATCH" ? "NEEDS_REVIEW" : lastRun.status}
              labelOverride={lastRun.status}
            />
          </div>
        </section>
      )}

      {successMsg && (
        <Alert type="success" message={successMsg} onDismiss={() => setSuccessMsg("")} />
      )}
      {error && (
        <Alert
          type="error"
          message={error.message}
          traceId={error.traceId}
          actionLabel="Retry"
          onAction={loadAttention}
        />
      )}

      <section className="vn-stack" aria-label="Needs attention">
        <h3 className="vn-subheading">Needs attention</h3>
        {loading ? (
          <LoadingSkeleton rows={4} message="Checking operational health…" />
        ) : !data || data.items.length === 0 ? (
          <EmptyState
            title="Everything looks healthy"
            message="No stuck payments, failed refunds, or delayed tickets require recovery."
          />
        ) : (
          <div className="vn-table-card">
            <table className="vn-table">
              <thead>
                <tr>
                  <th>Issue</th>
                  <th>Table</th>
                  <th>Age</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((item) => (
                  <tr key={item.id}>
                    <td>
                      <strong>{item.title}</strong>
                      <div className="muted">{item.subtitle}</div>
                    </td>
                    <td>{item.resourceName}</td>
                    <td>{item.ageMinutes} min</td>
                    <td>
                      <div className="vn-row-actions">
                        {item.allowedActions.map((action) => (
                          <button
                            key={action}
                            type="button"
                            className={`${
                              action === "CLOSE_TABLE" ? "danger-outline-button" : "secondary-button"
                            } vn-touch-target`}
                            onClick={() => openActionDialog(item, action)}
                          >
                            {ACTION_LABELS[action]}
                          </button>
                        ))}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {data && data.history.length > 0 && (
        <section className="panel-card" aria-label="Recovery audit history">
          <h3 className="vn-subheading">Recovery audit history</h3>
          <ul className="vn-timeline">
            {data.history.map((h) => (
              <li key={h.id} className="vn-timeline-item">
                <div className="vn-timeline-title">
                  <strong>{h.action.replace(/_/g, " ")}</strong> · {h.targetLabel}{" "}
                  <span className="muted">
                    by {h.actorName} · {formatRelativeTime(h.at)}
                  </span>
                </div>
                <div className="muted">Reason: {h.reason}</div>
              </li>
            ))}
          </ul>
        </section>
      )}

      {/* Confirm Recovery Action Dialog */}
      <Modal
        isOpen={Boolean(dialogTarget)}
        onClose={() => (busyAction ? null : setDialogTarget(null))}
        title={dialogTarget ? ACTION_LABELS[dialogTarget.action] : "Confirm recovery"}
        role={dialogTarget?.action === "CLOSE_TABLE" ? "alertdialog" : "dialog"}
      >
        {dialogTarget && (
          <div className="vn-stack">
            <p className="muted">
              Target: <strong>{dialogTarget.item.title}</strong>
            </p>
            {dialogTarget.action === "CLOSE_TABLE" && (
              <Alert
                type="warning"
                message="Closing the table ends the session. Unpaid orders stay on the bill for staff."
              />
            )}
            {dialogError && <Alert type="error" message={dialogError} />}

            <div className="vn-field">
              <label htmlFor="recovery-reason-input">Reason (required for audit log)</label>
              <textarea
                id="recovery-reason-input"
                rows={3}
                maxLength={200}
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                placeholder="Enter reason for this recovery action…"
                disabled={busyAction}
              />
            </div>

            <div className="vn-confirm-actions">
              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => setDialogTarget(null)}
                disabled={busyAction}
              >
                Cancel
              </button>
              <button
                type="button"
                className={`${
                  dialogTarget.action === "CLOSE_TABLE" ? "danger-button" : "primary-button"
                } vn-touch-target`}
                onClick={handleConfirmAction}
                disabled={busyAction}
              >
                {busyAction ? "Recording…" : `Confirm ${ACTION_LABELS[dialogTarget.action]}`}
              </button>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
}
