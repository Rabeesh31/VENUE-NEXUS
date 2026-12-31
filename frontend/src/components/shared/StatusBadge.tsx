interface StatusBadgeProps {
  status: string;
  labelOverride?: string;
}

export default function StatusBadge({ status, labelOverride }: StatusBadgeProps) {
  const norm = String(status || "").toUpperCase();

  let icon = "●";
  let label = labelOverride || norm || "Unknown";
  let variant = "muted";

  if (
    norm === "ACTIVE" ||
    norm === "AVAILABLE" ||
    norm === "PLACED" ||
    norm === "CONFIRMED" ||
    norm === "PAID" ||
    norm === "COMPLETED" ||
    norm === "READY" ||
    norm === "SERVED" ||
    norm === "APPROVED"
  ) {
    icon = "✓";
    label =
      labelOverride ||
      (norm === "AVAILABLE"
        ? "Available"
        : norm === "PLACED"
          ? "Order received"
          : norm === "CONFIRMED"
            ? "Confirmed"
            : norm === "PAID"
              ? "Paid"
              : norm === "COMPLETED"
                ? "Completed"
                : norm === "READY"
                  ? "Ready"
                  : norm === "SERVED"
                    ? "Served"
                    : norm === "APPROVED"
                      ? "Approved"
                      : "Active");
    variant = "success";
  } else if (
    norm === "OCCUPIED" ||
    norm === "IN_USE" ||
    norm === "PREPARING" ||
    norm === "PROCESSING" ||
    norm === "NEEDS_REVIEW"
  ) {
    icon = "⏳";
    label =
      labelOverride ||
      (norm === "PREPARING"
        ? "Preparing"
        : norm === "PROCESSING"
          ? "Processing"
          : norm === "NEEDS_REVIEW"
            ? "Needs review"
            : "In use");
    variant = "warning";
  } else if (
    norm === "REQUESTED" ||
    norm === "PENDING_STAFF_CONFIRMATION" ||
    norm === "ACCEPTED" ||
    norm === "NEW" ||
    norm === "CREATED"
  ) {
    icon = "⏱";
    label =
      labelOverride ||
      (norm === "ACCEPTED"
        ? "Accepted"
        : norm === "NEW"
          ? "New"
          : norm === "CREATED"
            ? "Pending"
            : "Requested");
    variant = "info";
  } else if (
    norm === "REVOKED" ||
    norm === "OUT_OF_SERVICE" ||
    norm === "REJECTED" ||
    norm === "FAILED" ||
    norm === "CANCELLED"
  ) {
    icon = "✕";
    label =
      labelOverride ||
      (norm === "OUT_OF_SERVICE"
        ? "Out of service"
        : norm === "REJECTED"
          ? "Rejected"
          : norm === "FAILED"
            ? "Failed"
            : norm === "CANCELLED"
              ? "Cancelled"
              : "Revoked");
    variant = "danger";
  } else if (norm === "EXPIRED" || norm === "ALREADY_HANDLED" || norm === "NONE" || norm === "UNPAID") {
    icon = norm === "NONE" ? "○" : "⊘";
    label =
      labelOverride ||
      (norm === "EXPIRED"
        ? "Expired"
        : norm === "ALREADY_HANDLED"
          ? "Already handled"
          : norm === "UNPAID"
            ? "Unpaid"
            : "None");
    variant = "muted";
  }

  return (
    <span className={`vn-badge vn-badge-${variant}`}>
      <span className="vn-badge-icon" aria-hidden="true">
        {icon}
      </span>
      <span className="vn-badge-text">{label}</span>
    </span>
  );
}
