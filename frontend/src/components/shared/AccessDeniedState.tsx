import EmptyState from "./EmptyState";

interface AccessDeniedStateProps {
  title?: string;
  message?: string;
}

export default function AccessDeniedState({
  title = "Access denied",
  message = "You do not have permission to view or manage this section."
}: AccessDeniedStateProps) {
  return (
    <div className="vn-page-card" role="region" aria-label={title}>
      <EmptyState title={title} message={message} icon="🔒" />
    </div>
  );
}
