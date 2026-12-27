interface StatusBadgeProps {
  status: string;
  labelOverride?: string;
}

export default function StatusBadge({ status, labelOverride }: StatusBadgeProps) {
  const norm = String(status || "").toUpperCase();

  let icon = "●";
  let label = labelOverride || norm || "Unknown";
  let variant = "muted";

  if (norm === "ACTIVE" || norm === "AVAILABLE" || norm === "PLACED" || norm === "CONFIRMED") {
    icon = "✓";
    label =
      labelOverride ||
      (norm === "AVAILABLE"
        ? "Available"
        : norm === "PLACED"
          ? "Order received"
          : norm === "CONFIRMED"
            ? "Confirmed"
            : "Active");
    variant = "success";
  } else if (norm === "OCCUPIED" || norm === "IN_USE") {
    icon = "⏳";
    label = labelOverride || "In use";
    variant = "warning";
  } else if (norm === "REQUESTED" || norm === "PENDING_STAFF_CONFIRMATION") {
    icon = "⏱";
    label = labelOverride || "Requested";
    variant = "info";
  } else if (norm === "REVOKED" || norm === "OUT_OF_SERVICE" || norm === "REJECTED") {
    icon = "✕";
    label =
      labelOverride ||
      (norm === "OUT_OF_SERVICE" ? "Out of service" : norm === "REJECTED" ? "Rejected" : "Revoked");
    variant = "danger";
  } else if (norm === "EXPIRED" || norm === "ALREADY_HANDLED" || norm === "NONE") {
    icon = norm === "NONE" ? "○" : "⊘";
    label =
      labelOverride ||
      (norm === "EXPIRED"
        ? "Expired"
        : norm === "ALREADY_HANDLED"
          ? "Already handled"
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
