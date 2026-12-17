import { useCallback, useEffect, useState } from "react";
import type { StaffRefundDetail, StaffRefundSummary, UserRole } from "../../types/domain";
import {
  ApiClientError,
  approveStaffRefund,
  getStaffRefundDetail,
  getStaffRefunds,
  rejectStaffRefund
} from "../../services/apiClient";
import { formatInrFromPaise, formatRelativeTime } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import StatusBadge from "../../components/shared/StatusBadge";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface RefundsPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
  currentUserId: string;
  initialRefundId?: string | null;
  onRefundOpened?: () => void;
}

export default function RefundsPage({
  venueId,
  venueName,
  roles,
  currentUserId,
  initialRefundId = null,
  onRefundOpened
}: RefundsPageProps) {
  const canApprove = roles.some((r) => ["VENUE_MANAGER", "TENANT_ADMIN"].includes(r));

  const [tab, setTab] = useState<"REQUESTED" | "ALL">("REQUESTED");
  const [refunds, setRefunds] = useState<StaffRefundSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [busyId, setBusyId] = useState<string | null>(null);

  // Reject dialog
  const [rejectTarget, setRejectTarget] = useState<StaffRefundSummary | null>(null);
  const [rejectNote, setRejectNote] = useState("");
  const [rejectError, setRejectError] = useState("");

  // Detail modal
  const [detailRefund, setDetailRefund] = useState<StaffRefundDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const loadRefunds = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const list = await getStaffRefunds(venueId, tab === "REQUESTED" ? "REQUESTED" : "ALL");
      setRefunds(list);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load refunds." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId, tab]);

  useEffect(() => {
    loadRefunds();
  }, [loadRefunds]);

  const openDetail = useCallback(async (refundId: string) => {
    setDetailLoading(true);
    try {
      const detail = await getStaffRefundDetail(refundId);
      setDetailRefund(detail);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not load refund details." });
      }
    } finally {
      setDetailLoading(false);
    }
  }, []);

  useEffect(() => {
    if (initialRefundId) {
      openDetail(initialRefundId);
      onRefundOpened?.();
    }
  }, [initialRefundId, openDetail, onRefundOpened]);

  async function handleApprove(refund: StaffRefundSummary) {
    setBusyId(refund.refundId);
    setError(null);
    setSuccessMsg("");
    try {
      await approveStaffRefund(refund.refundId);
      setSuccessMsg(
        `Refund of ${formatInrFromPaise(refund.amountPaise)} for ${refund.resourceName} approved.`
      );
      await loadRefunds();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not approve refund." });
      }
    } finally {
      setBusyId(null);
    }
  }

  async function handleConfirmReject() {
    if (!rejectTarget) return;
    if (!rejectNote.trim()) {
      setRejectError("A note is required when rejecting a refund.");
      return;
    }
    setBusyId(rejectTarget.refundId);
    setRejectError("");
    try {
      await rejectStaffRefund(rejectTarget.refundId, rejectNote.trim());
      setSuccessMsg(`Refund for ${rejectTarget.resourceName} rejected.`);
      setRejectTarget(null);
      await loadRefunds();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setRejectError(err.errorData.message);
      } else {
        setRejectError("Could not reject refund.");
      }
    } finally {
      setBusyId(null);
    }
  }

  if (error?.status === 403) {
    return <AccessDeniedState message={error.message} />;
  }

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Refunds — {venueName}</h2>
          <p className="muted">
            Review refund requests, approve or reject pending refunds, and inspect refund receipts.
          </p>
        </div>

        <button
          type="button"
          className="secondary-button vn-touch-target"
          onClick={loadRefunds}
        >
          Refresh
        </button>
      </div>

      <div className="vn-filter-tabs" role="tablist" aria-label="Refund views">
        <button
          type="button"
          role="tab"
          aria-selected={tab === "REQUESTED"}
          className={`vn-tab-button vn-touch-target ${tab === "REQUESTED" ? "active" : ""}`}
          onClick={() => setTab("REQUESTED")}
        >
          Waiting for Approval
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "ALL"}
          className={`vn-tab-button vn-touch-target ${tab === "ALL" ? "active" : ""}`}
          onClick={() => setTab("ALL")}
        >
          All Refunds
        </button>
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
          onAction={loadRefunds}
        />
      )}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading refunds…" />
      ) : refunds.length === 0 ? (
        <EmptyState
          title={tab === "REQUESTED" ? "No refunds waiting for approval" : "No refunds found"}
          message="Refund requests for this venue will appear here."
        />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Requested</th>
                <th>Table</th>
                <th>Amount</th>
                <th>Reason</th>
                <th>Requested by</th>
                <th>Status</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {refunds.map((r) => {
                const isOwnRequest = r.requestedBy === currentUserId;
                const isRequested = r.status === "REQUESTED";
                const isBusy = busyId === r.refundId;

                return (
                  <tr key={r.refundId}>
                    <td>{formatRelativeTime(r.requestedAt)}</td>
                    <td>
                      <strong>{r.resourceName}</strong>
                    </td>
                    <td>
                      <strong>{formatInrFromPaise(r.amountPaise)}</strong>
                    </td>
                    <td>{r.reason}</td>
                    <td>{r.requestedByName}</td>
                    <td>
                      <StatusBadge status={r.status} />
                    </td>
                    <td>
                      <div className="vn-row-actions">
                        {isRequested && canApprove && (
                          <>
                            <button
                              type="button"
                              className="primary-button vn-touch-target"
                              disabled={isBusy || isOwnRequest}
                              title={isOwnRequest ? "You can't approve your own request." : undefined}
                              onClick={() => handleApprove(r)}
                            >
                              {isBusy ? "Approving…" : "Approve"}
                            </button>
                            <button
                              type="button"
                              className="danger-outline-button vn-touch-target"
                              disabled={isBusy}
                              onClick={() => {
                                setRejectTarget(r);
                                setRejectNote("");
                                setRejectError("");
                              }}
                            >
                              Reject
                            </button>
                          </>
                        )}
                        <button
                          type="button"
                          className="secondary-button vn-touch-target"
                          onClick={() => openDetail(r.refundId)}
                        >
                          Details
                        </button>
                      </div>
                      {isRequested && canApprove && isOwnRequest && (
                        <div className="muted vn-own-request-hint">
                          You can't approve your own request.
                        </div>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* Reject Refund Dialog */}
      <Modal
        isOpen={Boolean(rejectTarget)}
        onClose={() => (busyId ? null : setRejectTarget(null))}
        title={rejectTarget ? `Reject refund · ${rejectTarget.resourceName}` : "Reject refund"}
      >
        <div className="vn-stack">
          {rejectTarget && (
            <p className="muted">
              Rejecting refund of <strong>{formatInrFromPaise(rejectTarget.amountPaise)}</strong>{" "}
              requested by {rejectTarget.requestedByName}.
            </p>
          )}
          {rejectError && <Alert type="error" message={rejectError} />}

          <div className="vn-field">
            <label htmlFor="refund-reject-note">Rejection note (required)</label>
            <textarea
              id="refund-reject-note"
              rows={3}
              maxLength={200}
              value={rejectNote}
              onChange={(e) => setRejectNote(e.target.value)}
              placeholder="Explain why this refund request is rejected…"
              disabled={Boolean(busyId)}
            />
          </div>

          <div className="vn-confirm-actions">
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={() => setRejectTarget(null)}
              disabled={Boolean(busyId)}
            >
              Cancel
            </button>
            <button
              type="button"
              className="danger-button vn-touch-target"
              onClick={handleConfirmReject}
              disabled={Boolean(busyId)}
            >
              {busyId ? "Rejecting…" : "Confirm Reject"}
            </button>
          </div>
        </div>
      </Modal>

      {/* Refund Detail Modal */}
      <Modal
        isOpen={Boolean(detailRefund) || detailLoading}
        onClose={() => setDetailRefund(null)}
        title={detailRefund ? `Refund · ${detailRefund.resourceName}` : "Refund details"}
        maxWidth="620px"
      >
        {detailLoading ? (
          <LoadingSkeleton rows={3} message="Loading refund details…" />
        ) : detailRefund ? (
          <div className="vn-stack">
            <div className="vn-detail-header-grid">
              <div>
                <span className="stat-label">Status</span>
                <div>
                  <StatusBadge status={detailRefund.status} />
                </div>
              </div>
              <div>
                <span className="stat-label">Requested amount</span>
                <div>
                  <strong>{formatInrFromPaise(detailRefund.amountPaise)}</strong>
                </div>
              </div>
              <div>
                <span className="stat-label">Requested by</span>
                <div>{detailRefund.requestedByName}</div>
              </div>
              <div>
                <span className="stat-label">Reason</span>
                <div>{detailRefund.reason}</div>
              </div>
            </div>

            {detailRefund.failureReason && (
              <Alert type="error" message={`Failure reason: ${detailRefund.failureReason}`} />
            )}

            <div>
              <h3 className="vn-subheading">Refund timeline</h3>
              <ul className="vn-timeline">
                {detailRefund.timeline.map((t, idx) => (
                  <li key={`${t.status}-${idx}`} className="vn-timeline-item">
                    <div className="vn-timeline-title">
                      <strong>{t.status}</strong>{" "}
                      <span className="muted">
                        {t.actorName ? `by ${t.actorName} ` : ""}· {formatRelativeTime(t.at)}
                      </span>
                    </div>
                    {t.note && <div className="muted">{t.note}</div>}
                  </li>
                ))}
              </ul>
            </div>

            {detailRefund.receiptNo && (
              <div className="vn-detail-list-row">
                <div>
                  <strong>Refund receipt:</strong> {detailRefund.receiptNo}
                </div>
                {detailRefund.receiptUrl && (
                  <a
                    href={detailRefund.receiptUrl}
                    className="secondary-button vn-touch-target"
                    target="_blank"
                    rel="noreferrer"
                  >
                    Download PDF
                  </a>
                )}
              </div>
            )}

            <div className="vn-confirm-actions">
              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => setDetailRefund(null)}
              >
                Close
              </button>
            </div>
          </div>
        ) : null}
      </Modal>
    </div>
  );
}
