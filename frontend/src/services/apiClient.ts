import type {
  AiFlagKey,
  ApiErrorData,
  CartResponse,
  CustomerOrder,
  CustomerSession,
  DepartmentQueueResponse,
  LiveOpsMetrics,
  LocationAiFlags,
  LocationSettings,
  MenuItem,
  MenuResponse,
  OfflineSettlementMethod,
  OpenBillSession,
  OpsAttentionResponse,
  PendingTableActivation,
  QrIssueResult,
  QrPrintSheetResult,
  ReconciliationRunSummary,
  RejectReason,
  ResourceStatus,
  SessionEndReason,
  StaffMemberSummary,
  StaffNotification,
  StaffOrderDetail,
  StaffOrderSummary,
  StaffPaymentDetail,
  StaffPaymentSummary,
  StaffRefundDetail,
  StaffRefundSummary,
  StaffUser,
  StockLevelEntry,
  TicketStatus,
  VenueLocation,
  VenueTableResource
} from "../types/domain";
import { generateTraceId } from "../utils/format";
import { handleMockRequest, MockApiError } from "./mockBackend";

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";
export const USE_MOCK_API = import.meta.env.VITE_USE_MOCK_API !== "false";

const CUSTOMER_TOKEN_KEY = "venue_nexus_customer_token";

export function getCustomerSessionToken(): string | null {
  return localStorage.getItem(CUSTOMER_TOKEN_KEY);
}

export function setCustomerSessionToken(token: string) {
  localStorage.setItem(CUSTOMER_TOKEN_KEY, token);
}

export function clearCustomerSessionToken() {
  localStorage.removeItem(CUSTOMER_TOKEN_KEY);
}

// --- Customer QR & OTP Check-In APIs ---
export const resolvePublicQr = (qrToken: string) =>
  apiRequest<{ venueName: string; resourceName: string; scanContext: string }>(
    "/api/v1/public/qr/resolve",
    {
      method: "POST",
      body: JSON.stringify({ qrToken })
    }
  );

export const requestCustomerOtp = (scanContext: string, mobile: string) =>
  apiRequest<{
    challengeId: string;
    maskedMobile: string;
    resendAfterSeconds: number;
    expiresInSeconds: number;
  }>("/api/v1/customer/otp/request", {
    method: "POST",
    body: JSON.stringify({ scanContext, mobile })
  });

export const verifyCustomerOtp = (challengeId: string, otp: string) =>
  apiRequest<{ sessionState: string; sessionToken: string }>(
    "/api/v1/customer/otp/verify",
    {
      method: "POST",
      body: JSON.stringify({ challengeId, otp })
    }
  );

export const getDemoOtpHint = (mobile: string) =>
  apiRequest<{ message: string }>(
    `/api/v1/public/qr/demo-otp?mobile=${encodeURIComponent(mobile)}`
  );

export class ApiClientError extends Error {
  errorData: ApiErrorData;
  constructor(errorData: ApiErrorData) {
    super(errorData.message);
    this.name = "ApiClientError";
    this.errorData = errorData;
  }
}

export async function apiRequest<T>(path: string, options: RequestInit = {}): Promise<T> {
  const traceId = generateTraceId();
  const headers = new Headers(options.headers);
  headers.set("Accept", "application/json");
  headers.set("X-Trace-Id", traceId);
  if (options.body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }

  if (USE_MOCK_API) {
    try {
      return await handleMockRequest<T>(path, { ...options, headers, traceId });
    } catch (err) {
      if (err instanceof MockApiError) {
        throw new ApiClientError(err.errorData);
      }
      throw err;
    }
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    credentials: "include",
    headers
  });

  if (!response.ok) {
    let errorData: ApiErrorData = {
      status: response.status,
      code: `HTTP_${response.status}`,
      message:
        response.status === 403
          ? "You do not have permission to perform this action."
          : response.status === 404
            ? "Requested record was not found or is not available to you."
            : `Request failed (${response.status})`,
      traceId: response.headers.get("X-Trace-Id") || traceId,
      details: []
    };

    try {
      const body = await response.json();
      errorData = {
        status: body.status || response.status,
        code: body.code || body.error || errorData.code,
        message: body.message || body.detail || errorData.message,
        path: body.path || path,
        traceId: body.traceId || errorData.traceId,
        details: body.details || []
      };
    } catch {
      // Non-JSON error response
    }

    throw new ApiClientError(errorData);
  }

  if (response.status === 204) return null as T;
  return (await response.json()) as T;
}

