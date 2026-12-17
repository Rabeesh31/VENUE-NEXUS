import { useCallback, useEffect, useState } from "react";
import type {
  QrIssueResult,
  QrPrintSheetResult,
  ResourceStatus,
  VenueLocation,
  VenueTableResource
} from "../../types/domain";
import {
  ApiClientError,
  getTableQrPrintSheet,
  getVenueTables,
  issueTableQr,
  reissueTableQr,
  revokeTableQr,
  updateTableStatus
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import StatusBadge from "../../components/shared/StatusBadge";
import ConfirmDialog from "../../components/shared/ConfirmDialog";
import AccessDeniedState from "../../components/shared/AccessDeniedState";
import QrPreviewModal from "./QrPreviewModal";

interface VenueAndTablesPageProps {
  venues: VenueLocation[];
  activeVenueId: string;
  onSelectVenue: (venueId: string) => void;
}

export default function VenueAndTablesPage({
  venues,
  activeVenueId,
  onSelectVenue
}: VenueAndTablesPageProps) {
  const [tables, setTables] = useState<VenueTableResource[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [busyId, setBusyId] = useState<string | null>(null);

  // In-memory QR preview & print sheet (never stored in browser storage)
  const [previewTable, setPreviewTable] = useState<VenueTableResource | null>(null);
  const [oneTimeQr, setOneTimeQr] = useState<QrIssueResult | null>(null);
  const [printSheet, setPrintSheet] = useState<QrPrintSheetResult | null>(null);

  // Danger confirm dialog for Revoke or Re-issue
  const [confirmState, setConfirmState] = useState<{
    isOpen: boolean;
    action: "REVOKE" | "REISSUE";
    table: VenueTableResource | null;
  }>({ isOpen: false, action: "REVOKE", table: null });

  const activeVenue = venues.find((v) => v.id === activeVenueId);

  const loadTables = useCallback(async () => {
    if (!activeVenueId) {
      setTables([]);
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    // Clear any in-memory QR preview on venue change
    setPreviewTable(null);
    setOneTimeQr(null);
    setPrintSheet(null);

    try {
      const list = await getVenueTables(activeVenueId);
      setTables(list);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load venue tables." });
      }
    } finally {
      setLoading(false);
    }
  }, [activeVenueId]);

  useEffect(() => {
    loadTables();
  }, [loadTables]);

  async function handleIssueQr(table: VenueTableResource) {
    setBusyId(table.id);
    setError(null);
    setSuccessMsg("");
    try {
      const issued = await issueTableQr(table.id);
      setTables((prev) =>
        prev.map((t) =>
          t.id === table.id ? { ...t, qrStatus: "ACTIVE", qrVersion: issued.qrVersion } : t
        )
      );
      setPreviewTable(table);
      setOneTimeQr(issued);
      setPrintSheet(null);
      setSuccessMsg(`QR issued for ${table.displayName}.`);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Failed to issue QR code." });
      }
    } finally {
      setBusyId(null);
    }
  }

  async function handleConfirmAction() {
    const { action, table } = confirmState;
    if (!table) return;
    setBusyId(table.id);
    setError(null);

    try {
      if (action === "REVOKE") {
        const updated = await revokeTableQr(table.id);
        setTables((prev) => prev.map((t) => (t.id === table.id ? updated : t)));
        setSuccessMsg(`QR revoked for ${table.displayName}.`);
        setConfirmState({ isOpen: false, action: "REVOKE", table: null });
      } else {
        const reissued = await reissueTableQr(table.id);
        setTables((prev) =>
          prev.map((t) =>
            t.id === table.id ? { ...t, qrStatus: "ACTIVE", qrVersion: reissued.qrVersion } : t
          )
        );
        setConfirmState({ isOpen: false, action: "REISSUE", table: null });
        setPreviewTable(table);
        setOneTimeQr(reissued);
        setPrintSheet(null);
        setSuccessMsg(`QR re-issued for ${table.displayName} (v${reissued.qrVersion}).`);
      }
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: `Failed to ${action.toLowerCase()} QR code.` });
      }
    } finally {
      setBusyId(null);
    }
  }

  async function handleDownloadPrintSheet(table: VenueTableResource) {
    setBusyId(table.id);
    setError(null);
    try {
      const sheet = await getTableQrPrintSheet(table.id);
      setPreviewTable(table);
      setOneTimeQr(null);
      setPrintSheet(sheet);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Unable to load A4 QR print sheet." });
      }
    } finally {
      setBusyId(null);
    }
  }

  async function handleStatusChange(table: VenueTableResource, nextStatus: ResourceStatus) {
    setBusyId(table.id);
    setError(null);
    try {
      const updated = await updateTableStatus(table.id, nextStatus);
      setTables((prev) => prev.map((t) => (t.id === table.id ? updated : t)));
      setSuccessMsg(`${table.displayName} status updated.`);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Could not update table status." });
      }
    } finally {
      setBusyId(null);
    }
  }

  if (error?.status === 403) {
    return <AccessDeniedState message={error.message} />;
  }

  return (
    <section className="vn-feature-container" aria-label="Venue and tables">
      <div className="vn-feature-header">
        <div>
          <h2>Venue &amp; Tables</h2>
          <p className="muted">
            Manage table availability and QR lifecycle for{" "}
            <strong>{activeVenue?.name || "selected venue"}</strong>.
          </p>
        </div>

        <div className="location-control">
          <label htmlFor="venue-select">Active venue</label>
          <select
            id="venue-select"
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
      </div>

      {successMsg && (
        <Alert type="success" message={successMsg} onDismiss={() => setSuccessMsg("")} />
      )}
      {error && (
        <Alert
          type="error"
          message={error.message}
          traceId={error.traceId}
          actionLabel="Retry"
          onAction={loadTables}
          onDismiss={() => setError(null)}
        />
      )}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading venue and tables…" />
      ) : tables.length === 0 ? (
        <EmptyState
          title="No tables found"
          message="No tables are configured for this venue yet."
          icon="🪑"
        />
      ) : (
        <>
          <div className="vn-table-wrapper vn-staff-table-desktop">
            <table className="vn-table" aria-label="Venue tables and QR codes">
              <thead>
                <tr>
                  <th scope="col">Table</th>
                  <th scope="col">Space</th>
                  <th scope="col">Table Status</th>
                  <th scope="col">QR</th>
                </tr>
              </thead>
              <tbody>
                {tables.map((table) => {
                  const hasActiveQr = table.qrStatus === "ACTIVE";
                  const isBusy = busyId === table.id;

                  return (
                    <tr key={table.id}>
                      <td>
                        <strong>{table.displayName}</strong>{" "}
                        <span className="vn-version-pill">{table.code}</span>
                      </td>
                      <td className="muted">{table.spaceName || "—"}</td>
                      <td>
                        <div className="vn-status-cell">
                          <StatusBadge status={table.status} />
                          <label htmlFor={`status-${table.id}`} className="vn-sr-only">
                            Change status for {table.displayName}
                          </label>
                          <select
                            id={`status-${table.id}`}
                            className="vn-status-select vn-touch-target"
                            value={table.status}
                            disabled={isBusy}
                            onChange={(e) =>
                              handleStatusChange(table, e.target.value as ResourceStatus)
                            }
                          >
                            <option value="AVAILABLE">Available</option>
                            <option value="OCCUPIED">In use</option>
                            <option value="OUT_OF_SERVICE">Out of service</option>
                          </select>
                        </div>
                      </td>
                      <td>
                        <div className="vn-qr-col">
                          <div className="vn-qr-status-line">
                            <StatusBadge status={table.qrStatus} />
                            {table.qrVersion && (
                              <span className="vn-version-pill">v{table.qrVersion}</span>
                            )}
                          </div>
                          <div className="vn-row-actions">
                            {hasActiveQr ? (
                              <>
                                <button
                                  type="button"
                                  className="secondary-button vn-touch-target"
                                  disabled={isBusy}
                                  onClick={() =>
                                    setConfirmState({ isOpen: true, action: "REISSUE", table })
                                  }
                                >
                                  Re-issue
                                </button>
                                <button
                                  type="button"
                                  className="secondary-button vn-touch-target"
                                  disabled={isBusy}
                                  onClick={() => handleDownloadPrintSheet(table)}
                                >
                                  A4 Print Sheet
                                </button>
                                <button
                                  type="button"
                                  className="danger-button vn-touch-target"
                                  disabled={isBusy}
                                  onClick={() =>
                                    setConfirmState({ isOpen: true, action: "REVOKE", table })
                                  }
                                >
                                  Revoke
                                </button>
                              </>
                            ) : (
                              <button
                                type="button"
                                className="primary-button vn-touch-target"
                                disabled={isBusy}
                                onClick={() => handleIssueQr(table)}
                              >
                                {isBusy ? "Issuing…" : "Issue QR"}
                              </button>
                            )}
                          </div>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          <div className="vn-staff-cards-mobile">
            {tables.map((table) => {
              const hasActiveQr = table.qrStatus === "ACTIVE";
              const isBusy = busyId === table.id;

              return (
                <article key={table.id} className="vn-mobile-staff-card">
                  <div className="vn-mobile-staff-card-top">
                    <strong>{table.displayName}</strong>
                    <StatusBadge status={table.status} />
                  </div>
                  <div className="vn-qr-status-line">
                    <StatusBadge status={table.qrStatus} />
                    {table.qrVersion && (
                      <span className="vn-version-pill">v{table.qrVersion}</span>
                    )}
                  </div>
                  <div className="vn-row-actions">
                    {hasActiveQr ? (
                      <>
                        <button
                          type="button"
                          className="secondary-button vn-touch-target"
                          disabled={isBusy}
                          onClick={() =>
                            setConfirmState({ isOpen: true, action: "REISSUE", table })
                          }
                        >
                          Re-issue
                        </button>
                        <button
                          type="button"
                          className="secondary-button vn-touch-target"
                          disabled={isBusy}
                          onClick={() => handleDownloadPrintSheet(table)}
                        >
                          A4 Print Sheet
                        </button>
                        <button
                          type="button"
                          className="danger-button vn-touch-target"
                          disabled={isBusy}
                          onClick={() =>
                            setConfirmState({ isOpen: true, action: "REVOKE", table })
                          }
                        >
                          Revoke
                        </button>
                      </>
                    ) : (
                      <button
                        type="button"
                        className="primary-button vn-touch-target"
                        disabled={isBusy}
                        onClick={() => handleIssueQr(table)}
                      >
                        Issue QR
                      </button>
                    )}
                  </div>
                </article>
              );
            })}
          </div>
        </>
      )}

      <QrPreviewModal
        isOpen={Boolean(previewTable && (oneTimeQr || printSheet))}
        onClose={() => {
          setPreviewTable(null);
          setOneTimeQr(null);
          setPrintSheet(null);
        }}
        resource={previewTable}
        venueName={activeVenue?.name || "Venue Nexus"}
        qrData={oneTimeQr}
        printSheet={printSheet}
      />

      <ConfirmDialog
        isOpen={confirmState.isOpen}
        onClose={() =>
          !busyId && setConfirmState({ isOpen: false, action: "REVOKE", table: null })
        }
        onConfirm={handleConfirmAction}
        title={confirmState.action === "REVOKE" ? "Revoke QR code?" : "Re-issue QR code?"}
        message={
          confirmState.action === "REVOKE"
            ? "Revoking stops this code from working immediately and ends any open session."
            : `Re-issuing invalidates the current QR code for ${confirmState.table?.displayName} and creates a new code.`
        }
        confirmLabel={confirmState.action === "REVOKE" ? "Revoke" : "Re-issue"}
        cancelLabel="Cancel"
        variant={confirmState.action === "REVOKE" ? "danger" : "warning"}
        isBusy={Boolean(busyId)}
      />
    </section>
  );
}
