import type {
  ApiErrorData,
  CartItem,
  CartNotice,
  CartResponse,
  CustomerOrder,
  CustomerSession,
  MenuItem,
  MenuResponse,
  PendingTableActivation,
  QrIssueResult,
  QrPrintSheetResult,
  RejectReason,
  ResourceStatus,
  SessionEndReason,
  VenueLocation,
  VenueTableResource
} from "../types/domain";
import { generateUuid } from "../utils/format";
import { handleSprint3MockRequest, resetSprint3MockState } from "./mockSprint3";
import { handleSprint4MockRequest, resetSprint4MockState, Sprint4MockError } from "./mockSprint4";

export class MockApiError extends Error {
  errorData: ApiErrorData;
  constructor(errorData: ApiErrorData) {
    super(errorData.message);
    this.errorData = errorData;
  }
}

interface MockState {
  venues: VenueLocation[];
  resources: VenueTableResource[];
  menuItems: MenuItem[];
  session: CustomerSession;
  cartBySession: Record<string, Array<{ menuItemId: string; quantity: number; notes: string; snapshotPricePaise: number }>>;
  ordersBySession: Record<string, CustomerOrder[]>;
  idempotencyMap: Record<string, CustomerOrder>;
  pendingActivations: PendingTableActivation[];
  qrVersions: Record<string, number>;
  qrSheets: Record<string, QrPrintSheetResult>;
  orderCounter: number;
}

