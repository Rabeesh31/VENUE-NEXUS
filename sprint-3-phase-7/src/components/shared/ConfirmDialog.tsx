import { useRef } from "react";
import Modal from "./Modal";

interface ConfirmDialogProps {
  isOpen: boolean;
  onClose: () => void;
  onConfirm: () => void;
  title?: string;
  message: string;
  confirmLabel?: string;
  cancelLabel?: string;
  variant?: "danger" | "warning" | "primary";
  isBusy?: boolean;
}

export default function ConfirmDialog({
  isOpen,
  onClose,
  onConfirm,
  title = "Confirm Action",
  message,
  confirmLabel = "Confirm",
  cancelLabel = "Cancel",
  variant = "danger",
  isBusy = false
}: ConfirmDialogProps) {
  const safeButtonRef = useRef<HTMLButtonElement | null>(null);
  const isDestructive = variant === "danger";

  return (
    <Modal
      isOpen={isOpen}
      onClose={isBusy ? () => {} : onClose}
      title={title}
      maxWidth="460px"
      role={isDestructive ? "alertdialog" : "dialog"}
      closeOnEscape={!isDestructive && !isBusy}
      closeOnBackdrop={!isDestructive && !isBusy}
      initialFocusRef={safeButtonRef}
    >
      <div className="vn-confirm-content">
        <p className="vn-confirm-message">{message}</p>
        <div className="vn-confirm-actions">
          <button
            ref={safeButtonRef}
            type="button"
            className="secondary-button vn-touch-target"
            onClick={onClose}
            disabled={isBusy}
          >
            {cancelLabel}
          </button>
          <button
            type="button"
            className={`${isDestructive ? "danger-button" : "primary-button"} vn-touch-target`}
            onClick={onConfirm}
            disabled={isBusy}
          >
            {isBusy ? "Processing…" : confirmLabel}
          </button>
        </div>
      </div>
    </Modal>
  );
}
