import { useCallback, useEffect, useRef, useState } from "react";
import type {
  RequestType,
  ServiceRequest,
  StayVerifyResponse
} from "../../types/domain";
import {
  ApiClientError,
  cancelGuestRequest,
  confirmGuestRequest,
  createGuestRequest,
  getAiFlags,
  getGuestRequests,
  getServiceCatalog,
  reopenGuestRequest,
  submitGuestFeedback,
  verifyStayCode
} from "../../services/apiClient";
import { generateUuid } from "../../utils/format";
import Alert from "../../components/shared/Alert";
import EmptyState from "../../components/shared/EmptyState";
import LoadingSkeleton from "../../components/shared/LoadingSkeleton";
import StatusBadge from "../../components/shared/StatusBadge";
import ConfirmDialog from "../../components/shared/ConfirmDialog";
import AiAssistantSheet from "../ai/AiAssistantSheet";

type GuestStep = "stay_code" | "menu" | "request_form" | "requests" | "feedback" | "ended";

const GUEST_STATUS_TEXT: Record<ServiceRequest["status"], string> = {
  NEW: "Request received",
  ACCEPTED: "A team member has accepted your request",
  IN_PROGRESS: "Your request is being handled",
  DONE: "Completed. Is everything all right?",
  CONFIRMED: "Thank you for confirming",
  REOPENED: "We've reopened your request",
  CANCELLED: "Cancelled"
};

function formatClockTime(iso: string): string {
  try {
    return new Date(iso).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  } catch {
    return iso;
  }
}

