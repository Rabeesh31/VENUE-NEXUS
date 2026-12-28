import type {
  ApiErrorData,
  CartResponse,
  CustomerOrder,
  CustomerSession,
  MenuItem,
  MenuResponse,
  PendingTableActivation,
  QrIssueResult,
  RejectReason,
  ResourceStatus,
  SessionEndReason,
  VenueLocation,
  VenueTableResource
} from "../types/domain";
import { generateTraceId } from "../utils/format";
import { handleMockRequest, MockApiError } from "./mockBackend";
import {
  apiRequest as authenticatedApiRequest,
  getApiErrorData
} from "../features/shared/apiClient.js";

export const USE_MOCK_API =
  import.meta.env.MODE === "test" ||
  import.meta.env.VITE_USE_MOCK_API === "true";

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

function toStaffMenuItem(item: Record<string, unknown>): MenuItem {
  const price = item.price as number | string | undefined;
  return {
    ...(item as unknown as MenuItem),
    pricePaise: item.pricePaise != null
      ? Number(item.pricePaise)
      : Math.round(Number(price || 0) * 100)
  };
}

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
    if (
    path.startsWith("/api/v1/customer/") &&
    !path.startsWith("/api/v1/customer/otp/") &&
    !headers.has("Authorization")
  ) {
    const customerToken = getCustomerSessionToken();
    if (customerToken) {
      headers.set("Authorization", `Bearer ${customerToken}`);
    }
  }

  try {
      return await handleMockRequest<T>(path, { ...options, headers, traceId });
    } catch (err) {
      if (err instanceof MockApiError) {
        throw new ApiClientError(err.errorData);
      }
      throw err;
    }
  }

  if (
    path.startsWith("/api/v1/customer/") &&
    !path.startsWith("/api/v1/customer/otp/") &&
    !headers.has("Authorization")
  ) {
    const customerToken = getCustomerSessionToken();
    if (customerToken) {
      headers.set("Authorization", `Bearer ${customerToken}`);
    }
  }

  try {
    return await authenticatedApiRequest<T>(path, {
      ...options,
      credentials: "include",
      headers: Object.fromEntries(headers.entries())
    });
  } catch (err) {
    const errorData = getApiErrorData(err);
    if (errorData) {
      throw new ApiClientError({
        status: errorData.status,
        code: errorData.code,
        message: errorData.message,
        path: errorData.path || path,
        traceId: errorData.traceId || traceId,
        details: errorData.details || []
      });
    }
    throw err;
  }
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

// --- Customer Portal APIs ---
export const getCustomerSession = () =>
  apiRequest<CustomerSession>("/api/v1/customer/session");

export const endCustomerSession = (reason: SessionEndReason = "MANUAL") =>
  apiRequest<{ status: string; ended: boolean }>("/api/v1/customer/session/end", {
    method: "POST",
    body: JSON.stringify({ reason })
  });

export const getCustomerMenu = () =>
  apiRequest<Record<string, unknown>>("/api/v1/customer/menu").then((response) =>
    ({
      venueName: String(response.venueName || ""),
      resourceName: String(response.resourceName || ""),
      categories: Array.isArray(response.categories)
        ? response.categories as string[]
        : Array.isArray(response.items)
          ? [...new Set((response.items as Record<string, unknown>[]).map((item) => String(item.category)))]
          : [],
      items: Array.isArray(response.items)
        ? (response.items as Record<string, unknown>[]).map(toStaffMenuItem)
        : Object.values(response)
            .filter(Array.isArray)
            .flat()
            .map((item) => toStaffMenuItem(item as Record<string, unknown>)),
      suggestedItems: []
    }) as MenuResponse
  );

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
    `/api/v1/staff/sessions/${encodeURIComponent(sessionId)}/reject?reason=${encodeURIComponent(reason)}`,
    {
      method: "POST",
      body: JSON.stringify({ version, reason, note: note?.trim() || undefined })
    }
  );

// --- Staff Venue & Tables + QR APIs ---
export const getStaffVenues = () =>
  USE_MOCK_API
    ? apiRequest<VenueLocation[]>("/api/v1/staff/venues")
    : apiRequest<{ items?: Record<string, unknown>[] }>("/api/v1/locations").then((response) =>
        (response.items || []).map((item) => ({
          id: String(item.id),
          name: String(item.name),
          timezone: String(item.timezone || "UTC"),
          currency: String(item.currency || "INR"),
          status: "ACTIVE"
        })) as VenueLocation[]
      );

