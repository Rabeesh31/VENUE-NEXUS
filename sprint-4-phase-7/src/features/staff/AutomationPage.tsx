import { useCallback, useEffect, useState } from "react";
import type {
  AutomationActionType,
  AutomationConditionOp,
  AutomationRule,
  AutomationRun,
  AutomationTrigger,
  UserRole
} from "../../types/domain";
import {
  ApiClientError,
  createAutomationRule,
  dryRunAutomationRule,
  getAutomationRules,
  getAutomationRuns,
  updateAutomationRule
} from "../../services/apiClient";
import { formatRelativeTime } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import Modal from "../../components/shared/Modal";
import StatusBadge from "../../components/shared/StatusBadge";
import ConfirmDialog from "../../components/shared/ConfirmDialog";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface AutomationPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
}

const TRIGGER_LABELS: Record<AutomationTrigger, string> = {
  "order.placed": "New order",
  "ticket.late": "Late ticket",
  "payment.failed": "Payment failed",
  "request.created": "Request created",
  "request.sla_breached": "Request overdue"
};

const ACTION_LABELS: Record<AutomationActionType, string> = {
  NOTIFY_ROLE: "Notify a role",
  SET_PRIORITY: "Set priority High",
  ASSIGN_DEPARTMENT: "Assign to department",
  ESCALATE: "Escalate to supervisor"
};

const FIELD_BY_TRIGGER: Record<AutomationTrigger, string[]> = {
  "order.placed": ["totalPaise", "table"],
  "ticket.late": ["ageMinutes", "department"],
  "payment.failed": ["attempts", "amountPaise"],
  "request.created": ["priority", "department"],
  "request.sla_breached": ["priority", "escalationLevel"]
};

