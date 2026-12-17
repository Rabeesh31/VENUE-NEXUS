import { useCallback, useEffect, useState } from "react";
import type { LiveOpsMetrics, VenueLocation } from "../../types/domain";
import { ApiClientError, getOpsLive } from "../../services/apiClient";
import { formatInrFromPaise } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface LiveOperationsPageProps {
  venues: VenueLocation[];
  activeVenueId: string;
  onSelectVenue: (venueId: string) => void;
  onNavigateTab: (tab: "orders" | "queue" | "payments" | "refunds" | "pending" | "recovery") => void;
  pollIntervalMs?: number;
}

export default function LiveOperationsPage({
  venues,
  activeVenueId,
  onSelectVenue,
  onNavigateTab,
  pollIntervalMs = 10000
}: LiveOperationsPageProps) {
  const [metrics, setMetrics] = useState<LiveOpsMetrics | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [refreshError, setRefreshError] = useState(false);
  const [secondsAgo, setSecondsAgo] = useState(0);

  const loadMetrics = useCallback(
    async (silent = false) => {
      if (!activeVenueId) return;
      if (!silent) setLoading(true);
      setRefreshError(false);
      if (!silent) setError(null);
      try {
        const data = await getOpsLive(activeVenueId);
        setMetrics(data);
        setSecondsAgo(0);
      } catch (err) {
        if (err instanceof ApiClientError) {
          if (metrics && silent) {
            setRefreshError(true);
          } else {
            setError({
              status: err.errorData.status,
              message: err.errorData.message,
              traceId: err.errorData.traceId
            });
          }
        } else if (metrics) {
          setRefreshError(true);
        } else {
          setError({ message: "Couldn't load live operations metrics." });
        }
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [activeVenueId, metrics]
  );

  useEffect(() => {
    setMetrics(null);
    loadMetrics(false);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeVenueId]);

  useEffect(() => {
    const poll = window.setInterval(() => {
      loadMetrics(true);
    }, pollIntervalMs);
    return () => window.clearInterval(poll);
  }, [pollIntervalMs, loadMetrics]);

  useEffect(() => {
    const tick = window.setInterval(() => {
      setSecondsAgo((s) => s + 1);
    }, 1000);
    return () => window.clearInterval(tick);
  }, []);

  if (error?.status === 403) {
    return <AccessDeniedState message={error.message} />;
  }

  const allZero =
    metrics &&
    metrics.openTables === 0 &&
    metrics.pendingConfirmations === 0 &&
    metrics.ordersPlaced === 0 &&
    metrics.ordersPreparing === 0 &&
    metrics.ordersReady === 0 &&
    metrics.lateTickets === 0 &&
    metrics.unpaidTotalPaise === 0 &&
    metrics.paidTodayPaise === 0 &&
    metrics.failedPaymentsToday === 0 &&
    metrics.refundsWaitingApproval === 0 &&
    metrics.needsReviewCount === 0;

  const tiles = metrics
    ? [
        {
          id: "open-tables",
          label: "Open Tables",
          value: String(metrics.openTables),
          note: "Active customer sessions",
          target: "tables" as const,
          navTab: "payments" as const
        },
        {
          id: "pending-confirmations",
          label: "Pending Confirmations",
          value: String(metrics.pendingConfirmations),
          note: "Waiting for table activation",
          navTab: "pending" as const
        },
        {
          id: "orders-waiting",
          label: "Orders Waiting",
          value: String(metrics.ordersPlaced),
          note: "Placed, awaiting acceptance",
          navTab: "orders" as const
        },
        {
          id: "preparing",
          label: "Preparing",
          value: String(metrics.ordersPreparing),
          note: "In kitchen or bar",
          navTab: "queue" as const
        },
        {
          id: "ready",
          label: "Ready",
          value: String(metrics.ordersReady),
          note: "Waiting for waiter",
          navTab: "orders" as const
        },
        {
          id: "late-tickets",
          label: "Late Tickets",
          value: String(metrics.lateTickets),
          note: "Over 15 min in New",
          navTab: "queue" as const
        },
        {
          id: "unpaid-total",
          label: "Unpaid Total",
          value: formatInrFromPaise(metrics.unpaidTotalPaise),
          note: "Outstanding across open tables",
          navTab: "payments" as const
        },
        {
          id: "paid-today",
          label: "Paid Today",
          value: formatInrFromPaise(metrics.paidTodayPaise),
          note: "Verified payments today",
          navTab: "payments" as const
        },
        {
          id: "failed-payments",
          label: "Failed Payments Today",
          value: String(metrics.failedPaymentsToday),
          note: "Check with Re-verify if needed",
          navTab: "payments" as const
        },
        {
          id: "refunds-waiting",
          label: "Refunds Waiting for Approval",
          value: String(metrics.refundsWaitingApproval),
          note: "Pending manager decision",
          navTab: "refunds" as const
        },
        {
          id: "needs-review",
          label: "Needs Review",
          value: String(metrics.needsReviewCount),
          note: "Flagged for supervisor recovery",
          navTab: "recovery" as const
        }
      ]
    : [];

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Live Operations Dashboard</h2>
          <p className="muted" aria-live="polite">
            {metrics ? `Updated ${secondsAgo} s ago` : "Real-time venue snapshot"} · Auto-refreshes every 10s
          </p>
        </div>

        <div className="vn-toolbar-actions">
          {venues.length > 0 && (
            <div className="location-control">
              <label htmlFor="live-ops-venue-select">Venue</label>
              <select
                id="live-ops-venue-select"
                className="vn-touch-target"
                value={activeVenueId}
                onChange={(e) => onSelectVenue(e.target.value)}
              >
                {venues.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.name}
                  </option>
                ))}
              </select>
            </div>
          )}
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={() => loadMetrics(false)}
          >
            Refresh
          </button>
        </div>
      </div>

      {refreshError && (
        <Alert
          type="warning"
          message="Couldn't refresh. Showing the last data."
          actionLabel="Retry"
          onAction={() => loadMetrics(false)}
        />
      )}

      {error && (
        <Alert
          type="error"
          message={error.message}
          traceId={error.traceId}
          actionLabel="Retry"
          onAction={() => loadMetrics(false)}
        />
      )}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading live operations…" />
      ) : allZero ? (
        <EmptyState
          title="No activity yet today."
          message="Operational figures will appear as guests scan tables and place orders."
          actionLabel="Refresh"
          onAction={() => loadMetrics(false)}
        />
      ) : metrics ? (
        <div className="vn-ops-grid" role="region" aria-label="Live operational metrics">
          {tiles.map((tile) => (
            <button
              key={tile.id}
              type="button"
              className="vn-ops-tile vn-touch-target"
              onClick={() => onNavigateTab(tile.navTab)}
            >
              <span className="stat-label">{tile.label}</span>
              <strong className="vn-ops-value">{tile.value}</strong>
              <span className="stat-note">{tile.note}</span>
            </button>
          ))}
        </div>
      ) : null}
    </div>
  );
}
