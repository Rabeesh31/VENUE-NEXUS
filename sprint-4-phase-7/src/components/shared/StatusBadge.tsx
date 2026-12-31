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
    norm === "IN_PROGRESS" ||
    norm === "PROCESSING" ||
    norm === "NEEDS_REVIEW" ||
    norm === "REOPENED" ||
    norm === "ATTENTION" ||
    norm === "DUE_SOON" ||
    norm === "SKIPPED"
  ) {
    icon = "⏳";
    label =
      labelOverride ||
      (norm === "PREPARING"
        ? "Preparing"
        : norm === "IN_PROGRESS"
          ? "In progress"
          : norm === "PROCESSING"
            ? "Processing"
            : norm === "NEEDS_REVIEW"
              ? "Needs review"
              : norm === "REOPENED"
                ? "Reopened"
                : norm === "ATTENTION"
                  ? "Attention"
                  : norm === "DUE_SOON"
                    ? "Due soon"
                    : norm === "SKIPPED"
                      ? "Skipped"
                      : "In use");
    variant = "warning";
  } else if (
    norm === "REQUESTED" ||
    norm === "PENDING_STAFF_CONFIRMATION" ||
    norm === "ACCEPTED" ||
    norm === "NEW" ||
    norm === "CREATED" ||
    norm === "DRY_RUN" ||
    norm === "DONE" ||
    norm === "NORMAL" ||
    norm === "HIGH"
  ) {
    icon = norm === "DONE" || norm === "NORMAL" ? "✓" : norm === "HIGH" ? "!" : "⏱";
    label =
      labelOverride ||
      (norm === "ACCEPTED"
        ? "Accepted"
        : norm === "NEW"
          ? "New"
          : norm === "CREATED"
            ? "Pending"
            : norm === "DRY_RUN"
              ? "Dry run"
              : norm === "DONE"
                ? "Done"
                : norm === "NORMAL"
                  ? "Normal"
                  : norm === "HIGH"
                    ? "High priority"
                    : "Requested");
    variant = norm === "DONE" || norm === "NORMAL" ? "success" : norm === "HIGH" ? "danger" : "info";
  } else if (
    norm === "REVOKED" ||
    norm === "OUT_OF_SERVICE" ||
    norm === "REJECTED" ||
    norm === "FAILED" ||
    norm === "CANCELLED" ||
    norm === "BREACHED" ||
    norm === "ESCALATED_2" ||
    norm === "BROKEN" ||
    norm === "OVERDUE"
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
              : norm === "BREACHED"
                ? "Breached"
                : norm === "ESCALATED_2"
                  ? "Escalated 2"
                  : norm === "BROKEN"
                    ? "Broken"
                    : norm === "OVERDUE"
                      ? "Overdue"
                      : "Revoked");
    variant = "danger";
  } else if (
    norm === "EXPIRED" ||
    norm === "ALREADY_HANDLED" ||
    norm === "NONE" ||
    norm === "UNPAID" ||
    norm === "ENDED"
  ) {
    icon = norm === "NONE" ? "○" : "⊘";
    label =
      labelOverride ||
      (norm === "EXPIRED"
        ? "Expired"
        : norm === "ALREADY_HANDLED"
          ? "Already handled"
          : norm === "UNPAID"
            ? "Unpaid"
            : norm === "ENDED"
              ? "Ended"
              : "None");
    variant = "muted";
  } else if (norm === "MATCHED" || norm === "OK") {
    icon = "✓";
    label = labelOverride || (norm === "OK" ? "OK" : "Matched");
    variant = "success";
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
