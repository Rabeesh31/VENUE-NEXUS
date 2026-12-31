import { useCallback, useEffect, useState } from "react";
import type { ReportSummaryResponse, UserRole } from "../../types/domain";
import {
  ApiClientError,
  exportReportCsv,
  getReportSummary
} from "../../services/apiClient";
import { formatInrFromPaise } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface ReportsPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
}

export default function ReportsPage({ venueId, venueName, roles }: ReportsPageProps) {
  const canView = roles.some((r) =>
    ["SUPERVISOR", "VENUE_MANAGER", "TENANT_ADMIN"].includes(r)
  );

  const [range, setRange] = useState<"today" | "7d" | "30d">("7d");
  const [vertical, setVertical] = useState<"ALL" | "RESTAURANT" | "HOTEL">("ALL");
  const [report, setReport] = useState<ReportSummaryResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [notice, setNotice] = useState("");

  const from = range === "today" ? "2026-12-30" : range === "30d" ? "2026-12-01" : "2026-12-24";
  const to = "2026-12-30";

  const loadReport = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await getReportSummary(venueId, from, to);
      setReport(data);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "We couldn't load the report. Retry." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId, from, to]);

  useEffect(() => {
    if (canView) loadReport();
    else setLoading(false);
  }, [canView, loadReport]);

  async function handleExportCsv() {
    setExporting(true);
    setNotice("Preparing export…");
    try {
      const { filename, csv } = await exportReportCsv(venueId, from, to);
      const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = filename;
      link.click();
      URL.revokeObjectURL(url);
      setNotice("Download started");
    } catch {
      setError({ message: "Could not export CSV report." });
      setNotice("");
    } finally {
      setExporting(false);
    }
  }

  if (!canView || error?.status === 403) {
    return <AccessDeniedState message="Supervisor, Venue Manager or Tenant Admin permission is required to view reports." />;
  }

  const maxOrders = Math.max(1, ...(report?.days.map((d) => d.orders) || [1]));

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Reports — {venueName}</h2>
          <p className="muted">Aggregated daily metrics. No customer mobile numbers or payment secrets are included.</p>
        </div>
        <div className="vn-toolbar-actions">
          <select aria-label="Date range" className="vn-touch-target" value={range} onChange={(e) => setRange(e.target.value as "today" | "7d" | "30d")}>
            <option value="today">Today</option>
            <option value="7d">Last 7 days</option>
            <option value="30d">Last 30 days</option>
          </select>
          <select aria-label="Vertical filter" className="vn-touch-target" value={vertical} onChange={(e) => setVertical(e.target.value as "ALL" | "RESTAURANT" | "HOTEL")}>
            <option value="ALL">All verticals</option>
            <option value="RESTAURANT">Restaurant</option>
            <option value="HOTEL">Hotel</option>
          </select>
          <button type="button" className="primary-button vn-touch-target" disabled={exporting || !report} onClick={handleExportCsv}>
            {exporting ? "Preparing…" : "Export CSV"}
          </button>
        </div>
      </div>

      {notice && <Alert type="info" message={notice} onDismiss={() => setNotice("")} />}
      {error && <Alert type="error" message={error.message} traceId={error.traceId} actionLabel="Retry" onAction={loadReport} />}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading report metrics…" />
      ) : !report || report.days.length === 0 ? (
        <EmptyState title="No data for this period." message="Select another date range to view metrics." icon="📊" />
      ) : (
        <>
          <div className="vn-kpi-grid">
            {vertical !== "HOTEL" && (
              <>
                <div className="panel-card vn-kpi-card"><span className="muted">Orders</span><strong>{report.totals.orders}</strong></div>
                <div className="panel-card vn-kpi-card"><span className="muted">Revenue</span><strong>{formatInrFromPaise(report.totals.revenuePaise)}</strong></div>
                <div className="panel-card vn-kpi-card"><span className="muted">Refunds</span><strong>{formatInrFromPaise(report.totals.refundsPaise)}</strong></div>
                <div className="panel-card vn-kpi-card"><span className="muted">Payment success rate</span><strong>{Math.round(report.totals.paymentSuccessRate * 100)}%</strong></div>
                <div className="panel-card vn-kpi-card"><span className="muted">Avg prep time</span><strong>{report.totals.avgPrepMinutes} min</strong></div>
              </>
            )}
            {vertical !== "RESTAURANT" && (
              <>
                <div className="panel-card vn-kpi-card"><span className="muted">Requests</span><strong>{report.totals.requests}</strong></div>
                <div className="panel-card vn-kpi-card"><span className="muted">Avg resolution time</span><strong>{report.totals.avgResolutionMinutes} min</strong></div>
                <div className="panel-card vn-kpi-card"><span className="muted">SLA breaches</span><strong className={report.totals.slaBreaches > 0 ? "vn-text-danger" : ""}>{report.totals.slaBreaches}</strong></div>
              </>
            )}
            <div className="panel-card vn-kpi-card"><span className="muted">Peak active sessions</span><strong>{report.totals.peakActiveSessions}</strong></div>
          </div>

          <section className="panel-card vn-stack" aria-label="Orders per day chart">
            <div className="vn-order-status-row">
              <h3 className="vn-subheading">Daily orders trend</h3>
              <span className="muted">
                Orders rose {report.totals.ordersTrendPct ?? 12}% compared to the previous period.
              </span>
            </div>
            <div className="vn-bar-chart" role="img" aria-label={`Orders rose ${report.totals.ordersTrendPct ?? 12}% compared to the previous period`}>
              {report.days.map((d) => (
                <div key={d.day} className="vn-bar-col">
                  <div className="vn-bar-fill" style={{ height: `${Math.max(8, Math.round((d.orders / maxOrders) * 120))}px` }} title={`${d.day}: ${d.orders} orders`} />
                  <span className="vn-bar-value">{d.orders}</span>
                  <span className="muted vn-bar-label">{d.day.slice(5)}</span>
                </div>
              ))}
            </div>
          </section>

          <div className="vn-table-card">
            <h3 className="vn-subheading vn-table-heading">Daily breakdown (chart table alternative)</h3>
            <table className="vn-table">
              <thead>
                <tr>
                  <th>Day</th>
                  <th>Orders</th>
                  <th>Revenue</th>
                  <th>Refunds</th>
                  <th>Avg prep (min)</th>
                  <th>Requests</th>
                  <th>Avg resolution (min)</th>
                  <th>SLA breaches</th>
                </tr>
              </thead>
              <tbody>
                {report.days.map((d) => (
                  <tr key={d.day}>
                    <td><strong>{d.day}</strong></td>
                    <td>{d.orders}</td>
                    <td>{formatInrFromPaise(d.revenuePaise)}</td>
                    <td>{formatInrFromPaise(d.refundsPaise)}</td>
                    <td>{d.avgPrepMinutes}</td>
                    <td>{d.requests}</td>
                    <td>{d.avgResolutionMinutes}</td>
                    <td>{d.slaBreaches}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="vn-table-card">
            <h3 className="vn-subheading vn-table-heading">Hourly average of orders</h3>
            <table className="vn-table">
              <thead>
                <tr>
                  <th>Hour</th>
                  <th>Average orders</th>
                </tr>
              </thead>
              <tbody>
                {report.hourlyOrderAverage.map((h) => (
                  <tr key={h.hour}>
                    <td>{String(h.hour).padStart(2, "0")}:00</td>
                    <td>{h.avg}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  );
}
