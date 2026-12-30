import { useCallback, useEffect, useState } from "react";
import type {
  AssignmentRule,
  AuditVerifyResult,
  LocationSettings,
  RetentionSettings,
  UserRole
} from "../../types/domain";
import {
  ApiClientError,
  getAssignmentRule,
  getLocationSettings,
  getRetentionSettings,
  updateAssignmentRule,
  updateLocationSettings,
  updateRetentionSettings,
  verifyAuditLog
} from "../../services/apiClient";
import Alert from "../../components/shared/Alert";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import AccessDeniedState from "../../components/shared/AccessDeniedState";

interface LocationSettingsPageProps {
  venueId: string;
  venueName: string;
  roles: UserRole[];
}

export default function LocationSettingsPage({
  venueId,
  venueName,
  roles
}: LocationSettingsPageProps) {
  const canManageSettings = roles.some((r) =>
    ["VENUE_MANAGER", "TENANT_ADMIN"].includes(r)
  );

  const [offlineSettlementEnabled, setOfflineSettlementEnabled] = useState(false);
  const [refundWindowInput, setRefundWindowInput] = useState("7");
  const [autoLogoutTrigger, setAutoLogoutTrigger] =
    useState<LocationSettings["autoLogoutTrigger"]>("TRANSACTION_COMPLETE");
  const [orderCutoffRule, setOrderCutoffRule] =
    useState<LocationSettings["orderCutoffRule"]>("UNTIL_ACCEPTED");
  const [assignmentRule, setAssignmentRule] = useState<AssignmentRule>("LEAST_LOADED");

  const isTenantOrPlatformAdmin = roles.some((r) =>
    ["TENANT_ADMIN", "PLATFORM_ADMIN"].includes(r)
  );
  const [retention, setRetention] = useState<RetentionSettings>({
    otpDays: 7,
    sessionPiiDays: 90,
    feedbackDays: 365
  });
  const [retentionSaving, setRetentionSaving] = useState(false);
  const [retentionMsg, setRetentionMsg] = useState("");
  const [auditResult, setAuditResult] = useState<AuditVerifyResult | null>(null);
  const [verifyingAudit, setVerifyingAudit] = useState(false);

  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<{ status?: number; message: string; traceId?: string } | null>(null);
  const [validationError, setValidationError] = useState("");
  const [successMsg, setSuccessMsg] = useState("");

  const loadSettings = useCallback(async () => {
    setLoading(true);
    setError(null);
    setValidationError("");
    try {
      const s = await getLocationSettings(venueId);
      setOfflineSettlementEnabled(Boolean(s.offlineSettlementEnabled));
      setRefundWindowInput(String(s.refundWindowDays ?? 7));
      setAutoLogoutTrigger(s.autoLogoutTrigger || "TRANSACTION_COMPLETE");
      setOrderCutoffRule(s.orderCutoffRule || "UNTIL_ACCEPTED");
      const ruleRes = await getAssignmentRule(venueId).catch(() => null);
      if (ruleRes) setAssignmentRule(ruleRes.assignmentRule);
      if (isTenantOrPlatformAdmin) {
        const ret = await getRetentionSettings().catch(() => null);
        if (ret) setRetention(ret);
      }
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Unable to load location settings." });
      }
    } finally {
      setLoading(false);
    }
  }, [venueId]);

  useEffect(() => {
    if (canManageSettings) {
      loadSettings();
    } else {
      setLoading(false);
    }
  }, [canManageSettings, loadSettings]);

  async function handleSave(e: React.FormEvent) {
    e.preventDefault();
    setValidationError("");
    setSuccessMsg("");
    setError(null);

    const trimmed = refundWindowInput.trim();
    if (!/^\d+$/.test(trimmed)) {
      setValidationError("Enter a number from 0 to 90.");
      return;
    }
    const days = Number(trimmed);
    if (!Number.isInteger(days) || days < 0 || days > 90) {
      setValidationError("Enter a number from 0 to 90.");
      return;
    }

    setSaving(true);
    try {
      await updateLocationSettings({
        locationId: venueId,
        paymentMode: "PAY_ANY_TIME",
        offlineSettlementEnabled,
        refundWindowDays: days,
        autoLogoutTrigger,
        orderCutoffRule,
        assignmentRule
      });
      await updateAssignmentRule(venueId, assignmentRule);
      setSuccessMsg("Settings saved.");
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError({
          status: err.errorData.status,
          message: err.errorData.message,
          traceId: err.errorData.traceId
        });
      } else {
        setError({ message: "Could not save location settings." });
      }
    } finally {
      setSaving(false);
    }
  }

  if (!canManageSettings || error?.status === 403) {
    return (
      <AccessDeniedState
        message={
          error?.message ||
          "Venue Manager or Tenant Admin permission is required to manage location settings."
        }
      />
    );
  }

  return (
    <div className="vn-stack">
      <div className="vn-page-toolbar">
        <div>
          <h2 className="vn-section-title">Location Settings — {venueName}</h2>
          <p className="muted">
            Configure offline settlement, refund window, automatic logout trigger, and order cutoff rules.
          </p>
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
          onAction={loadSettings}
        />
      )}

      {loading ? (
        <LoadingSkeleton rows={4} message="Loading location settings…" />
      ) : (
        <form className="panel-card vn-settings-form" onSubmit={handleSave} noValidate>
          <div className="vn-setting-row">
            <div>
              <label htmlFor="loc-offline-settlement" className="vn-setting-title">
                Offline settlement
              </label>
              <p className="muted">
                Allow supervisors and managers to settle bills outside the app (Cash, Card terminal, UPI). Default OFF.
              </p>
            </div>
            <input
              id="loc-offline-settlement"
              type="checkbox"
              className="vn-switch-checkbox"
              checked={offlineSettlementEnabled}
              onChange={(e) => setOfflineSettlementEnabled(e.target.checked)}
              disabled={saving}
            />
          </div>

          <div className="vn-field">
            <label htmlFor="loc-refund-window">Refund window (days, 0–90)</label>
            <input
              id="loc-refund-window"
              type="number"
              min={0}
              max={90}
              className="vn-touch-target"
              value={refundWindowInput}
              onChange={(e) => setRefundWindowInput(e.target.value)}
              disabled={saving}
            />
            {validationError && <span className="inline-error">{validationError}</span>}
          </div>

          <div className="vn-field">
            <label htmlFor="loc-auto-logout">Automatic logout trigger</label>
            <select
              id="loc-auto-logout"
              className="vn-touch-target"
              value={autoLogoutTrigger}
              onChange={(e) =>
                setAutoLogoutTrigger(e.target.value as LocationSettings["autoLogoutTrigger"])
              }
              disabled={saving}
            >
              <option value="TRANSACTION_COMPLETE">Transaction complete</option>
              <option value="ORDER_PLACED">Order placed</option>
            </select>
          </div>

          <div className="vn-field">
            <label htmlFor="loc-order-cutoff">Order cutoff rule</label>
            <select
              id="loc-order-cutoff"
              className="vn-touch-target"
              value={orderCutoffRule}
              onChange={(e) =>
                setOrderCutoffRule(e.target.value as LocationSettings["orderCutoffRule"])
              }
              disabled={saving}
            >
              <option value="UNTIL_ACCEPTED">Until the order is accepted</option>
            </select>
          </div>

          <div className="vn-field">
            <label htmlFor="loc-payment-mode">Payment mode</label>
            <input
              id="loc-payment-mode"
              type="text"
              className="vn-touch-target"
              value="Pay any time"
              readOnly
              aria-readonly="true"
            />
          </div>

          <div className="vn-field">
            <label htmlFor="loc-assignment-rule">Task assignment rule</label>
            <select
              id="loc-assignment-rule"
              className="vn-touch-target"
              value={assignmentRule}
              onChange={(e) => setAssignmentRule(e.target.value as AssignmentRule)}
              disabled={saving}
            >
              <option value="LEAST_LOADED">Least loaded (default)</option>
              <option value="ROUND_ROBIN">Round robin</option>
            </select>
          </div>

          <div className="vn-confirm-actions">
            <button
              type="submit"
              className="primary-button vn-touch-target"
              disabled={saving}
            >
              {saving ? "Saving…" : "Save"}
            </button>
          </div>
        </form>
      )}

      {isTenantOrPlatformAdmin && (
        <div className="vn-stack">
          <div className="panel-card vn-stack">
            <h3 className="vn-subheading">Data retention (Tenant Admin)</h3>
            <p className="muted">
              Data older than this will be removed every night. Defaults: OTP 7 days, ended sessions 90 days, feedback 365 days.
            </p>
            <div className="vn-three-col">
              <div className="vn-field">
                <label htmlFor="ret-otp">OTP data (days)</label>
                <input
                  id="ret-otp"
                  type="number"
                  min={1}
                  className="vn-touch-target"
                  value={retention.otpDays}
                  onChange={(e) => setRetention((r) => ({ ...r, otpDays: Number(e.target.value) }))}
                />
              </div>
              <div className="vn-field">
                <label htmlFor="ret-session">Personal data in ended sessions (days)</label>
                <input
                  id="ret-session"
                  type="number"
                  min={7}
                  className="vn-touch-target"
                  value={retention.sessionPiiDays}
                  onChange={(e) => setRetention((r) => ({ ...r, sessionPiiDays: Number(e.target.value) }))}
                />
              </div>
              <div className="vn-field">
                <label htmlFor="ret-feedback">Feedback (days)</label>
                <input
                  id="ret-feedback"
                  type="number"
                  min={30}
                  className="vn-touch-target"
                  value={retention.feedbackDays}
                  onChange={(e) => setRetention((r) => ({ ...r, feedbackDays: Number(e.target.value) }))}
                />
              </div>
            </div>
            {retentionMsg && <Alert type="success" message={retentionMsg} onDismiss={() => setRetentionMsg("")} />}
            <div>
              <button
                type="button"
                className="primary-button vn-touch-target"
                disabled={retentionSaving}
                onClick={async () => {
                  setRetentionSaving(true);
                  setRetentionMsg("");
                  try {
                    await updateRetentionSettings(retention);
                    setRetentionMsg("Retention saved. Data older than this will be removed every night.");
                  } catch (err) {
                    if (err instanceof ApiClientError) setError({ message: err.errorData.message, traceId: err.errorData.traceId });
                  } finally {
                    setRetentionSaving(false);
                  }
                }}
              >
                {retentionSaving ? "Saving…" : "Save retention"}
              </button>
            </div>
          </div>

          <div className="panel-card vn-stack">
            <h3 className="vn-subheading">Audit log verification</h3>
            <p className="muted">Verify the tamper-evident hash chain for audit records.</p>
            <div>
              <button
                type="button"
                className="secondary-button vn-touch-target"
                disabled={verifyingAudit}
                onClick={async () => {
                  setVerifyingAudit(true);
                  try {
                    const res = await verifyAuditLog();
                    setAuditResult(res);
                  } catch (err) {
                    if (err instanceof ApiClientError) setError({ message: err.errorData.message, traceId: err.errorData.traceId });
                  } finally {
                    setVerifyingAudit(false);
                  }
                }}
              >
                {verifyingAudit ? "Verifying…" : "Verify audit log"}
              </button>
            </div>
            {auditResult && (
              <Alert
                type={auditResult.status === "OK" ? "success" : "error"}
                message={
                  auditResult.status === "OK"
                    ? `Audit log verified: ${auditResult.checked.toLocaleString()} entries checked.`
                    : `Problem found at entry ${auditResult.firstBrokenSequence}. Contact the platform team.`
                }
              />
            )}
          </div>
        </div>
      )}
    </div>
  );
}
