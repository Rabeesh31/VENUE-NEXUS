interface AlertProps {
  type?: "error" | "success" | "warning" | "info";
  message: string;
  traceId?: string;
  onDismiss?: () => void;
  actionLabel?: string;
  onAction?: () => void;
}

export default function Alert({
  type = "error",
  message,
  traceId,
  onDismiss,
  actionLabel,
  onAction
}: AlertProps) {
  if (!message) return null;

  const ariaLive = type === "error" ? "assertive" : "polite";

  return (
    <div className={`vn-alert vn-alert-${type}`} role="alert" aria-live={ariaLive}>
      <div className="vn-alert-content">
        <span className="vn-alert-icon" aria-hidden="true">
          {type === "error" && "⚠"}
          {type === "success" && "✓"}
          {type === "warning" && "!"}
          {type === "info" && "ℹ"}
        </span>
        <div className="vn-alert-text">
          <p className="vn-alert-message">{message}</p>
          {traceId && (
            <p className="vn-alert-trace">
              Reference ID: <code>{traceId}</code>
            </p>
          )}
        </div>
      </div>
      <div className="vn-alert-actions">
        {actionLabel && onAction && (
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={onAction}
          >
            {actionLabel}
          </button>
        )}
        {onDismiss && (
          <button
            type="button"
            className="vn-alert-dismiss vn-touch-target"
            onClick={onDismiss}
            aria-label="Dismiss alert"
          >
            &times;
          </button>
        )}
      </div>
    </div>
  );
}
