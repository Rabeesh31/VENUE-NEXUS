import { useCallback, useEffect, useState } from "react";
import type { ResourceTypeConfig, UserRole } from "../../types/domain";
import {
  ApiClientError,
  getResourceTypes,
  updateResourceTypes
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface ResourceTypesPageProps {
  roles: UserRole[];
}

export default function ResourceTypesPage({ roles }: ResourceTypesPageProps) {
  const canManage = roles.some((r) => ["VENUE_MANAGER", "TENANT_ADMIN"].includes(r));

  const [rows, setRows] = useState<ResourceTypeConfig[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [warningMsg, setWarningMsg] = useState("");
  const [successMsg, setSuccessMsg] = useState("");

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const list = await getResourceTypes();
      setRows(list.map((r) => ({ ...r, capabilities: { ...r.capabilities } })));
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Unable to load resource types." });
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (canManage) loadData();
    else setLoading(false);
  }, [canManage, loadData]);

  function toggleEnabled(typeKey: ResourceTypeConfig["resourceType"]) {
    setRows((prev) =>
      prev.map((r) => {
        if (r.resourceType !== typeKey) return r;
        const nextEnabled = !r.enabled;
        if (!nextEnabled && r.activeResourceCount > 0) {
          setWarningMsg(
            `${r.activeResourceCount} resources use this type. They will stay but can't be used until you enable it again.`
          );
        }
        return { ...r, enabled: nextEnabled };
      })
    );
  }

  function toggleCapability(typeKey: ResourceTypeConfig["resourceType"], cap: "orders" | "requests") {
    setRows((prev) =>
      prev.map((r) =>
        r.resourceType === typeKey
          ? { ...r, capabilities: { ...r.capabilities, [cap]: !r.capabilities[cap] } }
          : r
      )
    );
  }

  async function handleSave() {
    setSaving(true);
    setError(null);
    setSuccessMsg("");
    try {
      const updated = await updateResourceTypes(rows);
      setRows(updated.map((r) => ({ ...r, capabilities: { ...r.capabilities } })));
      setSuccessMsg("Resource types saved.");
    } catch (err) {
      if (err instanceof ApiClientError) setError({ message: err.errorData.message, traceId: err.errorData.traceId });
      else setError({ message: "Could not save resource types." });
    } finally {
      setSaving(false);
    }
  }

  if (!canManage || error?.status === 403) {
    return <AccessDeniedState message="Venue Manager or Tenant Admin permission is required to configure resource types." />;
  }

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Resource Types</h2>
          <p className="muted">Enable Table, Room, Counter, or Seat resources and assign their capabilities.</p>
        </div>
        <button type="button" className="primary-button vn-touch-target" onClick={handleSave} disabled={saving || loading}>
          {saving ? "Saving…" : "Save changes"}
        </button>
      </div>

      {warningMsg && <Alert type="warning" message={warningMsg} onDismiss={() => setWarningMsg("")} />}
      {successMsg && <Alert type="success" message={successMsg} onDismiss={() => setSuccessMsg("")} />}
      {error && <Alert type="error" message={error.message} traceId={error.traceId} actionLabel="Retry" onAction={loadData} />}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading resource types…" />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Type</th>
                <th>Active resources</th>
                <th>Enabled</th>
                <th>Orders</th>
                <th>Requests</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.resourceType}>
                  <td><strong>{r.label}</strong></td>
                  <td>{r.activeResourceCount}</td>
                  <td>
                    <label className="vn-toggle-label" htmlFor={`res-en-${r.resourceType}`}>
                      <input
                        id={`res-en-${r.resourceType}`}
                        type="checkbox"
                        checked={r.enabled}
                        onChange={() => toggleEnabled(r.resourceType)}
                      />
                      <span>{r.enabled ? "On" : "Off"}</span>
                    </label>
                  </td>
                  <td>
                    <label className="vn-checkbox-row" htmlFor={`res-ord-${r.resourceType}`}>
                      <input
                        id={`res-ord-${r.resourceType}`}
                        type="checkbox"
                        checked={r.capabilities.orders}
                        onChange={() => toggleCapability(r.resourceType, "orders")}
                      />
                      <span className="vn-sr-only">Orders capability for {r.label}</span>
                    </label>
                  </td>
                  <td>
                    <label className="vn-checkbox-row" htmlFor={`res-req-${r.resourceType}`}>
                      <input
                        id={`res-req-${r.resourceType}`}
                        type="checkbox"
                        checked={r.capabilities.requests}
                        onChange={() => toggleCapability(r.resourceType, "requests")}
                      />
                      <span className="vn-sr-only">Requests capability for {r.label}</span>
                    </label>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