// --- Customer Portal APIs ---
export const getCustomerSession = () =>
  apiRequest<CustomerSession>("/api/v1/customer/session");

export const endCustomerSession = (reason: SessionEndReason = "MANUAL") =>
  apiRequest<{ status: string; ended: boolean }>("/api/v1/customer/session/end", {
    method: "POST",
    body: JSON.stringify({ reason })
  });

export const getCustomerMenu = () =>
  apiRequest<MenuResponse>("/api/v1/customer/menu");

export const getCustomerCart = () =>
  apiRequest<CartResponse>("/api/v1/customer/cart");

export const addToCustomerCart = (menuItemId: string, quantity = 1, notes = "") =>
  apiRequest<CartResponse>("/api/v1/customer/cart/items", {
    method: "POST",
    body: JSON.stringify({ menuItemId, quantity, notes })
  });

export const updateCustomerCartItem = (
  menuItemId: string,
  payload: { quantity?: number; notes?: string }
) =>
  apiRequest<CartResponse>(`/api/v1/customer/cart/items/${encodeURIComponent(menuItemId)}`, {
    method: "PATCH",
    body: JSON.stringify(payload)
  });

export const removeCustomerCartItem = (menuItemId: string) =>
  apiRequest<CartResponse>(`/api/v1/customer/cart/items/${encodeURIComponent(menuItemId)}`, {
    method: "DELETE"
  });

export const placeCustomerOrder = (
  items: Array<{ menuItemId: string; quantity: number; notes?: string; expectedPricePaise?: number }>,
  idempotencyKey: string
) =>
  apiRequest<CustomerOrder>("/api/v1/customer/orders", {
    method: "POST",
    headers: { "Idempotency-Key": idempotencyKey },
    body: JSON.stringify({ items })
  });

export const getCustomerOrders = () =>
  apiRequest<CustomerOrder[]>("/api/v1/customer/orders");

// --- Staff Pending Activations APIs ---
export const getPendingTableActivations = (venueId?: string) => {
  const q = venueId ? `?venueId=${encodeURIComponent(venueId)}` : "";
  return apiRequest<PendingTableActivation[]>(`/api/v1/staff/sessions/pending${q}`);
};

export const confirmTableActivation = (sessionId: string, version: number) =>
  apiRequest<PendingTableActivation>(
    `/api/v1/staff/sessions/${encodeURIComponent(sessionId)}/confirm`,
    {
      method: "POST",
      body: JSON.stringify({ version })
    }
  );

export const rejectTableActivation = (
  sessionId: string,
  version: number,
  reason: RejectReason,
  note?: string
) =>
  apiRequest<PendingTableActivation>(
    `/api/v1/staff/sessions/${encodeURIComponent(sessionId)}/reject`,
    {
      method: "POST",
      body: JSON.stringify({ version, reason, note: note?.trim() || undefined })
    }
  );

// --- Staff Venue & Tables + QR APIs ---
export const getStaffVenues = () =>
  apiRequest<VenueLocation[]>("/api/v1/staff/venues");

export const getVenueTables = (venueId: string) =>
  apiRequest<VenueTableResource[]>(
    `/api/v1/staff/resources?venueId=${encodeURIComponent(venueId)}`
  );

export const updateTableStatus = (resourceId: string, status: ResourceStatus) =>
  apiRequest<VenueTableResource>(
    `/api/v1/staff/resources/${encodeURIComponent(resourceId)}/status`,
    {
      method: "PATCH",
      body: JSON.stringify({ status })
    }
  );

