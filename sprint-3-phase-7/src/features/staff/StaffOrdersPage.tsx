import { useCallback, useEffect, useRef, useState } from "react";
import type { StaffOrderDetail, StaffOrderSummary } from "../../types/domain";
import {
  acceptStaffOrder,
  ApiClientError,
  cancelStaffOrder,
  getStaffOrderDetail,
  getStaffOrders,
  markStaffOrderServed,
  rejectStaffOrder
} from "../../services/apiClient";
import { formatInrFromPaise, formatRelativeTime } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import StatusBadge from "../../components/shared/StatusBadge";
import AccessDeniedState from "../../components/shared/AccessDeniedState";
import RequestRefundDialog from "./RequestRefundDialog";

interface StaffOrdersPageProps {
  venueId: string;
  venueName: string;
  pollIntervalMs?: number;
  initialOrderId?: string | null;
  onOrderOpened?: () => void;
  onNewOrderDetected?: () => void;
}

const REJECT_REASONS = ["Out of stock", "Kitchen closed", "Table issue", "Other"] as const;
const CANCEL_REASONS = ["Customer requested", "Item unavailable", "Kitchen delay", "Other"] as const;

export default function StaffOrdersPage({
  venueId,
  venueName,
  pollIntervalMs = 5000,
  initialOrderId = null,
  onOrderOpened,
  onNewOrderDetected
}: StaffOrdersPageProps) {
  const [orders, setOrders] = useState<StaffOrderSummary[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>("ALL");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [busyId, setBusyId] = useState<string | null>(null);

  const [autoRefresh, setAutoRefresh] = useState(true);
  const [soundEnabled, setSoundEnabled] = useState(false);
  const [announcement, setAnnouncement] = useState("");

  // Reject modal state
  const [rejectTarget, setRejectTarget] = useState<StaffOrderSummary | null>(null);
  const [rejectChoice, setRejectChoice] = useState<(typeof REJECT_REASONS)[number]>("Out of stock");
  const [rejectOtherText, setRejectOtherText] = useState("");
  const [rejectError, setRejectError] = useState("");

  // Order detail modal state
  const [detailOrder, setDetailOrder] = useState<StaffOrderDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState("");

  // Cancel order modal state
  const [cancelOpen, setCancelOpen] = useState(false);
  const [cancelChoice, setCancelChoice] = useState<(typeof CANCEL_REASONS)[number]>("Customer requested");
  const [cancelOtherText, setCancelOtherText] = useState("");
  const [cancelError, setCancelError] = useState("");

  // Refund dialog state (for already-paid orders)
  const [refundDialogOpen, setRefundDialogOpen] = useState(false);

  const knownPlacedIdsRef = useRef<Set<string>>(new Set());
  const initialLoadRef = useRef(true);

  const playChime = useCallback(() => {
    try {
      const AudioCtx =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (!AudioCtx) return;
      const ctx = new AudioCtx();
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = "sine";
      osc.frequency.value = 740;
      gain.gain.value = 0.05;
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      osc.stop(ctx.currentTime + 0.16);
    } catch {
      // Ignore in unsupported environments
    }
  }, []);

  const loadOrders = useCallback(
    async (silent = false) => {
      if (!silent) setLoading(true);
      setError(null);
      try {
        const list = await getStaffOrders(venueId, statusFilter);
        setOrders(list);

        const placedIds = list
          .filter((o) => o.status === "PLACED" && !o.handledState)
          .map((o) => o.orderId);
        if (!initialLoadRef.current) {
          const newCount = placedIds.filter((id) => !knownPlacedIdsRef.current.has(id)).length;
          if (newCount > 0) {
            setAnnouncement(
              `${newCount} new ${newCount === 1 ? "order" : "orders"} received.`
            );
            if (soundEnabled) playChime();
            onNewOrderDetected?.();
          }
        }
        knownPlacedIdsRef.current = new Set(placedIds);
        initialLoadRef.current = false;
      } catch (err) {
        if (err instanceof ApiClientError) {
          setError({
            status: err.errorData.status,
            message: err.errorData.message,
            traceId: err.errorData.traceId
          });
        } else {
          setError({ message: "Unable to load orders." });
        }
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [venueId, statusFilter, soundEnabled, playChime, onNewOrderDetected]
  );

  useEffect(() => {
    initialLoadRef.current = true;
    knownPlacedIdsRef.current = new Set();
    loadOrders(false);
  }, [loadOrders]);

  useEffect(() => {
    if (!autoRefresh || rejectTarget || detailOrder || cancelOpen || refundDialogOpen) return;
    const timer = window.setInterval(() => {
      loadOrders(true);
    }, pollIntervalMs);
    return () => window.clearInterval(timer);
  }, [autoRefresh, pollIntervalMs, loadOrders, rejectTarget, detailOrder, cancelOpen, refundDialogOpen]);

  const openOrderDetail = useCallback(async (orderId: string) => {
    setDetailLoading(true);
    setDetailError("");
    try {
      const detail = await getStaffOrderDetail(orderId);
      setDetailOrder(detail);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not load order details." });
      }
    } finally {
      setDetailLoading(false);
    }
  }, []);

  useEffect(() => {
    if (initialOrderId) {
      openOrderDetail(initialOrderId);
      onOrderOpened?.();
    }
  }, [initialOrderId, openOrderDetail, onOrderOpened]);

  async function handleAccept(order: StaffOrderSummary) {
    if (busyId || order.handledState || order.status !== "PLACED") return;
    setBusyId(order.orderId);
    setError(null);
    setSuccessMsg("");
    try {
      await acceptStaffOrder(order.orderId, order.version);
      setSuccessMsg(`Order ${order.orderNumber} (${order.resourceName}) accepted. Department tickets created.`);
      await loadOrders(true);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Could not accept order." });
      }
      await loadOrders(true);
    } finally {
      setBusyId(null);
    }
  }

  function openRejectDialog(order: StaffOrderSummary) {
    setRejectTarget(order);
    setRejectChoice("Out of stock");
    setRejectOtherText("");
    setRejectError("");
  }

  async function handleConfirmReject() {
    if (!rejectTarget) return;
    const reason = rejectChoice === "Other" ? rejectOtherText.trim() : rejectChoice;
    if (rejectChoice === "Other" && (reason.length < 3 || reason.length > 200)) {
      setRejectError("Please provide a reason between 3 and 200 characters.");
      return;
    }
    setBusyId(rejectTarget.orderId);
    setRejectError("");
    try {
      await rejectStaffOrder(rejectTarget.orderId, reason, rejectTarget.version);
      setSuccessMsg(`Order ${rejectTarget.orderNumber} rejected (${reason}).`);
      setRejectTarget(null);
      await loadOrders(true);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setRejectError(err.errorData.message);
      } else {
        setRejectError("Could not reject order.");
      }
    } finally {
      setBusyId(null);
    }
  }

  async function handleMarkServed(order: StaffOrderDetail) {
    setBusyId(order.orderId);
    setDetailError("");
    try {
      const updated = await markStaffOrderServed(order.orderId, order.version);
      setDetailOrder(updated);
      setSuccessMsg(`Order ${order.orderNumber} marked as Served.`);
      await loadOrders(true);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setDetailError(err.errorData.message);
      } else {
        setDetailError("Could not mark order served.");
      }
    } finally {
      setBusyId(null);
    }
  }

  async function handleConfirmCancel() {
    if (!detailOrder) return;
    const reason = cancelChoice === "Other" ? cancelOtherText.trim() : cancelChoice;
    if (cancelChoice === "Other" && (reason.length < 3 || reason.length > 200)) {
      setCancelError("Please enter a cancellation reason (3–200 characters).");
      return;
    }
    setBusyId(detailOrder.orderId);
    setCancelError("");
    try {
      const updated = await cancelStaffOrder(detailOrder.orderId, reason, detailOrder.version);
      setDetailOrder(updated);
      setCancelOpen(false);
      setSuccessMsg(`Order ${detailOrder.orderNumber} cancelled.`);
      await loadOrders(true);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setCancelError(err.errorData.message);
      } else {
        setCancelError("Could not cancel order.");
      }
    } finally {
      setBusyId(null);
    }
  }

  if (error?.status === 403) {
    return <AccessDeniedState message={error.message} />;
  }

  const canCancelStatus =
    detailOrder && ["PLACED", "ACCEPTED", "PREPARING"].includes(detailOrder.status);
  const isPaidOrder = detailOrder?.payment.status === "PAID";

  return (
    <div className="vn-stack">
      <div className="vn-sr-only" role="status" aria-live="polite">
        {announcement}
      </div>

      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Orders — {venueName}</h2>
          <p className="muted">
            Accept or reject incoming orders, monitor department preparation, and mark ready orders served.
          </p>
        </div>

        <div className="vn-toolbar-actions">
          <label className="vn-toggle-label">
            <input
              type="checkbox"
              checked={autoRefresh}
              onChange={(e) => setAutoRefresh(e.target.checked)}
            />
            <span>Auto-refresh (5s)</span>
          </label>
          <label className="vn-toggle-label">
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
            onClick={() => loadOrders(false)}
          >
            Refresh
          </button>
        </div>
      </div>

      <div className="vn-filter-tabs" role="tablist" aria-label="Filter orders by status">
        {[
          { id: "ALL", label: "All orders" },
          { id: "PLACED", label: "Incoming (Placed)" },
          { id: "PREPARING", label: "Preparing" },
          { id: "READY", label: "Ready" },
          { id: "SERVED", label: "Served" }
        ].map((tab) => (
          <button
            key={tab.id}
            type="button"
            role="tab"
            aria-selected={statusFilter === tab.id}
            className={`vn-tab-button vn-touch-target ${statusFilter === tab.id ? "active" : ""}`}
            onClick={() => setStatusFilter(tab.id)}
          >
            {tab.label}
          </button>
        ))}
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
          onAction={() => loadOrders(false)}
        />
      )}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading staff orders…" />
      ) : orders.length === 0 ? (
        <EmptyState
          title="No orders in this view"
          message="Incoming and active orders for this venue will appear here."
          actionLabel="Refresh"
          onAction={() => loadOrders(false)}
        />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Table</th>
                <th>Order</th>
                <th>Placed</th>
                <th>Items</th>
                <th>Total</th>
                <th>Status</th>
                <th>Payment</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {orders.map((order) => {
                const isIncoming = order.status === "PLACED" && !order.handledState;
                const isAlreadyHandled = order.handledState === "ALREADY_HANDLED";
                const isCancelledByCustomer = order.handledState === "CANCELLED_BY_CUSTOMER";
                const isBusy = busyId === order.orderId;

                return (
                  <tr key={order.orderId}>
                    <td>
                      <strong>{order.resourceName}</strong>
                    </td>
                    <td>
                      <button
                        type="button"
                        className="vn-link-button"
                        onClick={() => openOrderDetail(order.orderId)}
                      >
                        {order.orderNumber}
                      </button>
                      {order.aiSuggestion && (
                        <div className="vn-ai-chip-inline">
                          <span className="vn-ai-label">AI-generated</span>
                          <span>
                            {order.aiSuggestion.priority === "high" ? "High priority" : "Normal"} · {order.aiSuggestion.reason}
                          </span>
                        </div>
                      )}
                    </td>
                    <td>{formatRelativeTime(order.placedAt)}</td>
                    <td>
                      <ul className="vn-inline-item-list">
                        {order.items.map((item) => (
                          <li key={item.id}>
                            <strong>{item.quantity}×</strong> {item.name}
                            {item.notes && <span className="muted"> — {item.notes}</span>}
                          </li>
                        ))}
                      </ul>
                    </td>
                    <td>
                      <strong>{formatInrFromPaise(order.totalPaise)}</strong>
                    </td>
                    <td>
                      <StatusBadge status={order.status} />
                    </td>
                    <td>
                      <StatusBadge status={order.paymentStatus} />
                    </td>
                    <td>
                      <div className="vn-row-actions">
                        {isIncoming ? (
                          <>
                            <button
                              type="button"
                              className="primary-button vn-touch-target"
                              disabled={isBusy}
                              onClick={() => handleAccept(order)}
                            >
                              {isBusy ? "Accepting…" : "Accept"}
                            </button>
                            <button
                              type="button"
                              className="secondary-button vn-touch-target"
                              disabled={isBusy}
                              onClick={() => openRejectDialog(order)}
                            >
                              Reject
                            </button>
                          </>
                        ) : isCancelledByCustomer ? (
                          <button
                            type="button"
                            className="secondary-button vn-touch-target"
                            disabled
                            title="Cancelled by customer"
                          >
                            Cancelled by customer
                          </button>
                        ) : isAlreadyHandled ? (
                          <button
                            type="button"
                            className="secondary-button vn-touch-target"
                            disabled
                            title="Already handled"
                          >
                            Already handled
                          </button>
                        ) : null}

                        <button
                          type="button"
                          className="secondary-button vn-touch-target"
                          onClick={() => openOrderDetail(order.orderId)}
                        >
                          Details
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* Reject Order Dialog */}
      <Modal
        isOpen={Boolean(rejectTarget)}
        onClose={() => (busyId ? null : setRejectTarget(null))}
        title={rejectTarget ? `Reject ${rejectTarget.orderNumber} (${rejectTarget.resourceName})` : "Reject order"}
      >
        <div className="vn-stack">
          <p className="muted">Select a reason for rejecting this order. The customer will be notified.</p>
          {rejectError && <Alert type="error" message={rejectError} />}
          <fieldset className="vn-fieldset">
            <legend>Rejection reason</legend>
            <div className="vn-radio-list">
              {REJECT_REASONS.map((reason) => (
                <label key={reason} className="vn-radio-option">
                  <input
                    type="radio"
                    name="order-reject-reason"
                    value={reason}
                    checked={rejectChoice === reason}
                    onChange={() => setRejectChoice(reason)}
                    disabled={Boolean(busyId)}
                  />
                  <span>{reason}</span>
                </label>
              ))}
            </div>
          </fieldset>

          {rejectChoice === "Other" && (
            <div className="vn-field">
              <label htmlFor="order-reject-other">Reason (required)</label>
              <textarea
                id="order-reject-other"
                rows={2}
                maxLength={200}
                value={rejectOtherText}
                onChange={(e) => setRejectOtherText(e.target.value)}
                placeholder="Enter rejection reason (3–200 characters)…"
                disabled={Boolean(busyId)}
              />
            </div>
          )}

          <div className="vn-confirm-actions">
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={() => setRejectTarget(null)}
              disabled={Boolean(busyId)}
            >
              Back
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

      {/* Order Details Dialog */}
      <Modal
        isOpen={Boolean(detailOrder) || detailLoading}
        onClose={() => {
          if (!busyId) {
            setDetailOrder(null);
            setDetailError("");
          }
        }}
        title={detailOrder ? `Order ${detailOrder.orderNumber} · ${detailOrder.resource}` : "Order details"}
        maxWidth="680px"
      >
        {detailLoading ? (
          <LoadingSkeleton rows={3} message="Loading order details…" />
        ) : detailOrder ? (
          <div className="vn-stack">
            {detailError && <Alert type="error" message={detailError} />}

            <div className="vn-detail-header-grid">
              <div>
                <span className="stat-label">Order status</span>
                <div>
                  <StatusBadge status={detailOrder.status} />
                </div>
              </div>
              <div>
                <span className="stat-label">Payment status</span>
                <div>
                  <StatusBadge status={detailOrder.payment.status} />
                </div>
              </div>
              <div>
                <span className="stat-label">Placed</span>
                <div>{formatRelativeTime(detailOrder.placedAt)}</div>
              </div>
              <div>
                <span className="stat-label">Total</span>
                <div>
                  <strong>{formatInrFromPaise(detailOrder.totalPaise)}</strong>
                </div>
              </div>
            </div>

            <div>
              <h3 className="vn-subheading">Items</h3>
              <ul className="vn-detail-list">
                {detailOrder.items.map((item) => (
                  <li key={item.id} className="vn-detail-list-row">
                    <div>
                      <strong>
                        {item.quantity}× {item.name}
                      </strong>{" "}
                      <span className="muted">({item.department})</span>
                      {item.notes && <div className="muted">Note: {item.notes}</div>}
                    </div>
                  </li>
                ))}
              </ul>
            </div>

            <div>
              <h3 className="vn-subheading">Department tickets</h3>
              {detailOrder.tickets.length === 0 ? (
                <p className="muted">No department tickets created yet.</p>
              ) : (
                <div className="vn-ticket-pill-row">
                  {detailOrder.tickets.map((t) => (
                    <div key={t.ticketId} className="vn-ticket-pill">
                      <span>{t.department}</span>
                      <StatusBadge status={t.status} />
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div>
              <h3 className="vn-subheading">Order status history</h3>
              <ul className="vn-timeline">
                {detailOrder.history.map((h, idx) => (
                  <li key={`${h.to}-${idx}`} className="vn-timeline-item">
                    <div className="vn-timeline-title">
                      <strong>{h.to}</strong>{" "}
                      <span className="muted">
                        by {h.actorName || h.actorType} · {formatRelativeTime(h.at)}
                      </span>
                    </div>
                    {h.reason && <div className="muted">Reason: {h.reason}</div>}
                  </li>
                ))}
              </ul>
            </div>

            {isPaidOrder && canCancelStatus && (
              <Alert
                type="info"
                message="Paid orders are refunded, not cancelled."
                actionLabel={detailOrder.payment.paymentId ? "Request refund" : undefined}
                onAction={
                  detailOrder.payment.paymentId ? () => setRefundDialogOpen(true) : undefined
                }
              />
            )}

            <div className="vn-confirm-actions">
              {detailOrder.status === "READY" && (
                <button
                  type="button"
                  className="primary-button vn-touch-target"
                  disabled={Boolean(busyId)}
                  onClick={() => handleMarkServed(detailOrder)}
                >
                  {busyId ? "Updating…" : "Mark served"}
                </button>
              )}

              {canCancelStatus && !isPaidOrder && (
                <button
                  type="button"
                  className="danger-outline-button vn-touch-target"
                  disabled={Boolean(busyId)}
                  onClick={() => {
                    setCancelChoice("Customer requested");
                    setCancelOtherText("");
                    setCancelError("");
                    setCancelOpen(true);
                  }}
                >
                  Cancel order
                </button>
              )}

              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => setDetailOrder(null)}
                disabled={Boolean(busyId)}
              >
                Close
              </button>
            </div>
          </div>
        ) : null}
      </Modal>

      {/* Cancel Order Modal */}
      <Modal
        isOpen={cancelOpen && Boolean(detailOrder)}
        onClose={() => (busyId ? null : setCancelOpen(false))}
        title={detailOrder ? `Cancel ${detailOrder.orderNumber}` : "Cancel order"}
      >
        <div className="vn-stack">
          <p className="muted">Cancelling an accepted or preparing order cancels its department tickets.</p>
          {cancelError && <Alert type="error" message={cancelError} />}
          <fieldset className="vn-fieldset">
            <legend>Cancellation reason</legend>
            <div className="vn-radio-list">
              {CANCEL_REASONS.map((reason) => (
                <label key={reason} className="vn-radio-option">
                  <input
                    type="radio"
                    name="order-cancel-reason"
                    value={reason}
                    checked={cancelChoice === reason}
                    onChange={() => setCancelChoice(reason)}
                    disabled={Boolean(busyId)}
                  />
                  <span>{reason}</span>
                </label>
              ))}
            </div>
          </fieldset>

          {cancelChoice === "Other" && (
            <div className="vn-field">
              <label htmlFor="order-cancel-other">Reason (required)</label>
              <textarea
                id="order-cancel-other"
                rows={2}
                maxLength={200}
                value={cancelOtherText}
                onChange={(e) => setCancelOtherText(e.target.value)}
                placeholder="Enter cancellation reason (3–200 characters)…"
                disabled={Boolean(busyId)}
              />
            </div>
          )}

          <div className="vn-confirm-actions">
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={() => setCancelOpen(false)}
              disabled={Boolean(busyId)}
            >
              Keep order
            </button>
            <button
              type="button"
              className="danger-button vn-touch-target"
              onClick={handleConfirmCancel}
              disabled={Boolean(busyId)}
            >
              {busyId ? "Cancelling…" : "Confirm Cancel"}
            </button>
          </div>
        </div>
      </Modal>

      {/* Request Refund for Paid Order */}
      {detailOrder?.payment.paymentId && (
        <RequestRefundDialog
          isOpen={refundDialogOpen}
          onClose={() => setRefundDialogOpen(false)}
          paymentId={detailOrder.payment.paymentId}
          resourceName={detailOrder.resource}
          amountPaise={detailOrder.payment.amountPaise ?? detailOrder.totalPaise}
          refundedPaise={0}
          onSuccess={(msg) => setSuccessMsg(msg)}
        />
      )}
    </div>
  );
}