function createInitialState(): MockState {
  const now = Date.now();
  return {
    venues: [
      { id: "venue-1", name: "Café Aroma — Indiranagar", timezone: "Asia/Kolkata", currency: "INR", status: "ACTIVE" },
      { id: "venue-2", name: "Café Aroma — Koramangala", timezone: "Asia/Kolkata", currency: "INR", status: "ACTIVE" }
    ],
    resources: [
      {
        id: "res-t7",
        locationId: "venue-1",
        code: "T7",
        displayName: "Table 7",
        type: "TABLE",
        spaceName: "Main Hall",
        departmentName: "Floor Service",
        status: "OCCUPIED",
        qrStatus: "ACTIVE",
        qrVersion: 1,
        qrIssuedAt: new Date(now - 86400_000).toISOString()
      },
      {
        id: "res-t8",
        locationId: "venue-1",
        code: "T8",
        displayName: "Table 8",
        type: "TABLE",
        spaceName: "Main Hall",
        departmentName: "Floor Service",
        status: "AVAILABLE",
        qrStatus: "NONE",
        qrVersion: null,
        qrIssuedAt: null
      },
      {
        id: "res-t9",
        locationId: "venue-1",
        code: "T9",
        displayName: "Table 9",
        type: "TABLE",
        spaceName: "Patio Terrace",
        departmentName: "Floor Service",
        status: "AVAILABLE",
        qrStatus: "REVOKED",
        qrVersion: 1,
        qrIssuedAt: new Date(now - 172800_000).toISOString()
      },
      {
        id: "res-t10",
        locationId: "venue-1",
        code: "T10",
        displayName: "Table 10",
        type: "TABLE",
        spaceName: "Patio Terrace",
        departmentName: "Floor Service",
        status: "OUT_OF_SERVICE",
        qrStatus: "NONE",
        qrVersion: null,
        qrIssuedAt: null
      },
      {
        id: "res-k2-t1",
        locationId: "venue-2",
        code: "T1",
        displayName: "Table 1",
        type: "TABLE",
        spaceName: "Ground Floor",
        departmentName: "Floor Service",
        status: "AVAILABLE",
        qrStatus: "ACTIVE",
        qrVersion: 1,
        qrIssuedAt: new Date(now - 3600_000).toISOString()
      }
    ],
    menuItems: [
      {
        id: "menu-1",
        venueId: "venue-1",
        name: "Masala Dosa",
        description: "Crisp fermented rice crepe filled with spiced potato masala, served with sambar and chutneys.",
        pricePaise: 18000,
        category: "South Indian",
        department: "KITCHEN",
        dietaryTags: ["Veg", "Gluten-Free"],
        available: true,
        sortOrder: 1
      },
      {
        id: "menu-2",
        venueId: "venue-1",
        name: "Idli Vada Combo",
        description: "Two steamed rice cakes paired with a crisp lentil doughnut, coconut chutney and hot sambar.",
        pricePaise: 14000,
        category: "South Indian",
        department: "KITCHEN",
        dietaryTags: ["Veg", "Vegan"],
        available: true,
        sortOrder: 2
      },
      {
        id: "menu-3",
        venueId: "venue-1",
        name: "Paneer Tikka Platter",
        description: "Char-grilled cottage cheese marinated in spiced yoghurt with bell peppers and mint chutney.",
        pricePaise: 32000,
        category: "Starters",
        department: "KITCHEN",
        dietaryTags: ["Veg", "High-Protein"],
        available: true,
        sortOrder: 3
      },
      {
        id: "menu-4",
        venueId: "venue-1",
        name: "Guntur Chilli Chicken",
        description: "Fiery Andhra-style pan-tossed chicken with curry leaves, crushed garlic and roasted red chillies.",
        pricePaise: 36000,
        category: "Starters",
        department: "KITCHEN",
        dietaryTags: ["Spicy", "Gluten-Free"],
        available: true,
        sortOrder: 4
      },
      {
        id: "menu-5",
        venueId: "venue-1",
        name: "Malabar Parotta & Veg Kurma",
        description: "Flaky layered flatbread served with aromatic coconut vegetable kurma.",
        pricePaise: 24000,
        category: "Mains",
        department: "KITCHEN",
        dietaryTags: ["Veg"],
        available: true,
        sortOrder: 5
      },
      {
        id: "menu-6",
        venueId: "venue-1",
        name: "Filter Coffee",
        description: "Traditional South Indian decoction coffee brewed with frothy steamed milk.",
        pricePaise: 9000,
        category: "Beverages",
        department: "BAR",
        dietaryTags: ["Veg"],
        available: true,
        sortOrder: 6
      },
      {
        id: "menu-7",
        venueId: "venue-1",
        name: "Fresh Lime Soda",
        description: "Chilled sparkling citrus refresher crafted to order (sweet or salted).",
        pricePaise: 11000,
        category: "Beverages",
        department: "BAR",
        dietaryTags: ["Veg", "Vegan", "Gluten-Free"],
        available: true,
        sortOrder: 7
      },
      {
        id: "menu-8",
        venueId: "venue-1",
        name: "Ragi Mudde & Saaru",
        description: "Traditional finger millet balls served with slow-simmered lentil broth.",
        pricePaise: 22000,
        category: "Mains",
        department: "KITCHEN",
        dietaryTags: ["Veg", "Vegan", "Gluten-Free"],
        available: false,
        sortOrder: 8
      },
      {
        id: "menu-9",
        venueId: "venue-1",
        name: "Warm Gulab Jamun",
        description: "Two soft milk-solid dumplings steeped in cardamom and rose-water syrup.",
        pricePaise: 13000,
        category: "Desserts",
        department: "KITCHEN",
        dietaryTags: ["Veg"],
        available: true,
        sortOrder: 9
      }
    ],
    session: {
      sessionId: "sess-active-t7",
      venueId: "venue-1",
      venueName: "Café Aroma — Indiranagar",
      resourceId: "res-t7",
      resourceName: "Table 7",
      state: "ACTIVE",
      idleExpiresInSeconds: 840,
      cutoffPassed: false
    },
    cartBySession: {},
    ordersBySession: {},
    idempotencyMap: {},
    pendingActivations: [
      {
        sessionId: "sess-pend-1",
        venueId: "venue-1",
        resourceId: "res-t8",
        tableName: "Table 8",
        requestedAt: new Date(now - 2 * 60_000).toISOString(),
        maskedMobile: "+91 •••••• 3210",
        status: "REQUESTED",
        version: 1
      },
      {
        sessionId: "sess-pend-2",
        venueId: "venue-1",
        resourceId: "res-t9",
        tableName: "Table 9",
        requestedAt: new Date(now - 4 * 60_000).toISOString(),
        maskedMobile: "+91 •••••• 8492",
        status: "REQUESTED",
        version: 1
      },
      {
        sessionId: "sess-pend-3",
        venueId: "venue-1",
        resourceId: "res-t10",
        tableName: "Table 2",
        requestedAt: new Date(now - 11 * 60_000).toISOString(),
        maskedMobile: "+91 •••••• 1104",
        status: "EXPIRED",
        version: 2,
        handledReason: "Expired"
      }
    ],
    qrVersions: {
      "res-t7": 1,
      "res-t9": 1,
      "res-k2-t1": 1
    },
    qrSheets: {},
    orderCounter: 1041
  };
}