export const issueTableQr = (resourceId: string) =>
  apiRequest<QrIssueResult>(`/api/v1/staff/resources/${encodeURIComponent(resourceId)}/qr`, {
    method: "POST"
  });

export const reissueTableQr = (resourceId: string) =>
  apiRequest<QrIssueResult>(
    `/api/v1/staff/resources/${encodeURIComponent(resourceId)}/qr/reissue`,
    { method: "POST" }
  );

export const revokeTableQr = (resourceId: string) =>
  apiRequest<VenueTableResource>(
    `/api/v1/staff/resources/${encodeURIComponent(resourceId)}/qr/revoke`,
    { method: "POST" }
  );

export const getTableQrPrintSheet = (resourceId: string) =>
  apiRequest<QrPrintSheetResult>(
    `/api/v1/staff/resources/${encodeURIComponent(resourceId)}/qr-sheet`
  );

// --- Staff Catalogue Management APIs ---
export const getStaffCatalogue = (venueId: string) =>
  apiRequest<MenuItem[]>(
    `/api/v1/staff/menu-items?venueId=${encodeURIComponent(venueId)}`
  );

export interface MenuItemPayload {
  venueId: string;
  name: string;
  description: string;
  pricePaise: number;
  category: string;
  department: string;
  dietaryTags: string[];
  available: boolean;
  sortOrder: number;
}

export const createMenuItem = (payload: MenuItemPayload) =>
  apiRequest<MenuItem>("/api/v1/staff/menu-items", {
    method: "POST",
    body: JSON.stringify(payload)
  });

export const updateMenuItem = (id: string, payload: MenuItemPayload) =>
  apiRequest<MenuItem>(`/api/v1/staff/menu-items/${encodeURIComponent(id)}`, {
    method: "PUT",
    body: JSON.stringify(payload)
  });

export const toggleMenuItemAvailability = (id: string, available: boolean) =>
  apiRequest<MenuItem>(`/api/v1/staff/menu-items/${encodeURIComponent(id)}/availability`, {
    method: "PATCH",
    body: JSON.stringify({ available })
  });

// --- Sprint 3 Phase 7: Staff Orders APIs ---
export const getStaffCurrentUser = () =>
  apiRequest<StaffUser>("/api/v1/staff/me");

export const getStaffOrders = (venueId: string, status?: string) => {
  const params = new URLSearchParams({ venueId });
  if (status && status !== "ALL") params.set("status", status);
  return apiRequest<StaffOrderSummary[]>(`/api/v1/staff/orders?${params.toString()}`);
};

export const getStaffOrderDetail = (orderId: string) =>
  apiRequest<StaffOrderDetail>(`/api/v1/staff/orders/${encodeURIComponent(orderId)}`);

export const acceptStaffOrder = (orderId: string, version: number) =>
  apiRequest<StaffOrderSummary>(`/api/v1/staff/orders/${encodeURIComponent(orderId)}/accept`, {
    method: "POST",
    body: JSON.stringify({ version })
  });

export const rejectStaffOrder = (orderId: string, reason: string, version: number) =>
  apiRequest<StaffOrderSummary>(`/api/v1/staff/orders/${encodeURIComponent(orderId)}/reject`, {
    method: "POST",
    body: JSON.stringify({ reason, version })
  });

export const cancelStaffOrder = (orderId: string, reason: string, version: number) =>
  apiRequest<StaffOrderDetail>(`/api/v1/staff/orders/${encodeURIComponent(orderId)}/cancel`, {
    method: "POST",
    body: JSON.stringify({ reason, version })
  });

export const markStaffOrderServed = (orderId: string, version: number) =>
  apiRequest<StaffOrderDetail>(`/api/v1/staff/orders/${encodeURIComponent(orderId)}/served`, {
    method: "POST",
    body: JSON.stringify({ version })
  });

// --- Sprint 3 Phase 7: Department Queue & AI Suggestions APIs ---
export const getDepartmentQueue = (venueId: string, department?: string) => {
  const params = new URLSearchParams({ venueId });
  if (department) params.set("department", department);
  return apiRequest<DepartmentQueueResponse>(`/api/v1/staff/department-queue?${params.toString()}`);
};

