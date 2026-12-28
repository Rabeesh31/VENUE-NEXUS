interface EmptyStateProps {
  title: string;
  message: string;
  actionLabel?: string;
  onAction?: () => void;
  icon?: string;
}

export default function EmptyState({
  title,
  message,
  actionLabel,
  onAction,
  icon = "📂"
}: EmptyStateProps) {
  return (
    <div className="vn-empty-state">
      <div className="vn-empty-icon" aria-hidden="true">
        {icon}
      </div>
      <h3 className="vn-empty-title">{title}</h3>
      <p className="vn-empty-message muted">{message}</p>
      {actionLabel && onAction && (
        <button type="button" className="primary-button vn-touch-target" onClick={onAction}>
          {actionLabel}
        </button>
      )}
    </div>
  );
}
