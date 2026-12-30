import { useCallback, useEffect, useState } from "react";
import type { RequestType, UserRole } from "../../types/domain";
import {
  ApiClientError,
  createRequestType,
  getRequestTypes,
  updateRequestType
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface RequestTypesPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
}

const DEPARTMENTS = ["Housekeeping", "Maintenance", "Room service", "Amenities"];

export default function RequestTypesPage({ venueId, venueName, roles }: RequestTypesPageProps) {
  const canManage = roles.some((r) => ["VENUE_MANAGER", "TENANT_ADMIN"].includes(r));

  const [types, setTypes] = useState<RequestType[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");

  const [modalOpen, setModalOpen] = useState(false);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [department, setDepartment] = useState(DEPARTMENTS[0]);
  const [slaInput, setSlaInput] = useState("30");
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);

  const loadTypes = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const list = await getRequestTypes(venueId);
      setTypes(list);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Unable to load request types." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId]);

  useEffect(() => {
    if (canManage) loadTypes();
    else setLoading(false);
  }, [canManage, loadTypes]);

  async function handleToggleActive(rt: RequestType) {
    try {
      const updated = await updateRequestType(rt.id, { active: !rt.active });
      setTypes((prev) => prev.map((t) => (t.id === rt.id ? updated : t)));
      setSuccessMsg(`${updated.name} marked ${updated.active ? "Active" : "Inactive"}.`);
    } catch (err) {
      if (err instanceof ApiClientError) setError({ message: err.errorData.message, traceId: err.errorData.traceId });
    }
  }

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    setFormError("");
    const trimmedName = name.trim();
    if (trimmedName.length < 3 || trimmedName.length > 60) {
      setFormError("Name must be between 3 and 60 characters.");
      return;
    }
    const mins = Number(slaInput.trim());
    if (!/^\d+$/.test(slaInput.trim()) || mins < 5 || mins > 480) {
      setFormError("Enter a number from 5 to 480.");
      return;
    }
    setSaving(true);
    try {
      const created = await createRequestType({
        venueId,
        name: trimmedName,
        description: description.trim() || undefined,
        department,
        slaMinutes: mins,
        active: true
      });
      setTypes((prev) => [...prev, created]);
      setModalOpen(false);
      setName("");
      setDescription("");
      setSlaInput("30");
      setSuccessMsg(`Added request type "${created.name}".`);
    } catch (err) {
      if (err instanceof ApiClientError) setFormError(err.errorData.message);
      else setFormError("Could not add request type.");
    } finally {
      setSaving(false);
    }
  }

  if (!canManage || error?.status === 403) {
    return <AccessDeniedState message="Venue Manager or Tenant Admin permission is required to manage request types." />;
  }

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Request Types — {venueName}</h2>
          <p className="muted">Configure guest service categories, owning departments, and SLA target times.</p>
        </div>
        <button
          type="button"
          className="primary-button vn-touch-target"
          onClick={() => {
            setFormError("");
            setModalOpen(true);
          }}
        >
          Add type
        </button>
      </div>

      {successMsg && <Alert type="success" message={successMsg} onDismiss={() => setSuccessMsg("")} />}
      {error && <Alert type="error" message={error.message} traceId={error.traceId} actionLabel="Retry" onAction={loadTypes} />}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading request types…" />
      ) : types.length === 0 ? (
        <EmptyState title="No request types" message="Add a request type for hotel guests." icon="🛎" />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Name</th>
                <th>Department</th>
                <th>Target time (minutes)</th>
                <th>Active</th>
              </tr>
            </thead>
            <tbody>
              {types.map((rt) => (
                <tr key={rt.id}>
                  <td>
                    <strong>{rt.name}</strong>
                    <div className="muted">{rt.description}</div>
                  </td>
                  <td>{rt.department}</td>
                  <td>{rt.slaMinutes} min</td>
                  <td>
                    <label className="vn-toggle-label" htmlFor={`rt-active-${rt.id}`}>
                      <input
                        id={`rt-active-${rt.id}`}
                        type="checkbox"
                        checked={rt.active}
                        onChange={() => handleToggleActive(rt)}
                      />
                      <span>{rt.active ? "On" : "Off"}</span>
                    </label>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <Modal isOpen={modalOpen} onClose={() => (saving ? null : setModalOpen(false))} title="Add type">
        <form onSubmit={handleCreate} className="vn-stack" noValidate>
          <div className="vn-field">
            <label htmlFor="rt-name">Name (3–60 characters)</label>
            <input
              id="rt-name"
              type="text"
              className="vn-touch-target"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Laundry"
            />
          </div>
          <div className="vn-field">
            <label htmlFor="rt-desc">Short description (optional)</label>
            <input
              id="rt-desc"
              type="text"
              className="vn-touch-target"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="e.g. Press, dry clean or wash"
            />
          </div>
          <div className="vn-field">
            <label htmlFor="rt-dept">Department</label>
            <select
              id="rt-dept"
              className="vn-touch-target"
              value={department}
              onChange={(e) => setDepartment(e.target.value)}
            >
              {DEPARTMENTS.map((d) => (
                <option key={d} value={d}>{d}</option>
              ))}
            </select>
          </div>
          <div className="vn-field">
            <label htmlFor="rt-sla">Target time (minutes, 5–480)</label>
            <input
              id="rt-sla"
              type="number"
              min={5}
              max={480}
              className="vn-touch-target"
              value={slaInput}
              onChange={(e) => setSlaInput(e.target.value)}
            />
          </div>
          {formError && <Alert type="error" message={formError} />}
          <div className="vn-confirm-actions">
            <button type="button" className="secondary-button vn-touch-target" onClick={() => setModalOpen(false)} disabled={saving}>
              Cancel
            </button>
            <button type="submit" className="primary-button vn-touch-target" disabled={saving}>
              {saving ? "Saving…" : "Add type"}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