export default function HotelGuestPortal() {
  const [step, setStep] = useState<GuestStep>("stay_code");
  const [venueName, setVenueName] = useState("Grand Aroma Suites — Indiranagar");
  const [roomName, setRoomName] = useState("Room 204");
  const [roomId] = useState("room-204");
  const [staySession, setStaySession] = useState<StayVerifyResponse | null>(null);

  // Stay code 6-box input
  const [digits, setDigits] = useState<string[]>(["", "", "", "", "", ""]);
  const boxRefs = useRef<Array<HTMLInputElement | null>>([]);
  const [verifying, setVerifying] = useState(false);
  const [verifyError, setVerifyError] = useState("");
  const [isOffline, setIsOffline] = useState(
    typeof navigator !== "undefined" ? !navigator.onLine : false
  );

  // Service catalogue & requests
  const [catalog, setCatalog] = useState<RequestType[]>([]);
  const [loadingCatalog, setLoadingCatalog] = useState(false);
  const [catalogError, setCatalogError] = useState("");
  const [requests, setRequests] = useState<ServiceRequest[]>([]);
  const [loadingRequests, setLoadingRequests] = useState(false);
  const [requestsError, setRequestsError] = useState("");
  const [liveAnnouncement, setLiveAnnouncement] = useState("");

  // Request form
  const [selectedType, setSelectedType] = useState<RequestType | null>(null);
  const [note, setNote] = useState("");
  const [sendingRequest, setSendingRequest] = useState(false);
  const [formError, setFormError] = useState("");
  const idempotencyKeyRef = useRef<string | null>(null);

  // Cancel confirm dialog
  const [cancelTarget, setCancelTarget] = useState<ServiceRequest | null>(null);
  const [actionBusyId, setActionBusyId] = useState<string | null>(null);

  // Feedback
  const [rating, setRating] = useState<number>(0);
  const [comment, setComment] = useState("");
  const [sendingFeedback, setSendingFeedback] = useState(false);
  const [feedbackError, setFeedbackError] = useState("");
  const [feedbackDone, setFeedbackDone] = useState(false);

  // AI services assistant flag
  const [servicesAiEnabled, setServicesAiEnabled] = useState(false);
  const [aiSheetOpen, setAiSheetOpen] = useState(false);

  useEffect(() => {
    const onOnline = () => setIsOffline(false);
    const onOffline = () => setIsOffline(true);
    window.addEventListener("online", onOnline);
    window.addEventListener("offline", onOffline);
    return () => {
      window.removeEventListener("online", onOnline);
      window.removeEventListener("offline", onOffline);
    };
  }, []);

  const loadServicesAndAi = useCallback(async (venueId: string, stayId: string) => {
    setLoadingCatalog(true);
    setCatalogError("");
    try {
      const [cat, reqs, flags] = await Promise.all([
        getServiceCatalog(),
        getGuestRequests(stayId),
        getAiFlags(venueId).catch(() => [])
      ]);
      setCatalog(cat);
      setRequests(reqs);
      const locFlag = flags.find((f) => f.locationId === venueId);
      setServicesAiEnabled(Boolean(locFlag?.flags["ai.services_chat"]));
    } catch (err) {
      if (err instanceof ApiClientError) {
        setCatalogError(err.errorData.message);
      } else {
        setCatalogError("We couldn't load available services. Please try again.");
      }
    } finally {
      setLoadingCatalog(false);
    }
  }, []);

  const refreshRequests = useCallback(async (silent = false) => {
    if (!staySession) return;
    if (!silent) setLoadingRequests(true);
    setRequestsError("");
    try {
      const next = await getGuestRequests(staySession.stayId);
      setRequests((prev) => {
        if (prev.length > 0 && silent) {
          const changed = next.find(
            (n) => {
              const old = prev.find((p) => p.requestId === n.requestId);
              return old && old.status !== n.status;
            }
          );
          if (changed) {
            setLiveAnnouncement(
              `${changed.typeName} status updated: ${GUEST_STATUS_TEXT[changed.status]}.`
            );
          }
        }
        return next;
      });
    } catch (err) {
      if (!silent) {
        if (err instanceof ApiClientError) setRequestsError(err.errorData.message);
        else setRequestsError("Could not refresh your requests.");
      }
    } finally {
      if (!silent) setLoadingRequests(false);
    }
  }, [staySession]);

  // Poll every 5 seconds while viewing requests or menu
  useEffect(() => {
    if (!staySession || (step !== "requests" && step !== "menu")) return;
    const timer = window.setInterval(() => refreshRequests(true), 5000);
    return () => window.clearInterval(timer);
  }, [staySession, step, refreshRequests]);

  const stayCode = digits.join("");

  function handleDigitChange(index: number, raw: string) {
    const clean = raw.replace(/\D/g, "");
    if (clean.length > 1) {
      // Paste handling across 6 boxes
      const next = [...digits];
      clean.slice(0, 6).split("").forEach((ch, idx) => {
        next[idx] = ch;
      });
      setDigits(next);
      const focusIdx = Math.min(5, clean.length);
      boxRefs.current[focusIdx]?.focus();
      return;
    }
    const next = [...digits];
    next[index] = clean;
    setDigits(next);
    if (clean && index < 5) {
      boxRefs.current[index + 1]?.focus();
    }
  }

  function handleDigitKeyDown(index: number, e: React.KeyboardEvent<HTMLInputElement>) {
    if (e.key === "Backspace" && !digits[index] && index > 0) {
      boxRefs.current[index - 1]?.focus();
    }
  }

  function handlePaste(e: React.ClipboardEvent<HTMLInputElement>) {
    const text = e.clipboardData.getData("text").replace(/\D/g, "").slice(0, 6);
    if (!text) return;
    e.preventDefault();
    const next = ["", "", "", "", "", ""];
    text.split("").forEach((ch, idx) => {
      next[idx] = ch;
    });
    setDigits(next);
    boxRefs.current[Math.min(5, text.length - 1)]?.focus();
  }

  async function handleVerifySubmit(e: React.FormEvent) {
    e.preventDefault();
    if (stayCode.length !== 6 || verifying) return;
    if (isOffline) {
      setVerifyError("You are offline. Please reconnect.");
      return;
    }
    setVerifying(true);
    setVerifyError("");
    try {
      const res = await verifyStayCode(roomId, stayCode);
      setStaySession(res);
      setVenueName(res.venueName);
      setRoomName(res.roomName);
      setStep("menu");
      await loadServicesAndAi(res.venueId, res.stayId);
    } catch (err) {
      if (err instanceof ApiClientError) {
        setVerifyError(err.errorData.message);
      } else {
        setVerifyError("Could not verify stay code. Please try again.");
      }
    } finally {
      setVerifying(false);
    }
  }

  async function handleSendRequest(e: React.FormEvent) {
    e.preventDefault();
    if (!selectedType || !staySession || sendingRequest) return;
    setSendingRequest(true);
    setFormError("");
    if (!idempotencyKeyRef.current) {
      idempotencyKeyRef.current = generateUuid();
    }
    try {
      const created = await createGuestRequest(
        {
          requestTypeId: selectedType.id,
          note: note.trim() || undefined,
          stayId: staySession.stayId
        },
        idempotencyKeyRef.current
      );
      idempotencyKeyRef.current = null;
      setRequests((prev) => [created, ...prev]);
      setNote("");
      setSelectedType(null);
      setLiveAnnouncement(`${created.typeName} request sent.`);
      setStep("requests");
    } catch (err) {
      if (err instanceof ApiClientError) {
        setFormError(err.errorData.message);
      } else {
        setFormError("We couldn't send your request. Please try again.");
      }
    } finally {
      setSendingRequest(false);
    }
  }

  async function handleGuestTransition(reqId: string, action: "cancel" | "confirm" | "reopen") {
    setActionBusyId(reqId);
    setRequestsError("");
    try {
      const updated =
        action === "cancel"
          ? await cancelGuestRequest(reqId)
          : action === "confirm"
            ? await confirmGuestRequest(reqId)
            : await reopenGuestRequest(reqId);
      setRequests((prev) =>
        prev.map((r) => (r.requestId === reqId ? updated : r))
      );
      setLiveAnnouncement(
        `${updated.typeName}: ${GUEST_STATUS_TEXT[updated.status]}.`
      );
    } catch (err) {
      if (err instanceof ApiClientError) setRequestsError(err.errorData.message);
      else setRequestsError("Could not update this request. Please try again.");
    } finally {
      setActionBusyId(null);
      setCancelTarget(null);
    }
  }

  async function handleSubmitFeedback(e: React.FormEvent) {
    e.preventDefault();
    if (rating < 1 || rating > 5) {
      setFeedbackError("Please select a rating from 1 to 5.");
      return;
    }
    setSendingFeedback(true);
    setFeedbackError("");
    try {
      await submitGuestFeedback(rating, comment.trim() || undefined);
      setFeedbackDone(true);
    } catch (err) {
      if (err instanceof ApiClientError) setFeedbackError(err.errorData.message);
      else setFeedbackError("Could not send feedback. Please try again.");
    } finally {
      setSendingFeedback(false);
    }
  }

  const openRequestsCount = requests.filter((r) =>
    ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED", "DONE"].includes(r.status)
  ).length;

  return (
    <div className="vn-customer-shell vn-hotel-shell">
      <div className="vn-sr-only" aria-live="polite" aria-atomic="true">
        {liveAnnouncement}
      </div>

      {isOffline && (
        <Alert type="warning" message="You are offline. Please reconnect." />
      )}

      {/* 3.1 Stay Code Verification */}
      {step === "stay_code" && (
        <section className="panel-card vn-hotel-card" aria-labelledby="stay-code-heading">
          <p className="eyebrow">{venueName}</p>
          <p className="vn-room-pill">{roomName}</p>
          <h1 id="stay-code-heading">Welcome. Enter your stay code.</h1>
          <p className="muted">
            Your 6-digit stay code was given to you at check-in.
          </p>

          <form onSubmit={handleVerifySubmit} className="vn-stack" noValidate>
            <div className="vn-otp-boxes" role="group" aria-label="6-digit stay code">
              {digits.map((d, idx) => (
                <input
                  key={idx}
                  ref={(el) => {
                    boxRefs.current[idx] = el;
                  }}
                  type="text"
                  inputMode="numeric"
                  autoComplete={idx === 0 ? "one-time-code" : "off"}
                  maxLength={6}
                  value={d}
                  aria-label={`Stay code digit ${idx + 1} of 6`}
                  className="vn-otp-box vn-touch-target"
                  onChange={(e) => handleDigitChange(idx, e.target.value)}
                  onKeyDown={(e) => handleDigitKeyDown(idx, e)}
                  onPaste={handlePaste}
                  disabled={verifying}
                />
              ))}
            </div>

            {verifyError && <Alert type="error" message={verifyError} />}

            <button
              type="submit"
              className="primary-button vn-touch-target vn-full-width"
              disabled={stayCode.length !== 6 || verifying}
            >
              {verifying ? "Checking code…" : "Continue"}
            </button>

            <p className="muted vn-demo-hint">
              Demo stay code for {roomName}: <strong>483920</strong>
            </p>
          </form>
        </section>
      )}

      {/* 3.2 Service Menu */}
      {step === "menu" && staySession && (
        <section className="vn-stack" aria-labelledby="hotel-menu-heading">
          <header className="vn-hotel-header panel-card">
            <div>
              <p className="eyebrow">{venueName}</p>
              <h1 id="hotel-menu-heading">{roomName} — Guest Services</h1>
            </div>
            <div className="vn-hotel-header-actions">
              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => {
                  setStep("requests");
                  refreshRequests(false);
                }}
              >
                My requests ({openRequestsCount})
              </button>
              <button
                type="button"
                className="danger-button vn-touch-target"
                onClick={() => setStep("feedback")}
              >
                End Session
              </button>
            </div>
          </header>

          {servicesAiEnabled && (
            <button
              type="button"
              className="secondary-button vn-touch-target vn-full-width"
              onClick={() => setAiSheetOpen(true)}
            >
              <span className="vn-ai-label vn-ai-label-inline">AI-generated</span>{" "}
              Ask about our services
            </button>
          )}

          {loadingCatalog ? (
            <LoadingSkeleton rows={4} message="Loading available services…" />
          ) : catalogError ? (
            <Alert
              type="error"
              message={catalogError}
              actionLabel="Retry"
              onAction={() => loadServicesAndAi(staySession.venueId, staySession.stayId)}
            />
          ) : catalog.length === 0 ? (
            <EmptyState
              title="No services available"
              message="No services are available right now. Please call reception."
              icon="🛎"
            />
          ) : (
            <div className="vn-service-grid">
              {catalog.map((svc) => (
                <button
                  key={svc.id}
                  type="button"
                  className="panel-card vn-service-card"
                  onClick={() => {
                    setSelectedType(svc);
                    setNote("");
                    setFormError("");
                    idempotencyKeyRef.current = null;
                    setStep("request_form");
                  }}
                >
                  <div className="vn-service-card-top">
                    <strong>{svc.name}</strong>
                    <span className="vn-sla-pill">Usually within {svc.slaMinutes} minutes</span>
                  </div>
                  <p className="muted">{svc.description}</p>
                </button>
              ))}
            </div>
          )}
        </section>
      )}

      {/* 3.3 Request Form */}
      {step === "request_form" && selectedType && staySession && (
        <section className="panel-card vn-stack" aria-labelledby="request-form-heading">
          <div>
            <p className="eyebrow">{roomName}</p>
            <h1 id="request-form-heading">{selectedType.name}</h1>
            <p className="muted">{selectedType.description}</p>
          </div>

          <form onSubmit={handleSendRequest} className="vn-stack" noValidate>
            <div className="vn-field">
              <label htmlFor="guest-req-room">Room</label>
              <input
                id="guest-req-room"
                type="text"
                className="vn-touch-target"
                value={roomName}
                readOnly
                aria-readonly="true"
              />
            </div>

            <div className="vn-field">
              <label htmlFor="guest-req-note">Note (optional)</label>
              <textarea
                id="guest-req-note"
                rows={4}
                maxLength={300}
                className="vn-textarea"
                placeholder="For example: two extra towels"
                value={note}
                onChange={(e) => setNote(e.target.value)}
                disabled={sendingRequest}
              />
              <span className="muted">{note.length}/300 characters</span>
            </div>

            {formError && <Alert type="error" message={formError} />}

            <div className="vn-confirm-actions">
              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => setStep("menu")}
                disabled={sendingRequest}
              >
                Back
              </button>
              <button
                type="submit"
                className="primary-button vn-touch-target"
                disabled={sendingRequest}
              >
                {sendingRequest ? "Sending…" : "Send request"}
              </button>
            </div>
          </form>
        </section>
      )}

      {/* 3.4 Request Status */}
      {step === "requests" && staySession && (
        <section className="vn-stack" aria-labelledby="guest-requests-heading">
          <header className="vn-hotel-header panel-card">
            <div>
              <p className="eyebrow">{roomName}</p>
              <h1 id="guest-requests-heading">My requests</h1>
            </div>
            <div className="vn-hotel-header-actions">
              <button
                type="button"
                className="secondary-button vn-touch-target"
                onClick={() => setStep("menu")}
              >
                Back to services
              </button>
              <button
                type="button"
                className="danger-button vn-touch-target"
                onClick={() => setStep("feedback")}
              >
                End Session
              </button>
            </div>
          </header>

          {requestsError && (
            <Alert
              type="error"
              message={requestsError}
              actionLabel="Retry"
              onAction={() => refreshRequests(false)}
            />
          )}

          {loadingRequests ? (
            <LoadingSkeleton rows={3} message="Loading your requests…" />
          ) : requests.length === 0 ? (
            <EmptyState
              title="No requests yet"
              message="Choose a service to send your first request to our team."
              icon="📋"
            />
          ) : (
            <div className="vn-stack">
              {requests.map((req) => (
                <article key={req.requestId} className="panel-card vn-request-card">
                  <div className="vn-order-status-row">
                    <div>
                      <strong>{req.typeName}</strong>
                      <div className="muted">{req.assignedTeam} team</div>
                    </div>
                    <StatusBadge
                      status={req.status}
                      labelOverride={
                        req.status === "CANCELLED" && req.cancelReason
                          ? req.cancelReason
                          : undefined
                      }
                    />
                  </div>

                  {req.note && <p className="vn-req-note">{req.note}</p>}

                  <p className="vn-guest-status-msg">
                    {req.status === "CANCELLED" && req.cancelReason
                      ? req.cancelReason
                      : GUEST_STATUS_TEXT[req.status]}
                  </p>

                  {req.slaBreached &&
                    ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(req.status) && (
                      <div className="vn-sla-notice" role="status">
                        This is taking longer than expected. We&apos;ve alerted the supervisor.
                      </div>
                    )}

                  <p className="muted">Expected by {formatClockTime(req.dueAt)}</p>

                  <ul className="vn-history-list" aria-label="Request timeline">
                    {req.history.map((h, i) => (
                      <li key={i} className="muted">
                        {h.toStatus.replace("_", " ")} · {formatClockTime(h.at)}
                      </li>
                    ))}
                  </ul>

                  <div className="vn-confirm-actions">
                    {(req.status === "NEW" || req.status === "ACCEPTED") && (
                      <button
                        type="button"
                        className="danger-button vn-touch-target"
                        disabled={actionBusyId === req.requestId}
                        onClick={() => setCancelTarget(req)}
                      >
                        Cancel
                      </button>
                    )}
                    {req.status === "DONE" && (
                      <>
                        <button
                          type="button"
                          className="secondary-button vn-touch-target"
                          disabled={actionBusyId === req.requestId}
                          onClick={() => handleGuestTransition(req.requestId, "reopen")}
                        >
                          Not yet
                        </button>
                        <button
                          type="button"
                          className="primary-button vn-touch-target"
                          disabled={actionBusyId === req.requestId}
                          onClick={() => handleGuestTransition(req.requestId, "confirm")}
                        >
                          Yes, thanks
                        </button>
                      </>
                    )}
                  </div>
                </article>
              ))}
            </div>
          )}
        </section>
      )}

      {/* 3.5 Feedback */}
      {step === "feedback" && (
        <section className="panel-card vn-stack" aria-labelledby="feedback-heading">
          {feedbackDone ? (
            <>
              <EmptyState
                title="Thank you for your feedback."
                message="Your stay has ended. Thank you."
                icon="⭐"
              />
              <button
                type="button"
                className="primary-button vn-touch-target"
                onClick={() => {
                  setStaySession(null);
                  setDigits(["", "", "", "", "", ""]);
                  setRating(0);
                  setComment("");
                  setFeedbackDone(false);
                  setStep("stay_code");
                }}
              >
                Back to room check-in
              </button>
            </>
          ) : (
            <>
              <h1 id="feedback-heading">How was your stay experience?</h1>
              <form onSubmit={handleSubmitFeedback} className="vn-stack" noValidate>
                <div className="vn-star-row" role="group" aria-label="Rating out of 5">
                  {[1, 2, 3, 4, 5].map((num) => (
                    <button
                      key={num}
                      type="button"
                      className={`vn-star-btn vn-touch-target ${rating >= num ? "is-selected" : ""}`}
                      aria-pressed={rating === num}
                      aria-label={`${num} of 5`}
                      onClick={() => setRating(num)}
                    >
                      <span aria-hidden="true">★</span>
                      <span className="vn-sr-only">{num} of 5</span>
                    </button>
                  ))}
                </div>
                {rating > 0 && <p className="muted">{rating} of 5</p>}

                <div className="vn-field">
                  <label htmlFor="guest-feedback-comment">Comment (optional)</label>
                  <textarea
                    id="guest-feedback-comment"
                    rows={3}
                    maxLength={300}
                    className="vn-textarea"
                    placeholder="Share anything we can improve…"
                    value={comment}
                    onChange={(e) => setComment(e.target.value)}
                  />
                </div>

                {feedbackError && <Alert type="error" message={feedbackError} />}

                <div className="vn-confirm-actions">
                  <button
                    type="button"
                    className="secondary-button vn-touch-target"
                    onClick={() => setStep("ended")}
                  >
                    Skip
                  </button>
                  <button
                    type="submit"
                    className="primary-button vn-touch-target"
                    disabled={sendingFeedback}
                  >
                    {sendingFeedback ? "Sending…" : "Send"}
                  </button>
                </div>
              </form>
            </>
          )}
        </section>
      )}

      {/* Session Ended */}
      {step === "ended" && (
        <section className="panel-card vn-stack">
          <EmptyState
            title="Your stay has ended. Thank you."
            message="Scan the room QR code anytime if you need help again."
            icon="👋"
          />
          <button
            type="button"
            className="primary-button vn-touch-target"
            onClick={() => {
              setStaySession(null);
              setDigits(["", "", "", "", "", ""]);
              setStep("stay_code");
            }}
          >
            Start again
          </button>
        </section>
      )}

      <ConfirmDialog
        isOpen={Boolean(cancelTarget)}
        title="Cancel this request?"
        message={
          cancelTarget
            ? `Your ${cancelTarget.typeName} request will be cancelled.`
            : ""
        }
        confirmLabel="Cancel request"
        cancelLabel="Keep request"
        variant="danger"
        isBusy={Boolean(actionBusyId)}
        onClose={() => setCancelTarget(null)}
        onConfirm={() => {
          if (cancelTarget) handleGuestTransition(cancelTarget.requestId, "cancel");
        }}
      />

      {staySession && (
        <AiAssistantSheet
          isOpen={aiSheetOpen}
          onClose={() => setAiSheetOpen(false)}
          venueId={staySession.venueId}
          scope="SERVICES"
        />
      )}
    </div>
  );
}