let state: MockState = createInitialState();

export function resetMockState(): void {
  state = createInitialState();
  resetSprint3MockState();
  resetSprint4MockState();
}

export function getMockStateSnapshot(): MockState {
  return state;
}

function generateQrSvg(code: string): string {
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 220 220" width="220" height="220" role="img" aria-label="QR code for ${code}">
    <rect width="220" height="220" fill="#ffffff"/>
    <rect x="16" y="16" width="48" height="48" fill="#142c4e"/>
    <rect x="24" y="24" width="32" height="32" fill="#ffffff"/>
    <rect x="32" y="32" width="16" height="16" fill="#142c4e"/>
    <rect x="156" y="16" width="48" height="48" fill="#142c4e"/>
    <rect x="164" y="24" width="32" height="32" fill="#ffffff"/>
    <rect x="172" y="32" width="16" height="16" fill="#142c4e"/>
    <rect x="16" y="156" width="48" height="48" fill="#142c4e"/>
    <rect x="24" y="164" width="32" height="32" fill="#ffffff"/>
    <rect x="32" y="172" width="16" height="16" fill="#142c4e"/>
    <rect x="80" y="24" width="14" height="14" fill="#142c4e"/>
    <rect x="108" y="24" width="14" height="14" fill="#142c4e"/>
    <rect x="128" y="46" width="14" height="14" fill="#142c4e"/>
    <rect x="80" y="64" width="14" height="14" fill="#142c4e"/>
    <rect x="24" y="88" width="14" height="14" fill="#142c4e"/>
    <rect x="56" y="88" width="20" height="20" fill="#142c4e"/>
    <rect x="92" y="88" width="36" height="28" fill="#142c4e"/>
    <rect x="148" y="88" width="24" height="20" fill="#142c4e"/>
    <rect x="84" y="136" width="22" height="22" fill="#142c4e"/>
    <rect x="124" y="148" width="22" height="14" fill="#142c4e"/>
    <rect x="164" y="164" width="24" height="24" fill="#142c4e"/>
    <rect x="84" y="96" width="52" height="18" rx="3" fill="#ffffff"/>
    <text x="110" y="109" text-anchor="middle" font-family="monospace" font-size="11" font-weight="bold" fill="#142c4e">${code}</text>
  </svg>`;
}

function buildCartResponse(sessionId: string, notices: CartNotice[] = []): CartResponse {
  const rawItems = state.cartBySession[sessionId] || [];
  const nextRaw: typeof rawItems = [];
  const computedNotices: CartNotice[] = [...notices];
  const items: CartItem[] = [];

  for (const entry of rawItems) {
    const menu = state.menuItems.find((m) => m.id === entry.menuItemId);
    if (!menu || !menu.available) {
      computedNotices.push({
        code: "ITEM_REMOVED_UNAVAILABLE",
        itemName: menu?.name || "Item",
        message: `${menu?.name || "An item"} is no longer available. We removed it from your cart.`
      });
      continue;
    }
    if (menu.pricePaise !== entry.snapshotPricePaise) {
      computedNotices.push({
        code: "PRICE_CHANGED",
        itemName: menu.name,
        message: "Prices were updated. Please review your cart."
      });
      entry.snapshotPricePaise = menu.pricePaise;
    }
    nextRaw.push(entry);
    const quantity = Math.min(20, Math.max(1, entry.quantity));
    items.push({
      menuItemId: menu.id,
      name: menu.name,
      unitPricePaise: menu.pricePaise,
      quantity,
      notes: entry.notes,
      available: menu.available,
      lineTotalPaise: menu.pricePaise * quantity
    });
  }

  state.cartBySession[sessionId] = nextRaw;
  const totalPaise = items.reduce((sum, i) => sum + i.lineTotalPaise, 0);

  return {
    sessionId,
    items,
    totalPaise,
    currency: "INR",
    notices: computedNotices
  };
}

function ensureActiveSession(traceId: string): CustomerSession {
  if (state.session.state !== "ACTIVE") {
    throw new MockApiError({
      status: 401,
      code: state.session.state === "EXPIRED" ? "SESSION_EXPIRED" : "SESSION_NOT_ACTIVE",
      message: "Your session has ended. Scan the QR code to start again.",
      traceId
    });
  }
  return state.session;
}

export async function handleMockRequest<T>(
  path: string,
  options: RequestInit & { traceId: string }
): Promise<T> {
  const method = (options.method || "GET").toUpperCase();
  const url = new URL(path, "http://localhost");
  const pathname = url.pathname;
  const traceId = options.traceId;
  const body = options.body ? JSON.parse(String(options.body)) : null;

  const reqHeaders = new Headers(options.headers);
  try {
    const sprint4Result = await handleSprint4MockRequest<T>(
      pathname,
      url,
      method,
      body,
      reqHeaders,
      traceId,
      () => state.menuItems
    );
    if (sprint4Result.handled) {
      return sprint4Result.data as T;
    }
  } catch (err) {
    if (err instanceof Sprint4MockError) {
      throw new MockApiError(err.errorData);
    }
    throw err;
  }

  const sprint3Result = await handleSprint3MockRequest<T>(
    pathname,
    url,
    method,
    body,
    reqHeaders,
    traceId
  );
  if (sprint3Result.handled) {
    return sprint3Result.data;
  }

  // --- CUSTOMER SESSION ---
  if (pathname === "/api/v1/customer/session" && method === "GET") {
    return { ...state.session } as T;
  }

  if (pathname === "/api/v1/customer/session/end" && method === "POST") {
    const reason: SessionEndReason = body?.reason || "MANUAL";
    if (state.session.state === "ACTIVE" || state.session.state === "PENDING_STAFF_CONFIRMATION") {
      state.session = {
        ...state.session,
        state: reason === "IDLE" ? "EXPIRED" : reason === "REJECTED" ? "REVOKED" : "ENDED_MANUAL"
      };
      delete state.cartBySession[state.session.sessionId];
    }
    return { status: state.session.state, ended: true } as T;
  }

  // --- CUSTOMER MENU ---
  if (pathname === "/api/v1/customer/menu" && method === "GET") {
    ensureActiveSession(traceId);
    const venueItems = state.menuItems
      .filter((m) => m.venueId === state.session.venueId)
      .sort((a, b) => a.sortOrder - b.sortOrder);
    const categories = Array.from(new Set(venueItems.map((m) => m.category)));
    const resp: MenuResponse = {
      venueName: state.session.venueName,
      resourceName: state.session.resourceName,
      categories,
      items: venueItems,
      suggestedItems: [] // Reserved slot for Sprint 4
    };
    return resp as T;
  }

  // --- CUSTOMER CART ---
  if (pathname === "/api/v1/customer/cart" && method === "GET") {
    const sess = ensureActiveSession(traceId);
    return buildCartResponse(sess.sessionId) as T;
  }

  if (pathname === "/api/v1/customer/cart/items" && method === "POST") {
    const sess = ensureActiveSession(traceId);
    const menu = state.menuItems.find((m) => m.id === body.menuItemId);
    if (!menu || !menu.available) {
      throw new MockApiError({
        status: 409,
        code: "ITEM_UNAVAILABLE",
        message: `${menu?.name || "This item"} is no longer available.`,
        traceId
      });
    }
    const qty = Math.min(20, Math.max(1, Number(body.quantity || 1)));
    const existingList = state.cartBySession[sess.sessionId] || [];
    const existing = existingList.find((i) => i.menuItemId === menu.id);
    if (existing) {
      existing.quantity = Math.min(20, existing.quantity + qty);
      if (typeof body.notes === "string") existing.notes = body.notes.slice(0, 200);
    } else {
      existingList.push({
        menuItemId: menu.id,
        quantity: qty,
        notes: typeof body.notes === "string" ? body.notes.slice(0, 200) : "",
        snapshotPricePaise: menu.pricePaise
      });
    }
    state.cartBySession[sess.sessionId] = existingList;
    return buildCartResponse(sess.sessionId) as T;
  }

  const cartItemMatch = pathname.match(/^\/api\/v1\/customer\/cart\/items\/([^/]+)$/);
  if (cartItemMatch && method === "PATCH") {
    const sess = ensureActiveSession(traceId);
    const itemId = decodeURIComponent(cartItemMatch[1]);
    const list = state.cartBySession[sess.sessionId] || [];
    const entry = list.find((i) => i.menuItemId === itemId);
    if (!entry) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Cart item not found.", traceId });
    }
    if (body.quantity !== undefined) {
      const q = Number(body.quantity);
      if (!Number.isInteger(q) || q < 1 || q > 20) {
        throw new MockApiError({
          status: 400,
          code: "VALIDATION_ERROR",
          message: "Quantity must be between 1 and 20.",
          traceId
        });
      }
      entry.quantity = q;
    }
    if (body.notes !== undefined) {
      entry.notes = String(body.notes).slice(0, 200);
    }
    return buildCartResponse(sess.sessionId) as T;
  }

  if (cartItemMatch && method === "DELETE") {
    const sess = ensureActiveSession(traceId);
    const itemId = decodeURIComponent(cartItemMatch[1]);
    const list = state.cartBySession[sess.sessionId] || [];
    state.cartBySession[sess.sessionId] = list.filter((i) => i.menuItemId !== itemId);
    return buildCartResponse(sess.sessionId) as T;
  }

  // --- CUSTOMER ORDERS ---
  if (pathname === "/api/v1/customer/orders" && method === "GET") {
    const sess = ensureActiveSession(traceId);
    return (state.ordersBySession[sess.sessionId] || []) as T;
  }

  if (pathname === "/api/v1/customer/orders" && method === "POST") {
    const sess = ensureActiveSession(traceId);
    const headers = new Headers(options.headers);
    const idempotencyKey = headers.get("Idempotency-Key");
    if (!idempotencyKey) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Idempotency-Key header is required.",
        traceId
      });
    }

    const compositeKey = `${sess.sessionId}:${idempotencyKey}`;
    if (state.idempotencyMap[compositeKey]) {
      return state.idempotencyMap[compositeKey] as T;
    }

    const reqItems: Array<{ menuItemId: string; quantity: number; notes?: string; expectedPricePaise?: number }> =
      Array.isArray(body?.items) ? body.items : [];
    if (reqItems.length === 0) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Your cart is empty.",
        traceId
      });
    }

    let priceChanged = false;
    const snapshots = [];

    for (const reqItem of reqItems) {
      const menu = state.menuItems.find((m) => m.id === reqItem.menuItemId);
      if (!menu || !menu.available) {
        // Remove unavailable item from server cart
        const list = state.cartBySession[sess.sessionId] || [];
        state.cartBySession[sess.sessionId] = list.filter((i) => i.menuItemId !== reqItem.menuItemId);
        throw new MockApiError({
          status: 409,
          code: "ITEM_UNAVAILABLE",
          message: `${menu?.name || "Item"} is no longer available. We removed it from your cart.`,
          traceId
        });
      }
      if (
        typeof reqItem.expectedPricePaise === "number" &&
        reqItem.expectedPricePaise !== menu.pricePaise
      ) {
        priceChanged = true;
      }
      const qty = Math.min(20, Math.max(1, Number(reqItem.quantity || 1)));
      snapshots.push({
        id: generateUuid(),
        menuItemId: menu.id,
        nameSnapshot: menu.name,
        unitPricePaise: menu.pricePaise,
        quantity: qty,
        notes: reqItem.notes ? String(reqItem.notes).slice(0, 200) : undefined
      });
    }

    if (priceChanged) {
      // Sync cart snapshot prices so subsequent submit uses updated prices
      const list = state.cartBySession[sess.sessionId] || [];
      for (const entry of list) {
        const m = state.menuItems.find((item) => item.id === entry.menuItemId);
        if (m) entry.snapshotPricePaise = m.pricePaise;
      }
      throw new MockApiError({
        status: 409,
        code: "PRICE_CHANGED",
        message: "Prices were updated. Please review your cart.",
        traceId
      });
    }

    state.orderCounter += 1;
    const totalPaise = snapshots.reduce((sum, i) => sum + i.unitPricePaise * i.quantity, 0);
    const order: CustomerOrder = {
      orderId: generateUuid(),
      orderNumber: `ORD-${state.orderCounter}`,
      status: "PLACED",
      totalPaise,
      currency: "INR",
      placedAt: new Date().toISOString(),
      items: snapshots
    };

    state.idempotencyMap[compositeKey] = order;
    state.ordersBySession[sess.sessionId] = [order, ...(state.ordersBySession[sess.sessionId] || [])];
    state.cartBySession[sess.sessionId] = [];
    return order as T;
  }

  // --- STAFF PENDING ACTIVATIONS ---
  if (pathname === "/api/v1/staff/sessions/pending" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    const list = state.pendingActivations.filter((p) => !venueId || p.venueId === venueId);
    return list as T;
  }

  const confirmMatch = pathname.match(/^\/api\/v1\/staff\/sessions\/([^/]+)\/confirm$/);
  if (confirmMatch && method === "POST") {
    const sessionId = decodeURIComponent(confirmMatch[1]);
    const item = state.pendingActivations.find((p) => p.sessionId === sessionId);
    if (!item) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Pending request not found.", traceId });
    }
    if (item.status !== "REQUESTED") {
      throw new MockApiError({
        status: 409,
        code: "INVALID_TRANSITION",
        message: item.status === "EXPIRED" ? "Expired" : "Already handled",
        traceId
      });
    }
    item.status = "ALREADY_HANDLED";
    item.handledReason = "Already handled";
    item.version += 1;
    const res = state.resources.find((r) => r.id === item.resourceId);
    if (res && res.status === "AVAILABLE") res.status = "OCCUPIED";
    return item as T;
  }

  const rejectMatch = pathname.match(/^\/api\/v1\/staff\/sessions\/([^/]+)\/reject$/);
  if (rejectMatch && method === "POST") {
    const sessionId = decodeURIComponent(rejectMatch[1]);
    const item = state.pendingActivations.find((p) => p.sessionId === sessionId);
    if (!item) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Pending request not found.", traceId });
    }
    if (item.status !== "REQUESTED") {
      throw new MockApiError({
        status: 409,
        code: "INVALID_TRANSITION",
        message: item.status === "EXPIRED" ? "Expired" : "Already handled",
        traceId
      });
    }
    const reason: RejectReason = body?.reason || "OTHER";
    item.status = "ALREADY_HANDLED";
    item.handledReason = `Rejected (${reason.toLowerCase().replace("_", " ")})`;
    item.version += 1;
    return item as T;
  }

  // --- STAFF VENUES & TABLES ---
  if (pathname === "/api/v1/staff/venues" && method === "GET") {
    return state.venues as T;
  }

  if (pathname === "/api/v1/staff/resources" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    return state.resources.filter((r) => !venueId || r.locationId === venueId) as T;
  }

  const resStatusMatch = pathname.match(/^\/api\/v1\/staff\/resources\/([^/]+)\/status$/);
  if (resStatusMatch && method === "PATCH") {
    const resId = decodeURIComponent(resStatusMatch[1]);
    const res = state.resources.find((r) => r.id === resId);
    if (!res) throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Table not found.", traceId });
    res.status = body.status as ResourceStatus;
    return res as T;
  }

  const qrIssueMatch = pathname.match(/^\/api\/v1\/staff\/resources\/([^/]+)\/qr$/);
  if (qrIssueMatch && method === "POST") {
    const resId = decodeURIComponent(qrIssueMatch[1]);
    const res = state.resources.find((r) => r.id === resId);
    if (!res) throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Table not found.", traceId });
    if (res.qrStatus === "ACTIVE") {
      throw new MockApiError({
        status: 409,
        code: "ACTIVE_QR_EXISTS",
        message: "An active QR already exists for this table. Use Re-issue instead.",
        traceId
      });
    }
    const nextVersion = (state.qrVersions[resId] || 0) + 1;
    state.qrVersions[resId] = nextVersion;
    res.qrStatus = "ACTIVE";
    res.qrVersion = nextVersion;
    res.qrIssuedAt = new Date().toISOString();

    const venue = state.venues.find((v) => v.id === res.locationId);
    const svg = generateQrSvg(res.code);
    state.qrSheets[resId] = {
      resourceId: resId,
      presignedUrl: `blob:mock-qr-sheet/${resId}-v${nextVersion}`,
      expiresAt: new Date(Date.now() + 15 * 60_000).toISOString(),
      format: "PDF",
      venueName: venue?.name || "Café Aroma",
      tableName: res.displayName,
      qrSvg: svg
    };

    const result: QrIssueResult = {
      resourceId: resId,
      qrVersion: nextVersion,
      qrUrl: `https://venue-nexus.local/t/${generateUuid().replace(/-/g, "")}`,
      svg,
      issuedAt: res.qrIssuedAt
    };
    return result as T;
  }

  const qrReissueMatch = pathname.match(/^\/api\/v1\/staff\/resources\/([^/]+)\/qr\/reissue$/);
  if (qrReissueMatch && method === "POST") {
    const resId = decodeURIComponent(qrReissueMatch[1]);
    const res = state.resources.find((r) => r.id === resId);
    if (!res) throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Table not found.", traceId });
    const nextVersion = (state.qrVersions[resId] || 0) + 1;
    state.qrVersions[resId] = nextVersion;
    res.qrStatus = "ACTIVE";
    res.qrVersion = nextVersion;
    res.qrIssuedAt = new Date().toISOString();

    const venue = state.venues.find((v) => v.id === res.locationId);
    const svg = generateQrSvg(res.code);
    state.qrSheets[resId] = {
      resourceId: resId,
      presignedUrl: `blob:mock-qr-sheet/${resId}-v${nextVersion}`,
      expiresAt: new Date(Date.now() + 15 * 60_000).toISOString(),
      format: "PDF",
      venueName: venue?.name || "Café Aroma",
      tableName: res.displayName,
      qrSvg: svg
    };

    const result: QrIssueResult = {
      resourceId: resId,
      qrVersion: nextVersion,
      qrUrl: `https://venue-nexus.local/t/${generateUuid().replace(/-/g, "")}`,
      svg,
      issuedAt: res.qrIssuedAt
    };
    return result as T;
  }

  const qrRevokeMatch = pathname.match(/^\/api\/v1\/staff\/resources\/([^/]+)\/qr\/revoke$/);
  if (qrRevokeMatch && method === "POST") {
    const resId = decodeURIComponent(qrRevokeMatch[1]);
    const res = state.resources.find((r) => r.id === resId);
    if (!res) throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Table not found.", traceId });
    res.qrStatus = "REVOKED";
    delete state.qrSheets[resId];
    if (state.session.resourceId === resId && state.session.state === "ACTIVE") {
      state.session = { ...state.session, state: "REVOKED" };
      delete state.cartBySession[state.session.sessionId];
    }
    return { ...res } as T;
  }

  const qrSheetMatch = pathname.match(/^\/api\/v1\/staff\/resources\/([^/]+)\/qr-sheet$/);
  if (qrSheetMatch && method === "GET") {
    const resId = decodeURIComponent(qrSheetMatch[1]);
    const res = state.resources.find((r) => r.id === resId);
    if (!res) throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Table not found.", traceId });
    if (res.qrStatus !== "ACTIVE") {
      throw new MockApiError({
        status: 409,
        code: "QR_NOT_ACTIVE",
        message: "Print sheet is not available because no active QR exists for this table.",
        traceId
      });
    }
    const venue = state.venues.find((v) => v.id === res.locationId);
    const sheet = state.qrSheets[resId] || {
      resourceId: resId,
      presignedUrl: `blob:mock-qr-sheet/${resId}-v${res.qrVersion || 1}`,
      expiresAt: new Date(Date.now() + 15 * 60_000).toISOString(),
      format: "PDF" as const,
      venueName: venue?.name || "Café Aroma",
      tableName: res.displayName,
      qrSvg: generateQrSvg(res.code)
    };
    return sheet as T;
  }

  // --- STAFF CATALOGUE MANAGEMENT ---
  if (pathname === "/api/v1/staff/menu-items" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    const items = state.menuItems
      .filter((m) => !venueId || m.venueId === venueId)
      .sort((a, b) => a.sortOrder - b.sortOrder);
    return items as T;
  }

  if (pathname === "/api/v1/staff/menu-items" && method === "POST") {
    if (!body?.name?.trim()) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Item name is required.",
        traceId,
        details: [{ field: "name", issue: "Item name is required." }]
      });
    }
    const newItem: MenuItem = {
      id: `menu-${generateUuid().slice(0, 8)}`,
      venueId: body.venueId || "venue-1",
      name: body.name.trim(),
      description: String(body.description || "").trim(),
      pricePaise: Number(body.pricePaise),
      category: body.category.trim(),
      department: body.department.trim(),
      dietaryTags: Array.isArray(body.dietaryTags) ? body.dietaryTags : [],
      available: Boolean(body.available),
      sortOrder: Number(body.sortOrder || 0)
    };
    state.menuItems.push(newItem);
    return newItem as T;
  }

  const menuItemMatch = pathname.match(/^\/api\/v1\/staff\/menu-items\/([^/]+)$/);
  if (menuItemMatch && method === "PUT") {
    const id = decodeURIComponent(menuItemMatch[1]);
    const idx = state.menuItems.findIndex((m) => m.id === id);
    if (idx === -1) throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Menu item not found.", traceId });
    const updated: MenuItem = {
      ...state.menuItems[idx],
      name: body.name.trim(),
      description: String(body.description || "").trim(),
      pricePaise: Number(body.pricePaise),
      category: body.category.trim(),
      department: body.department.trim(),
      dietaryTags: Array.isArray(body.dietaryTags) ? body.dietaryTags : [],
      available: Boolean(body.available),
      sortOrder: Number(body.sortOrder || 0)
    };
    state.menuItems[idx] = updated;
    return updated as T;
  }

  const menuAvailMatch = pathname.match(/^\/api\/v1\/staff\/menu-items\/([^/]+)\/availability$/);
  if (menuAvailMatch && method === "PATCH") {
    const id = decodeURIComponent(menuAvailMatch[1]);
    const item = state.menuItems.find((m) => m.id === id);
    if (!item) throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Menu item not found.", traceId });
    item.available = Boolean(body.available);
    return { ...item } as T;
  }

  throw new MockApiError({
    status: 404,
    code: "NOT_FOUND",
    message: "Requested resource was not found.",
    traceId
  });
}
