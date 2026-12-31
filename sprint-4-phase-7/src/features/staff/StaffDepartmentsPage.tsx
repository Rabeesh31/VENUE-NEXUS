import { useCallback, useEffect, useState } from "react";
import type { StaffMemberSummary, UserRole } from "../../types/domain";
import {
  ApiClientError,
  getStaffUsers,
  updateStaffUserDepartments
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface StaffDepartmentsPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
}

const DEPARTMENTS = [
  { code: "KITCHEN", label: "Kitchen" },
  { code: "BAR", label: "Bar" },
  { code: "DESSERT", label: "Dessert" }
] as const;

export default function StaffDepartmentsPage({
  venueId,
  venueName,
  roles
}: StaffDepartmentsPageProps) {
  const canManageStaff = roles.some((r) =>
    ["VENUE_MANAGER", "TENANT_ADMIN", "SUPERVISOR"].includes(r)
  );

  const [members, setMembers] = useState<StaffMemberSummary[]>([]);
  const [drafts, setDrafts] = useState<Record<string, string[]>>({});
  const [loading, setLoading] = useState(true);
  const [savingId, setSavingId] = useState<string | null>(null);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");

  const loadStaff = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const list = await getStaffUsers(venueId);
      setMembers(list);
      const initialDrafts: Record<string, string[]> = {};
      for (const m of list) {
        initialDrafts[m.id] = [...m.departments];
      }
      setDrafts(initialDrafts);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load staff members." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId]);

  useEffect(() => {
    if (canManageStaff) {
      loadStaff();
    } else {
      setLoading(false);
    }
  }, [canManageStaff, loadStaff]);

  function toggleDept(userId: string, deptCode: string) {
    setDrafts((prev) => {
      const current = prev[userId] || [];
      const next = current.includes(deptCode)
        ? current.filter((d) => d !== deptCode)
        : [...current, deptCode];
      return { ...prev, [userId]: next };
    });
  }

  async function handleSaveMember(member: StaffMemberSummary) {
    setSavingId(member.id);
    setError(null);
    setSuccessMsg("");
    try {
      const departments = drafts[member.id] || [];
      await updateStaffUserDepartments(member.id, departments);
      setMembers((prev) =>
        prev.map((m) => (m.id === member.id ? { ...m, departments } : m))
      );
      setSuccessMsg(`Departments saved for ${member.name}.`);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not update staff departments." });
      }
    } finally {
      setSavingId(null);
    }
  }

  if (!canManageStaff || error?.status === 403) {
    return (
      <AccessDeniedState
        message={
          error?.message ||
          "Supervisor, Venue Manager, or Tenant Admin permission is required to assign staff departments."
        }
      />
    );
  }

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Staff Departments — {venueName}</h2>
          <p className="muted">
            Assign staff members to Kitchen, Bar, or Dessert stations. Staff see only their assigned queues.
          </p>
        </div>

        <button
          type="button"
          className="secondary-button vn-touch-target"
          onClick={loadStaff}
        >
          Refresh
        </button>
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
          onAction={loadStaff}
        />
      )}

      {loading ? (
        <LoadingSkeleton rows={3} message="Loading staff roster…" />
      ) : members.length === 0 ? (
        <EmptyState
          title="No staff members found"
          message="Staff assigned to this venue will appear here."
        />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Staff member</th>
                <th>Roles</th>
                <th>Departments</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {members.map((member) => {
                const selected = drafts[member.id] || [];
                const isSaving = savingId === member.id;

                return (
                  <tr key={member.id}>
                    <td>
                      <strong>{member.name}</strong>
                      <div className="muted">{member.email}</div>
                    </td>
                    <td>{member.roles.join(", ")}</td>
                    <td>
                      <div className="vn-dept-checkbox-group" role="group" aria-label={`Departments for ${member.name}`}>
                        {DEPARTMENTS.map((dept) => (
                          <label key={dept.code} className="vn-checkbox-pill">
                            <input
                              type="checkbox"
                              checked={selected.includes(dept.code)}
                              onChange={() => toggleDept(member.id, dept.code)}
                              disabled={isSaving}
                            />
                            <span>{dept.label}</span>
                          </label>
                        ))}
                      </div>
                    </td>
                    <td>
                      <button
                        type="button"
                        className="primary-button vn-touch-target"
                        disabled={isSaving}
                        onClick={() => handleSaveMember(member)}
                      >
                        {isSaving ? "Saving…" : "Save"}
                      </button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
