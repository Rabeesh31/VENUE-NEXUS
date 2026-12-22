import { useCallback, useEffect, useState } from "react";
import type {
  LocationSettings,
  OpenBillSession,
  StaffPaymentDetail,
  StaffPaymentSummary,
  UserRole
} from "../../types/domain";
import {
  ApiClientError,
  getLocationSettings,
  getOpenBillSessions,
  getStaffPaymentDetail,
  getStaffPayments,
  resendReceipt,
  reverifyStaffPayment
} from "../../services/apiClient";
import { formatInrFromPaise, formatRelativeTime } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import StatusBadge from "../../components/shared/StatusBadge";
import AccessDeniedState from "../../components/shared/AccessDeniedState";
import RequestRefundDialog from "./RequestRefundDialog";
import OfflineSettlementDialog from "./OfflineSettlementDialog";

interface PaymentsPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
  initialPaymentId?: string | null;
  onPaymentOpened?: () => void;
}

const STATUS_OPTIONS = ["ALL", "CREATED", "PROCESSING", "PAID", "FAILED", "CANCELLED"] as const;

export default function PaymentsPage({
  venueId,
  venueName,
  roles,
  initialPaymentId = null,
  onPaymentOpened
}: PaymentsPageProps) {
  const canSettleOffline = roles.some((r) =>
    ["SUPERVISOR", "VENUE_MANAGER", "TENANT_ADMIN"].includes(r)
  );
  const canRecover = roles.some((r) =>
    ["SUPERVISOR", "VENUE_MANAGER", "TENANT_ADMIN"].includes(r)
  );

  const [payments, setPayments] = useState<StaffPaymentSummary[]>([]);
  const [openSessions, setOpenSessions] = useState<OpenBillSession[]>([]);
  const [locationSettings, setLocationSettings] = useState<LocationSettings | null>(null);

  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [needsReviewOnly, setNeedsReviewOnly] = useState(false);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");

  // Payment detail modal
  const [detailPayment, setDetailPayment] = useState<StaffPaymentDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState("");
  const [detailBusy, setDetailBusy] = useState(false);

  // Dialogs
  const [refundOpen, setRefundOpen] = useState(false);
  const [offlineTarget, setOfflineTarget] = useState<OpenBillSession | null>(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [paymentList, settings, openBills] = await Promise.all([
        getStaffPayments({
          venueId,
          from: fromDate || undefined,
          to: toDate || undefined,
          status: statusFilter,
          needsReview: needsReviewOnly
        }),
        getLocationSettings(venueId).catch(() => null),
        canSettleOffline ? getOpenBillSessions(venueId).catch(() => []) : Promise.resolve([])
      ]);
      setPayments(paymentList);
      setLocationSettings(settings);
      setOpenSessions(openBills);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load payments." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId, fromDate, toDate, statusFilter, needsReviewOnly, canSettleOffline]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const openPaymentDetail = useCallback(async (paymentId: string) => {
    setDetailLoading(true);
    setDetailError("");
    try {
      const detail = await getStaffPaymentDetail(paymentId);
      setDetailPayment(detail);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not load payment details." });
      }
    } finally {
      setDetailLoading(false);
    }
  }, []);

  useEffect(() => {
    if (initialPaymentId) {
      openPaymentDetail(initialPaymentId);
      onPaymentOpened?.();
    }
  }, [initialPaymentId, openPaymentDetail, onPaymentOpened]);

  async function handleReverify() {
    if (!detailPayment) return;
    setDetailBusy(true);
    setDetailError("");
    try {
      const updated = await reverifyStaffPayment(detailPayment.paymentId);
      setDetailPayment(updated);
      setSuccessMsg(`Payment for ${updated.resourceName} re-verified (${updated.status}).`);
      await loadData();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setDetailError(err.errorData.message);
      } else {
        setDetailError("Could not re-verify payment.");
      }
    } finally {
      setDetailBusy(false);
    }
  }

  async function handleResendReceipt(receiptId: string) {
    if (!detailPayment) return;
    setDetailBusy(true);
    setDetailError("");
    try {
      const res = await resendReceipt(receiptId);
      setDetailPayment((prev) =>
        prev
          ? {
              ...prev,
              receipts: prev.receipts.map((r) =>
                r.receiptId === receiptId
                  ? { ...r, downloadUrl: res.downloadUrl, expiresInSeconds: res.expiresInSeconds }
                  : r
              )
            }
          : null
      );
      setSuccessMsg("Receipt link refreshed and re-sent.");
    } catch (err) {
      if (err instanceof ApiClientError) {
        setDetailError(err.errorData.message);
      } else {
        setDetailError("Could not re-send receipt.");
      }
    } finally {
      setDetailBusy(false);
    }
  }

  if (error?.status === 403) {
    return <AccessDeniedState message={error.message} />;
  }

  const showOfflineSection =
    canSettleOffline && Boolean(locationSettings?.offlineSettlementEnabled);

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Payments — {venueName}</h2>
          <p className="muted">
            Inspect transactions, re-verify stale payments, manage receipts, and request refunds.
          </p>
        </div>

        <button
          type="button"
          className="secondary-button vn-touch-target"
          onClick={loadData}
        >
          Refresh
        </button>
      </div>

      {/* Filters */}
      <div className="vn-filter-bar" role="region" aria-label="Payment filters">
        <div className="vn-field">
          <label htmlFor="payment-from-date">From date</label>
          <input
            id="payment-from-date"
            type="date"
            className="vn-touch-target"
            value={fromDate}
            onChange={(e) => setFromDate(e.target.value)}
          />
        </div>
        <div className="vn-field">
          <label htmlFor="payment-to-date">To date</label>
          <input
            id="payment-to-date"
            type="date"
            className="vn-touch-target"
            value={toDate}
            onChange={(e) => setToDate(e.target.value)}
          />
        </div>
        <div className="vn-field">
          <label htmlFor="payment-status-filter">Status</label>
          <select
            id="payment-status-filter"
            className="vn-touch-target"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
          >
            {STATUS_OPTIONS.map((opt) => (
              <option key={opt} value={opt}>
                {opt === "ALL" ? "All statuses" : opt}
              </option>
            ))}
          </select>
        </div>
        <label className="vn-toggle-label vn-filter-checkbox">
          <input
            type="checkbox"
            checked={needsReviewOnly}
            onChange={(e) => setNeedsReviewOnly(e.target.checked)}
          />
          <span>Needs review only</span>
        </label>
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

      {/* Offline Settlement (only when location setting allows it) */}
      {showOfflineSection && openSessions.length > 0 && (
        <section className="panel-card" aria-label="Open bills eligible for offline settlement">
          <div className="vn-page-toolbar">
            <div>
              <h3 className="vn-subheading">Open bills — Offline settlement</h3>
              <p className="muted">
                Record payments collected outside the app (Cash, Card terminal, UPI).
              </p>
            </div>
          </div>
          <div className="vn-open-bills-grid">
            {openSessions.map((sess) => (
              <div key={sess.sessionId} className="vn-open-bill-card">
                <div>
                  <strong>{sess.resourceName}</strong>
                  <div className="muted">
                    Outstanding: <strong>{formatInrFromPaise(sess.outstandingPaise)}</strong>
                  </div>
                </div>
                <button
                  type="button"
                  className="secondary-button vn-touch-target"
                  disabled={sess.hasProcessingPayment}
                  onClick={() => setOfflineTarget(sess)}
                >
                  Settle offline
                </button>
              </div>
            ))}
          </div>
        </section>
      )}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading payments…" />
      ) : payments.length === 0 ? (
        <EmptyState
          title="No payments match these filters"
          message="Try clearing the date range or status filter."
          actionLabel="Reset filters"
          onAction={() => {
            setFromDate("");
            setToDate("");
            setStatusFilter("ALL");
            setNeedsReviewOnly(false);
          }}
        />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Time</th>
                <th>Table</th>
                <th>Amount</th>
                <th>Method</th>
                <th>Refunded</th>
                <th>Status</th>
                <th>Review</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {payments.map((p) => {
                const isStaleWarning =
                  (p.status === "FAILED" || p.status === "PROCESSING") && p.olderThan10Min;

                return (
                  <tr key={p.paymentId}>
                    <td>{formatRelativeTime(p.createdAt)}</td>
                    <td>
                      <strong>{p.resourceName}</strong>
                    </td>
                    <td>
                      <strong>{formatInrFromPaise(p.amountPaise)}</strong>
                    </td>
                    <td>{p.method || "—"}</td>
                    <td>{formatInrFromPaise(p.refundedPaise)}</td>
                    <td>
                      <StatusBadge status={p.status} />
                      {isStaleWarning && (
                        <div className="vn-stale-hint">
                          <span aria-hidden="true">⚠</span> Check with Re-verify.
                        </div>
                      )}
                    </td>
                    <td>
                      {p.needsReview ? (
                        <StatusBadge status="NEEDS_REVIEW" />
                      ) : (
                        <span className="muted">—</span>
                      )}
                    </td>
                    <td>
                      <button
                        type="button"
                        className="secondary-button vn-touch-target"
                        onClick={() => openPaymentDetail(p.paymentId)}
                      >
                        View
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* Payment Detail Modal */}
      <Modal
        isOpen={Boolean(detailPayment) || detailLoading}
        onClose={() => {
          if (!detailBusy) {
            setDetailPayment(null);
            setDetailError("");
          }
        }}
        title={detailPayment ? `Payment · ${detailPayment.resourceName}` : "Payment details"}
        maxWidth="660px"
      >
        {detailLoading ? (
          <LoadingSkeleton rows={3} message="Loading payment details…" />
        ) : detailPayment ? (
          <div className="vn-stack">
            {detailError && <Alert type="error" message={detailError} />}

            {(detailPayment.status === "FAILED" || detailPayment.status === "PROCESSING") &&
              detailPayment.olderThan10Min && (
                <Alert
                  type="warning"
                  message="This payment is older than 10 minutes. Check with Re-verify."
                />
              )}

            <div className="vn-detail-header-grid">
              <div>
                <span className="stat-label">Status</span>
                <div>
                  <StatusBadge status={detailPayment.status} />
                </div>
              </div>
              <div>
                <span className="stat-label">Amount</span>
                <div>
                  <strong>{formatInrFromPaise(detailPayment.amountPaise)}</strong>
                </div>
              </div>
              <div>
                <span className="stat-label">Refunded</span>
                <div>{formatInrFromPaise(detailPayment.refundedPaise)}</div>
              </div>
              <div>
                <span className="stat-label">Method</span>
                <div>
                  {detailPayment.method || "—"} ({detailPayment.provider})
                </div>
              </div>
            </div>

            {detailPayment.maskedReference && (
              <div className="muted">
                Reference: <code>{detailPayment.maskedReference}</code>
              </div>
            )}

            <div>
              <h3 className="vn-subheading">Payment status timeline</h3>
              <ul className="vn-timeline">
                {detailPayment.timeline.map((entry, idx) => (
                  <li key={`${entry.status}-${idx}`} className="vn-timeline-item">
                    <div className="vn-timeline-title">
                      <strong>{entry.status}</strong>{" "}
                      <span className="muted">· {formatRelativeTime(entry.at)}</span>
                    </div>
                    {entry.note && <div className="muted">{entry.note}</div>}
                  </li>
                ))}
              </ul>
            </div>

            <div>
              <h3 className="vn-subheading">Receipts</h3>
              {detailPayment.receipts.length === 0 ? (
                <p className="muted">No receipt issued yet.</p>
              ) : (
                <ul className="vn-detail-list">
                  {detailPayment.receipts.map((rcp) => (
                    <li key={rcp.receiptId} className="vn-detail-list-row">
                      <div>
                        <strong>{rcp.receiptNo}</strong>{" "}
                        <span className="muted">({rcp.kind})</span>
                      </div>
                      <div className="vn-row-actions">
                        <a
                          href={rcp.downloadUrl}
                          className="secondary-button vn-touch-target"
                          target="_blank"
                          rel="noreferrer"
                        >
                          Download PDF
                        </a>
                        {canRecover && (
                          <button
                            type="button"
                            className="secondary-button vn-touch-target"
                            disabled={detailBusy}
                            onClick={() => handleResendReceipt(rcp.receiptId)}
                          >
                            Resend receipt
                          </button>
                        )}
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <div className="vn-confirm-actions">
              {canRecover && detailPayment.provider !== "OFFLINE" && (
                <button
                  type="button"
                  className="secondary-button vn-touch-target"
                  disabled={detailBusy}
                  onClick={handleReverify}
                >
                  {detailBusy ? "Checking…" : "Re-verify"}
                </button>
              )}

              {detailPayment.status === "PAID" &&
                detailPayment.provider !== "OFFLINE" &&
                detailPayment.amountPaise - detailPayment.refundedPaise > 0 && (
                  <button
                    type="button"
                    className="primary-button vn-touch-target"
                    disabled={detailBusy}
                    onClick={() => setRefundOpen(true)}
                  >
                    Request refund
                  </button>
                )}

              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => setDetailPayment(null)}
                disabled={detailBusy}
              >
                Close
              </button>
            </div>
          </div>
        ) : null}
      </Modal>

      {detailPayment && (
        <RequestRefundDialog
          isOpen={refundOpen}
          onClose={() => setRefundOpen(false)}
          paymentId={detailPayment.paymentId}
          resourceName={detailPayment.resourceName}
          amountPaise={detailPayment.amountPaise}
          refundedPaise={detailPayment.refundedPaise}
          onSuccess={(msg) => {
            setSuccessMsg(msg);
            openPaymentDetail(detailPayment.paymentId);
            loadData();
          }}
        />
      )}

      <OfflineSettlementDialog
        isOpen={Boolean(offlineTarget)}
        onClose={() => setOfflineTarget(null)}
        session={offlineTarget}
        onSuccess={(msg) => {
          setSuccessMsg(msg);
          loadData();
        }}
      />
    </div>
  );
}