export const updateTicketStatus = (ticketId: string, status: TicketStatus, version: number) =>
  apiRequest<{ ticketId: string; status: TicketStatus; version: number }>(
    `/api/v1/staff/tickets/${encodeURIComponent(ticketId)}/status`,
    {
      method: "POST",
      body: JSON.stringify({ status, version })
    }
  );

export const respondToAiSuggestion = (suggestionId: string, accepted: boolean) =>
  apiRequest<{ id: string; accepted: boolean }>(
    `/api/v1/staff/ai/suggestions/${encodeURIComponent(suggestionId)}/respond`,
    {
      method: "POST",
      body: JSON.stringify({ accepted })
    }
  );

// --- Sprint 3 Phase 7: Payments, Offline Settlement & Receipts APIs ---
export const getStaffPayments = (filters: {
  venueId: string;
  from?: string;
  to?: string;
  status?: string;
  needsReview?: boolean;
}) => {
  const params = new URLSearchParams({ venueId: filters.venueId });
  if (filters.from) params.set("from", filters.from);
  if (filters.to) params.set("to", filters.to);
  if (filters.status && filters.status !== "ALL") params.set("status", filters.status);
  if (filters.needsReview) params.set("needsReview", "true");
  return apiRequest<StaffPaymentSummary[]>(`/api/v1/staff/payments?${params.toString()}`);
};

export const getStaffPaymentDetail = (paymentId: string) =>
  apiRequest<StaffPaymentDetail>(`/api/v1/staff/payments/${encodeURIComponent(paymentId)}`);

export const reverifyStaffPayment = (paymentId: string) =>
  apiRequest<StaffPaymentDetail>(`/api/v1/staff/payments/${encodeURIComponent(paymentId)}/reverify`, {
    method: "POST"
  });

export const resendReceipt = (receiptId: string) =>
  apiRequest<{ receiptId: string; downloadUrl: string; expiresInSeconds: number }>(
    `/api/v1/staff/receipts/${encodeURIComponent(receiptId)}/resend`,
    { method: "POST" }
  );

export const getLocationSettings = (locationId: string) =>
  apiRequest<LocationSettings>(
    `/api/v1/staff/settings/location?locationId=${encodeURIComponent(locationId)}`
  );

export const getOpenBillSessions = (venueId: string) =>
  apiRequest<OpenBillSession[]>(
    `/api/v1/staff/sessions/open?venueId=${encodeURIComponent(venueId)}`
  );

export const settleSessionOffline = (
  sessionId: string,
  payload: { method: OfflineSettlementMethod; reference: string; reason: string }
) =>
  apiRequest<{ paymentId: string; sessionState: string; message: string }>(
    `/api/v1/staff/sessions/${encodeURIComponent(sessionId)}/settle-offline`,
    {
      method: "POST",
      body: JSON.stringify(payload)
    }
  );

// --- Sprint 3 Phase 7: Refunds APIs ---
export const getStaffRefunds = (venueId: string, status?: string) => {
  const params = new URLSearchParams({ venueId });
  if (status && status !== "ALL") params.set("status", status);
  return apiRequest<StaffRefundSummary[]>(`/api/v1/staff/refunds?${params.toString()}`);
};

export const getStaffRefundDetail = (refundId: string) =>
  apiRequest<StaffRefundDetail>(`/api/v1/staff/refunds/${encodeURIComponent(refundId)}`);

export const requestStaffRefund = (
  payload: { paymentId: string; amountPaise: number; reason: string },
  idempotencyKey: string
) =>
  apiRequest<StaffRefundSummary>("/api/v1/staff/refunds", {
    method: "POST",
    headers: { "Idempotency-Key": idempotencyKey },
    body: JSON.stringify(payload)
  });

export const approveStaffRefund = (refundId: string, note?: string) =>
  apiRequest<StaffRefundSummary>(`/api/v1/staff/refunds/${encodeURIComponent(refundId)}/approve`, {
    method: "POST",
    body: JSON.stringify({ note: note?.trim() || undefined })
  });

