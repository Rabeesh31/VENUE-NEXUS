import { useEffect, useState } from "react";
import type { OfflineSettlementMethod, OpenBillSession } from "../../types/domain";
import { ApiClientError, settleSessionOffline } from "../../services/apiClient";
import { formatInrFromPaise } from "../../utils/format";
import Modal from "../../components/shared/Modal";
import Alert from "../../components/shared/Alert";

interface OfflineSettlementDialogProps {
  isOpen: boolean;
  onClose: () => void;
  session: OpenBillSession | null;
  onSuccess: (message: string) => void;
}

const METHODS: Array<{ value: OfflineSettlementMethod; label: string }> = [
  { value: "CASH", label: "Cash" },
  { value: "CARD", label: "Card Terminal" },
  { value: "UPI", label: "UPI Outside App" },
  { value: "OTHER", label: "Other" }
];

export default function OfflineSettlementDialog({
  isOpen,
  onClose,
  session,
  onSuccess
}: OfflineSettlementDialogProps) {
  const [method, setMethod] = useState<OfflineSettlementMethod>("CASH");
  const [reference, setReference] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (isOpen) {
      setMethod("CASH");
      setReference("");
      setReason("");
      setError("");
      setBusy(false);
    }
  }, [isOpen, session?.sessionId]);

  async function handleSubmit() {
    if (!session) return;
    setError("");
    if (!reference.trim()) {
      setError("Reference is required.");
      return;
    }
    if (!reason.trim()) {
      setError("Reason is required.");
      return;
    }

    setBusy(true);
    try {
      const res = await settleSessionOffline(session.sessionId, {
        method,
        reference: reference.trim(),
        reason: reason.trim()
      });
      onSuccess(res.message || "Bill settled. Session closed.");
      onClose();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.errorData.message);
      } else {
        setError("Could not record offline settlement.");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal
      isOpen={isOpen && Boolean(session)}
      onClose={busy ? () => {} : onClose}
      title="Settle this bill outside the app?"
    >
      {session && (
        <div className="vn-stack">
          <div className="vn-summary-box">
            <div className="vn-summary-row">
              <span>Table</span>
              <strong>{session.resourceName}</strong>
            </div>
            <div className="vn-summary-row">
              <span>Amount</span>
              <strong>{formatInrFromPaise(session.outstandingPaise)}</strong>
            </div>
          </div>

          {error && <Alert type="error" message={error} />}

          <div className="vn-field">
            <label htmlFor="offline-method-select">Method</label>
            <select
              id="offline-method-select"
              className="vn-touch-target"
              value={method}
              onChange={(e) => setMethod(e.target.value as OfflineSettlementMethod)}
              disabled={busy}
            >
              {METHODS.map((m) => (
                <option key={m.value} value={m.value}>
                  {m.label}
                </option>
              ))}
            </select>
          </div>

          <div className="vn-field">
            <label htmlFor="offline-reference-input">Reference (required)</label>
            <input
              id="offline-reference-input"
              type="text"
              className="vn-touch-target"
              maxLength={80}
              value={reference}
              onChange={(e) => setReference(e.target.value)}
              placeholder="e.g. Receipt #402 or POS slip ID"
              disabled={busy}
            />
          </div>

          <div className="vn-field">
            <label htmlFor="offline-reason-input">Reason (required)</label>
            <textarea
              id="offline-reason-input"
              rows={2}
              maxLength={200}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Why was this bill settled outside the app?"
              disabled={busy}
            />
          </div>

          <div className="vn-confirm-actions">
            <button
              type="button"
              className="secondary-button vn-touch-target"
              onClick={onClose}
              disabled={busy}
            >
              Cancel
            </button>
            <button
              type="button"
              className="primary-button vn-touch-target"
              onClick={handleSubmit}
              disabled={busy}
            >
              {busy ? "Recording…" : "Record Settlement"}
            </button>
          </div>
        </div>
      )}
    </Modal>
  );
}