export default function AutomationPage({ venueId, venueName, roles }: AutomationPageProps) {
  const canManage = roles.some((r) => ["VENUE_MANAGER", "TENANT_ADMIN"].includes(r));

  const [tab, setTab] = useState<"rules" | "runs">("rules");
  const [rules, setRules] = useState<AutomationRule[]>([]);
  const [runs, setRuns] = useState<AutomationRun[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [successMsg, setSuccessMsg] = useState("");
  const [runFilter, setRunFilter] = useState("ALL");

  // Add Rule modal
  const [addOpen, setAddOpen] = useState(false);
  const [name, setName] = useState("");
  const [trigger, setTrigger] = useState<AutomationTrigger>("request.sla_breached");
  const [useCondition, setUseCondition] = useState(true);
  const [condField, setCondField] = useState("priority");
  const [condOp, setCondOp] = useState<AutomationConditionOp>("eq");
  const [condValue, setCondValue] = useState("HIGH");
  const [actionType, setActionType] = useState<AutomationActionType>("NOTIFY_ROLE");
  const [actionRole, setActionRole] = useState<UserRole>("SUPERVISOR");
  const [actionDept, setActionDept] = useState("Housekeeping");
  const [formError, setFormError] = useState("");
  const [saving, setSaving] = useState(false);

  // Enable confirm dialog
  const [enableTarget, setEnableTarget] = useState<AutomationRule | null>(null);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [rList, runList] = await Promise.all([
        getAutomationRules(venueId),
        getAutomationRuns()
      ]);
      setRules(rList);
      setRuns(runList);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({ status: err.errorData.status, message: err.errorData.message, traceId: err.errorData.traceId });
      } else {
        setError({ message: "Unable to load automation rules." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId]);

  useEffect(() => {
    if (canManage) loadAll();
    else setLoading(false);
  }, [canManage, loadAll]);

  async function handleSaveRule(e: React.FormEvent) {
    e.preventDefault();
    setFormError("");
    if (!name.trim()) {
      setFormError("Enter a rule name.");
      return;
    }
    setSaving(true);
    try {
      const created = await createAutomationRule({
        locationId: venueId,
        name: name.trim(),
        trigger,
        condition: useCondition
          ? {
              field: condField,
              op: condOp,
              value: condOp === "gt" || condOp === "lt" ? Number(condValue) || 0 : condValue
            }
          : null,
        action: {
          type: actionType,
          role: actionType === "NOTIFY_ROLE" || actionType === "ESCALATE" ? actionRole : undefined,
          department: actionType === "ASSIGN_DEPARTMENT" ? actionDept : undefined,
          priority: actionType === "SET_PRIORITY" ? "HIGH" : undefined
        }
      });
      setRules((prev) => [created, ...prev]);
      setAddOpen(false);
      setName("");
      setSuccessMsg(`Saved rule "${created.name}" (created Off by default).`);
    } catch (err) {
      if (err instanceof ApiClientError) setFormError(err.errorData.message);
      else setFormError("Could not save automation rule.");
    } finally {
      setSaving(false);
    }
  }

  async function handleDryRun(rule: AutomationRule) {
    try {
      const run = await dryRunAutomationRule(rule.ruleId);
      setRuns((prev) => [run, ...prev]);
      setRules((prev) =>
        prev.map((r) =>
          r.ruleId === rule.ruleId ? { ...r, lastRun: { at: run.ranAt, outcome: "DRY_RUN" } } : r
        )
      );
      setSuccessMsg(run.detail);
    } catch (err) {
      if (err instanceof ApiClientError) setError({ message: err.errorData.message, traceId: err.errorData.traceId });
    }
  }

  async function handleSetEnabled(rule: AutomationRule, enabled: boolean) {
    try {
      const updated = await updateAutomationRule(rule.ruleId, { enabled });
      setRules((prev) => prev.map((r) => (r.ruleId === rule.ruleId ? updated : r)));
      setSuccessMsg(`Rule "${updated.name}" turned ${updated.enabled ? "On" : "Off"}.`);
    } catch (err) {
      if (err instanceof ApiClientError) setError({ message: err.errorData.message, traceId: err.errorData.traceId });
    } finally {
      setEnableTarget(null);
    }
  }

  if (!canManage || error?.status === 403) {
    return <AccessDeniedState message="Venue Manager or Tenant Admin permission is required to manage automation rules." />;
  }

  const filteredRuns = runs.filter((r) => runFilter === "ALL" || r.outcome === runFilter);

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Automation Rules — {venueName}</h2>
          <p className="muted">When / If / Then rules (up to 20 active per location). No cascading; safe actions only.</p>
        </div>
        <div className="vn-toolbar-actions">
          <button
            type="button"
            className={tab === "rules" ? "primary-button vn-touch-target" : "secondary-button vn-touch-target"}
            aria-pressed={tab === "rules"}
            onClick={() => setTab("rules")}
          >
            Rules ({rules.length})
          </button>
          <button
            type="button"
            className={tab === "runs" ? "primary-button vn-touch-target" : "secondary-button vn-touch-target"}
            aria-pressed={tab === "runs"}
            onClick={() => setTab("runs")}
          >
            Execution log ({runs.length})
          </button>
          <button
            type="button"
            className="primary-button vn-touch-target"
            onClick={() => {
              setFormError("");
              setAddOpen(true);
            }}
          >
            Add rule
          </button>
        </div>
      </div>

      {successMsg && <Alert type="success" message={successMsg} onDismiss={() => setSuccessMsg("")} />}
      {error && <Alert type="error" message={error.message} traceId={error.traceId} actionLabel="Retry" onAction={loadAll} />}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading automation rules…" />
      ) : tab === "rules" ? (
        rules.length === 0 ? (
          <EmptyState title="No automation rules" message="Create a rule to automate alerts, priority, or escalation." icon="⚡" />
        ) : (
          <div className="vn-table-card">
            <table className="vn-table">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Trigger</th>
                  <th>Action</th>
                  <th>Last run</th>
                  <th>Enabled</th>
                  <th>Test</th>
                </tr>
              </thead>
              <tbody>
                {rules.map((r) => (
                  <tr key={r.ruleId}>
                    <td><strong>{r.name}</strong></td>
                    <td>{TRIGGER_LABELS[r.trigger]}</td>
                    <td>{ACTION_LABELS[r.action.type]}</td>
                    <td>
                      {r.lastRun ? (
                        <div className="vn-row-actions">
                          <StatusBadge status={r.lastRun.outcome} />
                          <span className="muted">{formatRelativeTime(r.lastRun.at)}</span>
                        </div>
                      ) : (
                        <span className="muted">Never</span>
                      )}
                    </td>
                    <td>
                      <label className="vn-toggle-label" htmlFor={`rule-en-${r.ruleId}`}>
                        <input
                          id={`rule-en-${r.ruleId}`}
                          type="checkbox"
                          checked={r.enabled}
                          onChange={(e) => {
                            if (e.target.checked) setEnableTarget(r);
                            else handleSetEnabled(r, false);
                          }}
                        />
                        <span>{r.enabled ? "On" : "Off"}</span>
                      </label>
                    </td>
                    <td>
                      <button type="button" className="secondary-button vn-touch-target" onClick={() => handleDryRun(r)}>
                        Test (dry run)
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )
      ) : (
        <div className="vn-stack">
          <div className="vn-filter-row">
            <select
              aria-label="Filter execution log by outcome"
              className="vn-touch-target"
              value={runFilter}
              onChange={(e) => setRunFilter(e.target.value)}
            >
              <option value="ALL">All outcomes</option>
              <option value="MATCHED">Matched</option>
              <option value="SKIPPED">Skipped</option>
              <option value="FAILED">Failed</option>
              <option value="DRY_RUN">Dry run</option>
            </select>
          </div>
          {filteredRuns.length === 0 ? (
            <EmptyState title="No runs yet." message="Rule executions and dry runs appear here." icon="📜" />
          ) : (
            <div className="vn-table-card">
              <table className="vn-table">
                <thead>
                  <tr>
                    <th>Time</th>
                    <th>Rule</th>
                    <th>Event</th>
                    <th>Outcome</th>
                    <th>Detail</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredRuns.map((run) => (
                    <tr key={run.runId}>
                      <td>{formatRelativeTime(run.ranAt)}</td>
                      <td><strong>{run.ruleName}</strong></td>
                      <td>{TRIGGER_LABELS[run.trigger]}</td>
                      <td><StatusBadge status={run.outcome} /></td>
                      <td>{run.detail}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {/* Three-step Add Rule Form (When / If / Then) */}
      <Modal isOpen={addOpen} onClose={() => (saving ? null : setAddOpen(false))} title="Add automation rule" maxWidth="540px">
        <form onSubmit={handleSaveRule} className="vn-stack" noValidate>
          <div className="vn-field">
            <label htmlFor="auto-name">Rule name</label>
            <input
              id="auto-name"
              type="text"
              className="vn-touch-target"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Escalate VIP room requests"
            />
          </div>

          <fieldset className="vn-fieldset">
            <legend>1. When (trigger)</legend>
            <select
              aria-label="Trigger event"
              className="vn-touch-target"
              value={trigger}
              onChange={(e) => {
                const next = e.target.value as AutomationTrigger;
                setTrigger(next);
                setCondField(FIELD_BY_TRIGGER[next][0]);
              }}
            >
              {(Object.keys(TRIGGER_LABELS) as AutomationTrigger[]).map((t) => (
                <option key={t} value={t}>{TRIGGER_LABELS[t]}</option>
              ))}
            </select>
          </fieldset>

          <fieldset className="vn-fieldset">
            <legend>2. If (optional condition)</legend>
            <label className="vn-checkbox-row" htmlFor="auto-use-cond">
              <input
                id="auto-use-cond"
                type="checkbox"
                checked={useCondition}
                onChange={(e) => setUseCondition(e.target.checked)}
              />
              <span>Add a condition</span>
            </label>
            {useCondition && (
              <div className="vn-three-col">
                <select aria-label="Condition field" className="vn-touch-target" value={condField} onChange={(e) => setCondField(e.target.value)}>
                  {FIELD_BY_TRIGGER[trigger].map((f) => (
                    <option key={f} value={f}>{f}</option>
                  ))}
                </select>
                <select aria-label="Condition operator" className="vn-touch-target" value={condOp} onChange={(e) => setCondOp(e.target.value as AutomationConditionOp)}>
                  <option value="eq">Equals</option>
                  <option value="gt">More than</option>
                  <option value="lt">Less than</option>
                  <option value="in">One of</option>
                </select>
                <input
                  aria-label="Condition value"
                  type="text"
                  className="vn-touch-target"
                  value={condValue}
                  onChange={(e) => setCondValue(e.target.value)}
                />
              </div>
            )}
          </fieldset>

          <fieldset className="vn-fieldset">
            <legend>3. Then (action)</legend>
            <select aria-label="Automation action" className="vn-touch-target" value={actionType} onChange={(e) => setActionType(e.target.value as AutomationActionType)}>
              {(Object.keys(ACTION_LABELS) as AutomationActionType[]).map((a) => (
                <option key={a} value={a}>{ACTION_LABELS[a]}</option>
              ))}
            </select>
            {(actionType === "NOTIFY_ROLE" || actionType === "ESCALATE") && (
              <select aria-label="Target role" className="vn-touch-target" value={actionRole} onChange={(e) => setActionRole(e.target.value as UserRole)}>
                <option value="SUPERVISOR">Supervisor</option>
                <option value="VENUE_MANAGER">Venue Manager</option>
                <option value="TENANT_ADMIN">Tenant Admin</option>
              </select>
            )}
            {actionType === "ASSIGN_DEPARTMENT" && (
              <select aria-label="Target department" className="vn-touch-target" value={actionDept} onChange={(e) => setActionDept(e.target.value)}>
                <option value="Housekeeping">Housekeeping</option>
                <option value="Maintenance">Maintenance</option>
                <option value="Room service">Room service</option>
                <option value="Amenities">Amenities</option>
              </select>
            )}
          </fieldset>

          {formError && <Alert type="error" message={formError} />}

          <div className="vn-confirm-actions">
            <button type="button" className="secondary-button vn-touch-target" onClick={() => setAddOpen(false)} disabled={saving}>
              Cancel
            </button>
            <button type="submit" className="primary-button vn-touch-target" disabled={saving}>
              {saving ? "Saving…" : "Save"}
            </button>
          </div>
        </form>
      </Modal>

      <ConfirmDialog
        isOpen={Boolean(enableTarget)}
        title="Turn on this rule?"
        message="It will run automatically when matching events occur."
        confirmLabel="Turn on"
        cancelLabel="Cancel"
        onClose={() => setEnableTarget(null)}
        onConfirm={() => {
          if (enableTarget) handleSetEnabled(enableTarget, true);
        }}
      />
    </div>
  );
}
