import { useCallback, useEffect, useState } from "react";
import type { CommandCentreResponse, UserRole } from "../../types/domain";
import { ApiClientError, getCommandCentre } from "../../services/apiClient";
import { formatInrFromPaise, formatRelativeTime } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import StatusBadge from "../../components/shared/StatusBadge";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface CommandCentrePageProps {
  roles: UserRole[];
  onOpenLocation: (locationId: string) => void;
}

export default function CommandCentrePage({ roles, onOpenLocation }: CommandCentrePageProps) {
  const isTenantAdmin = roles.some((r) => ["TENANT_ADMIN", "PLATFORM_ADMIN"].includes(r));

  const [data, setData] = useState<CommandCentreResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);

  const loadSummary = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await getCommandCentre();
      setData(res);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Unable to load Command Centre summary." });
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (isTenantAdmin) loadSummary();
    else setLoading(false);
  }, [isTenantAdmin, loadSummary]);

  if (!isTenantAdmin || error?.status === 403) {
    return <AccessDeniedState message="You don't have access." />;
  }

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Command Centre</h2>
          <p className="muted">
            Cross-location overview for tenant administrators.
            {data ? ` Last updated ${formatRelativeTime(data.updatedAt)}.` : ""}
          </p>
        </div>
        <button type="button" className="secondary-button vn-touch-target" onClick={loadSummary}>
          Refresh
        </button>
      </div>

      {error && <Alert type="error" message={error.message} traceId={error.traceId} actionLabel="Retry" onAction={loadSummary} />}

      {loading ? (
        <LoadingSkeleton rows={3} message="Loading locations…" />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Location</th>
                <th>Orders today</th>
                <th>Revenue today</th>
                <th>Open requests</th>
                <th>SLA breaches</th>
                <th>Failed payments</th>
                <th>Pending refunds</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {(data?.locations || []).map((loc) => (
                <tr key={loc.locationId}>
                  <td>
                    <button
                      type="button"
                      className="vn-link-button"
                      onClick={() => onOpenLocation(loc.locationId)}
                    >
                      <strong>{loc.name}</strong>
                    </button>
                  </td>
                  <td>{loc.ordersToday}</td>
                  <td>{formatInrFromPaise(loc.revenueTodayPaise)}</td>
                  <td>{loc.openRequests}</td>
                  <td className={loc.slaBreaches > 0 ? "vn-text-danger" : ""}>{loc.slaBreaches}</td>
                  <td>{loc.failedPayments}</td>
                  <td>{loc.pendingRefunds}</td>
                  <td><StatusBadge status={loc.status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
