import { useCallback, useEffect, useState } from "react";
import type { AiFlagKey, LocationAiFlags, UserRole } from "../../types/domain";
import { ApiClientError, getAiFlags, updateAiFlag } from "../../services/apiClient";
import { formatRelativeTime } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface AiSettingsPageProps {
  roles: UserRole[];
}

const AI_FLAG_META: Array<{ key: AiFlagKey; label: string; description: string }> = [
  {
    key: "ai.routing",
    label: "Order routing suggestions",
    description:
      "Advisory priority and station hints on incoming orders and the department queue. Never changes status automatically."
  },
  {
    key: "ai.recommendations",
    label: "Recommendations",
    description:
      "Shows an AI-generated 'Suggested for you' slot above the customer menu using venue-authored items only."
  },
  {
    key: "ai.chat",
    label: "Menu assistant",
    description:
      "Enables a read-only AI-generated menu Q&A assistant for customers. Cannot place orders or handle payments."
  },
  {
    key: "ai.services_chat",
    label: "Services assistant",
    description:
      "Enables a read-only AI-generated hotel service catalogue assistant for guests. Answers from this venue's catalogue only."
  }
];

export default function AiSettingsPage({ roles }: AiSettingsPageProps) {
  const isAiAdmin = roles.some((r) => ["TENANT_ADMIN", "PLATFORM_ADMIN"].includes(r));

  const [locations, setLocations] = useState<LocationAiFlags[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [busyKey, setBusyKey] = useState<string | null>(null);

  const [confirmEnable, setConfirmEnable] = useState<{
    location: LocationAiFlags;
    flag: AiFlagKey;
    label: string;
  } | null>(null);

  const loadFlags = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const list = await getAiFlags();
      setLocations(list);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load AI feature flags." });
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (isAiAdmin) {
      loadFlags();
    } else {
      setLoading(false);
    }
  }, [isAiAdmin, loadFlags]);

  async function applyFlagChange(locationId: string, flag: AiFlagKey, enabled: boolean) {
    const key = `${locationId}:${flag}`;
    setBusyKey(key);
    setError(null);
    setSuccessMsg("");
    try {
      const updated = await updateAiFlag(locationId, flag, enabled);
      setLocations((prev) =>
        prev.map((loc) => (loc.locationId === locationId ? updated : loc))
      );
      setSuccessMsg(
        `AI flag updated for ${updated.locationName} (changed by ${updated.changedBy || "Admin"}).`
      );
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not update AI feature flag." });
      }
    } finally {
      setBusyKey(null);
    }
  }

  function handleToggle(loc: LocationAiFlags, flag: AiFlagKey, label: string, nextValue: boolean) {
    if (nextValue) {
      setConfirmEnable({ location: loc, flag, label });
    } else {
      applyFlagChange(loc.locationId, flag, false);
    }
  }

  if (!isAiAdmin || error?.status === 403) {
    return (
      <AccessDeniedState
        message={
          error?.message ||
          "AI_ADMIN permission (Tenant Admin or Platform Admin) is required to manage AI feature flags."
        }
      />
    );
  }

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">AI Settings (AI_ADMIN)</h2>
          <p className="muted">
            All AI features default to OFF per location. Enabled features display an{" "}
            <strong>AI-generated</strong> label and never send customer contact details.
          </p>
        </div>

        <button
          type="button"
          className="secondary-button vn-touch-target"
          onClick={loadFlags}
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
          onAction={loadFlags}
        />
      )}

        <div className="panel-card">
        <h3 className="vn-subheading">Evaluation status</h3>
        {locations[0]?.lastEvaluation ? (
          <p className="muted">
            <strong>
              Last evaluation:{" "}
              {locations[0].lastEvaluation.decision === "RELEASE_ON"
                ? "Released on"
                : locations[0].lastEvaluation.decision === "RELEASE_FLAGGED_OFF"
                  ? "Released with flag off"
                  : "Not released"}{" "}
              on {locations[0].lastEvaluation.date}
            </strong>
            {" — "}
            {locations[0].lastEvaluation.summary}
          </p>
        ) : (
          <p className="muted">No evaluation record found.</p>
        )}
      </div>

      <div className="panel-card">
        <h3 className="vn-subheading">Feature policy</h3>
        <ul className="vn-detail-list">
          {AI_FLAG_META.map((meta) => (
            <li key={meta.key} className="vn-detail-list-row">
              <div>
                <strong>{meta.label}</strong>{" "}
                <span className="vn-ai-label">AI-generated</span>
                <div className="muted">{meta.description}</div>
              </div>
            </li>
          ))}
        </ul>
      </div>

      {loading ? (
        <LoadingSkeleton rows={3} message="Loading AI feature flags…" />
      ) : locations.length === 0 ? (
        <EmptyState
          title="No locations available"
          message="Locations you administer will appear here."
        />
      ) : (
        <div className="vn-table-card">
          <table className="vn-table">
            <thead>
              <tr>
                <th>Location</th>
                <th>Order routing suggestions</th>
                <th>Recommendations</th>
                <th>Menu assistant</th>
                <th>Services assistant</th>
                <th>Last changed</th>
              </tr>
            </thead>
            <tbody>
              {locations.map((loc) => (
                <tr key={loc.locationId}>
                  <td>
                    <strong>{loc.locationName}</strong>
                  </td>
                  {AI_FLAG_META.map((meta) => {
                    const checked = Boolean(loc.flags[meta.key]);
                    const isBusy = busyKey === `${loc.locationId}:${meta.key}`;
                    const inputId = `ai-${loc.locationId}-${meta.key}`;
                    return (
                      <td key={meta.key}>
                        <label htmlFor={inputId} className="vn-toggle-label">
                          <input
                            id={inputId}
                            type="checkbox"
                            checked={checked}
                            disabled={isBusy}
                            aria-label={`${meta.label} for ${loc.locationName}`}
                            onChange={(e) =>
                              handleToggle(loc, meta.key, meta.label, e.target.checked)
                            }
                          />
                          <span>{checked ? "On" : "Off"}</span>
                        </label>
                      </td>
                    );
                  })}
                  <td>
                    {loc.changedBy && loc.changedAt ? (
                      <span className="muted">
                        Changed by {loc.changedBy} at {formatRelativeTime(loc.changedAt)}
                      </span>
                    ) : (
                      <span className="muted">Default (Off)</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* Confirmation dialog when turning ON */}
      <Modal
        isOpen={Boolean(confirmEnable)}
        onClose={() => (busyKey ? null : setConfirmEnable(null))}
        title={
          confirmEnable
            ? `Turn on ${confirmEnable.label} for ${confirmEnable.location.locationName}?`
            : "Confirm AI feature"
        }
      >
        {confirmEnable && (
          <div className="vn-stack">
            <p className="muted">
              Suggestions are advisory and use only menu and order items. No customer contact details are shared.
            </p>
            <div className="vn-confirm-actions">
              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => setConfirmEnable(null)}
                disabled={Boolean(busyKey)}
              >
                Cancel
              </button>
              <button
                type="button"
                className="primary-button vn-touch-target"
                disabled={Boolean(busyKey)}
                onClick={async () => {
                  const target = confirmEnable;
                  setConfirmEnable(null);
                  await applyFlagChange(target.location.locationId, target.flag, true);
                }}
              >
                Turn on
              </button>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
}