export const getVenueTables = (venueId: string) =>
  USE_MOCK_API
    ? apiRequest<VenueTableResource[]>(
        `/api/v1/staff/resources?venueId=${encodeURIComponent(venueId)}`
      )
    : apiRequest<{ items?: Record<string, unknown>[] }>(
        `/api/v1/resources?locationId=${encodeURIComponent(venueId)}`
      ).then((response) =>
        (response.items || []).map((item) => ({
          id: String(item.id),
          locationId: String(item.locationId || venueId),
          code: String(item.code || ""),
          displayName: String(item.displayName || item.code || ""),
          type: (item.type || "TABLE") as VenueTableResource["type"],
          status: (item.status || "AVAILABLE") as ResourceStatus,
          qrStatus: (item.qrStatus || "NONE") as VenueTableResource["qrStatus"],
          qrVersion: item.qrVersion == null ? null : Number(item.qrVersion)
        })) as VenueTableResource[]
      );

export const updateTableStatus = (resourceId: string, status: ResourceStatus) =>
  apiRequest<VenueTableResource>(
    `/api/v1/resources/${encodeURIComponent(resourceId)}`,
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
  apiRequest<{
    url?: string;
    presignedUrl?: string;
    format?: "PDF" | "PNG";
    expiresInSeconds?: number;
  }>(
    `/api/v1/staff/resources/${encodeURIComponent(resourceId)}/qr-sheet`
  ).then((response) => ({
    resourceId,
    presignedUrl: response.presignedUrl || response.url || "",
    expiresAt: new Date(Date.now() + (response.expiresInSeconds || 0) * 1000).toISOString(),
    format: response.format || "PDF",
    venueName: "",
    tableName: "",
    qrSvg: ""
  }));

// --- Staff Catalogue Management APIs ---
export const getStaffCatalogue = (venueId: string) =>
  USE_MOCK_API
    ? apiRequest<MenuItem[]>(`/api/v1/staff/menu-items?venueId=${encodeURIComponent(venueId)}`)
    : apiRequest<{ items?: Record<string, unknown>[] }>(
        `/api/v1/staff/venues/${encodeURIComponent(venueId)}/menu-items`
      ).then((response) => (response.items || []).map(toStaffMenuItem));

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
  USE_MOCK_API
    ? apiRequest<MenuItem>("/api/v1/staff/menu-items", {
        method: "POST",
        body: JSON.stringify(payload)
      })
    : apiRequest<Record<string, unknown>>(
        `/api/v1/staff/venues/${encodeURIComponent(payload.venueId)}/menu-items`,
        {
          method: "POST",
          body: JSON.stringify({
            name: payload.name,
            description: payload.description,
            price: payload.pricePaise / 100,
            category: payload.category,
            department: payload.department,
            dietaryTags: payload.dietaryTags,
            available: payload.available,
            sortOrder: payload.sortOrder
          })
        }
      ).then((item) => toStaffMenuItem(item));

export const updateMenuItem = (id: string, payload: MenuItemPayload) =>
  USE_MOCK_API
    ? apiRequest<MenuItem>(`/api/v1/staff/menu-items/${encodeURIComponent(id)}`, {
        method: "PUT",
        body: JSON.stringify(payload)
      })
    : apiRequest<Record<string, unknown>>(
        `/api/v1/staff/venues/${encodeURIComponent(payload.venueId)}/menu-items/${encodeURIComponent(id)}`,
        {
          method: "PUT",
          body: JSON.stringify({
            name: payload.name,
            description: payload.description,
            price: payload.pricePaise / 100,
            category: payload.category,
            department: payload.department,
            dietaryTags: payload.dietaryTags,
            available: payload.available,
            sortOrder: payload.sortOrder
          })
        }
      ).then((item) => toStaffMenuItem(item));

export const toggleMenuItemAvailability = (venueId: string, id: string, available: boolean) =>
  USE_MOCK_API
    ? apiRequest<MenuItem>(`/api/v1/staff/menu-items/${encodeURIComponent(id)}/availability`, {
        method: "PATCH",
        body: JSON.stringify({ available })
      })
    : apiRequest<Record<string, unknown>>(
        `/api/v1/staff/venues/${encodeURIComponent(venueId)}/menu-items/${encodeURIComponent(id)}/availability?available=${available}`,
        { method: "PATCH" }
      ).then((item) => toStaffMenuItem(item));
