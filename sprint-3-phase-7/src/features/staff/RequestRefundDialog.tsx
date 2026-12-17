import { useEffect, useState } from "react";
import Modal from "../../components/shared/Modal";
import Alert from "../../components/shared/Alert";
import { ApiClientError, requestStaffRefund } from "../../services/apiClient";
import { formatInrFromPaise, generateUuid, parseRupeesToPaise } from "../../utils/format";

interface RequestRefundDialogProps {
  isOpen: boolean;
  onClose: () => void;
  paymentId: string;
  resourceName: string;
  amountPaise: number;
  refundedPaise: number;
  onSuccess: (message: string) => void;
}

const REFUND_REASONS = ["Wrong item", "Quality", "Duplicate payment", "Other"] as const;

export default function RequestRefundDialog({
  isOpen,
  onClose,
  paymentId,
  resourceName,
  amountPaise,
  refundedPaise,
  onSuccess
}: RequestRefundDialogProps) {
  const refundablePaise = Math.max(0, amountPaise - refundedPaise);
  const [amountRupees, setAmountRupees] = useState("");
  const [reasonChoice, setReasonChoice] = useState<(typeof REFUND_REASONS)[number]>("Wrong item");
  const [otherReason, setOtherReason] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (isOpen) {
      setAmountRupees((refundablePaise / 100).toFixed(2));
      setReasonChoice("Wrong item");
      setOtherReason("");
      setError("");
      setBusy(false);
    }
  }, [isOpen, refundablePaise]);

  async function handleSubmit() {
    setError("");
    const parsedPaise = parseRupeesToPaise(amountRupees);
    if (parsedPaise === null || parsedPaise <= 0) {
      setError("Enter a valid refund amount greater than ₹0.00.");
      return;
    }
    if (parsedPaise > refundablePaise) {
      setError(`Amount can't be more than ${formatInrFromPaise(refundablePaise)}.`);
      return;
    }

    const finalReason =
      reasonChoice === "Other" ? otherReason.trim() : reasonChoice;
    if (reasonChoice === "Other" && (finalReason.length < 3 || finalReason.length > 200)) {
      setError("Please enter a reason between 3 and 200 characters.");
      return;
    }

    setBusy(true);
    try {
      await requestStaffRefund(
        {
          paymentId,
          amountPaise: parsedPaise,
          reason: finalReason
        },
        generateUuid()
      );
      onSuccess(`Refund of ${formatInrFromPaise(parsedPaise)} requested for ${resourceName}.`);
      onClose();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.errorData.message);
      } else {
        setError("Could not submit refund request.");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal isOpen={isOpen} onClose={busy ? () => {} : onClose} title="Request refund">
      <div className="vn-stack">
        <div className="vn-summary-box">
          <div className="vn-summary-row">
            <span>Table</span>
            <strong>{resourceName}</strong>
          </div>
          <div className="vn-summary-row">
            <span>Paid amount</span>
            <strong>{formatInrFromPaise(amountPaise)}</strong>
          </div>
          <div className="vn-summary-row">
            <span>Refundable remaining</span>
            <strong>{formatInrFromPaise(refundablePaise)}</strong>
          </div>
        </div>

        {error && <Alert type="error" message={error} />}

        <div className="vn-field">
          <label htmlFor="refund-amount-input">Amount (₹)</label>
          <input
            id="refund-amount-input"
            type="text"
            inputMode="decimal"
            className="vn-touch-target"
            value={amountRupees}
            onChange={(e) => setAmountRupees(e.target.value)}
            disabled={busy}
          />
        </div>

        <fieldset className="vn-fieldset">
          <legend>Reason</legend>
          <div className="vn-radio-list">
            {REFUND_REASONS.map((reason) => (
              <label key={reason} className="vn-radio-option">
                <input
                  type="radio"
                  name="refund-reason"
                  value={reason}
                  checked={reasonChoice === reason}
                  onChange={() => setReasonChoice(reason)}
                  disabled={busy}
                />
                <span>{reason}</span>
              </label>
            ))}
          </div>
        </fieldset>

        {reasonChoice === "Other" && (
          <div className="vn-field">
            <label htmlFor="refund-other-reason">Reason details (required)</label>
            <textarea
              id="refund-other-reason"
              rows={2}
              maxLength={200}
              value={otherReason}
              onChange={(e) => setOtherReason(e.target.value)}
              placeholder="Describe why this refund is requested…"
              disabled={busy}
            />
          </div>
        )}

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
            disabled={busy || refundablePaise <= 0}
          >
            {busy ? "Requesting…" : "Request refund"}
          </button>
        </div>
      </div>
    </Modal>
  );
}