export const rejectStaffRefund = (refundId: string, note: string) =>
  apiRequest<StaffRefundSummary>(`/api/v1/staff/refunds/${encodeURIComponent(refundId)}/reject`, {
    method: "POST",
    body: JSON.stringify({ note })
  });

// --- Sprint 3 Phase 7: Notifications APIs ---
export const getStaffNotifications = (venueId: string) =>
  apiRequest<StaffNotification[]>(
    `/api/v1/staff/notifications?venueId=${encodeURIComponent(venueId)}`
  );

export const markNotificationRead = (notificationId: string) =>
  apiRequest<{ id: string; read: boolean }>(
    `/api/v1/staff/notifications/${encodeURIComponent(notificationId)}/read`,
    { method: "POST" }
  );

// --- Sprint 3 Phase 7.4: Recovery, Reconciliation & Live Operations APIs ---
export const getOpsAttention = (venueId: string) =>
  apiRequest<OpsAttentionResponse>(
    `/api/v1/staff/ops/attention?venueId=${encodeURIComponent(venueId)}`
  );

export const getOpsLive = (venueId: string) =>
  apiRequest<LiveOpsMetrics>(
    `/api/v1/staff/ops/live?venueId=${encodeURIComponent(venueId)}`
  );

export const runReconciliation = (venueId: string) =>
  apiRequest<ReconciliationRunSummary>(
    `/api/v1/staff/reconciliation/run?venueId=${encodeURIComponent(venueId)}`,
    { method: "POST" }
  );

export const resetStaffTicket = (ticketId: string, reason: string) =>
  apiRequest<{ ticketId: string; status: TicketStatus; message: string }>(
    `/api/v1/staff/tickets/${encodeURIComponent(ticketId)}/reset`,
    {
      method: "POST",
      body: JSON.stringify({ reason })
    }
  );

export const closeTableSession = (sessionId: string, reason: string) =>
  apiRequest<{ sessionId: string; state: string; message: string }>(
    `/api/v1/staff/sessions/${encodeURIComponent(sessionId)}/close`,
    {
      method: "POST",
      body: JSON.stringify({ reason })
    }
  );

// --- Sprint 3 Phase 7.5: Location Settings, Staff Departments & AI Settings APIs ---
export const updateLocationSettings = (payload: LocationSettings) =>
  apiRequest<LocationSettings>("/api/v1/staff/settings/location", {
    method: "PUT",
    body: JSON.stringify(payload)
  });

export const getStaffUsers = (venueId: string) =>
  apiRequest<StaffMemberSummary[]>(
    `/api/v1/staff/users?venueId=${encodeURIComponent(venueId)}`
  );

export const updateStaffUserDepartments = (userId: string, departments: string[]) =>
  apiRequest<{ userId: string; departments: string[] }>(
    `/api/v1/staff/users/${encodeURIComponent(userId)}/departments`,
    {
      method: "PUT",
      body: JSON.stringify({ departments })
    }
  );

export const getAiFlags = (locationId?: string) => {
  const q = locationId ? `?locationId=${encodeURIComponent(locationId)}` : "";
  return apiRequest<LocationAiFlags[]>(`/api/v1/staff/ai/flags${q}`);
};

export const updateAiFlag = (locationId: string, flag: AiFlagKey, enabled: boolean) =>
  apiRequest<LocationAiFlags>("/api/v1/staff/ai/flags", {
    method: "PUT",
    body: JSON.stringify({ locationId, flag, enabled })
  });

// --- Optional Stock Management APIs ---
export const getStaffStock = (venueId: string) =>
  apiRequest<StockLevelEntry[]>(
    `/api/v1/staff/stock?venueId=${encodeURIComponent(venueId)}`
  );

export const updateStaffStock = (menuItemId: string, quantity: number | null) =>
  apiRequest<StockLevelEntry>(
    `/api/v1/staff/stock/${encodeURIComponent(menuItemId)}`,
    {
      method: "PUT",
      body: JSON.stringify({ quantity })
    }
  );
