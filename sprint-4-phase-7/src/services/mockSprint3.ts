import type {
  AiFlagKey,
  AttentionItem,
  DepartmentQueueResponse,
  DepartmentQueueTicket,
  LiveOpsMetrics,
  LocationAiFlags,
  LocationSettings,
  OfflineSettlementMethod,
  OpenBillSession,
  OpsAttentionResponse,
  OrderStatus,
  RecentlyCancelledOrder,
  ReconciliationRunSummary,
  RecoveryAuditEntry,
  StaffMemberSummary,
  StaffNotification,
  StaffOrderDetail,
  StaffOrderSummary,
  StaffPaymentDetail,
  StaffRefundDetail,
  StaffRefundSummary,
  StaffUser,
  StockLevelEntry,
  TicketStatus
} from "../types/domain";
import { generateUuid } from "../utils/format";
import { MockApiError } from "./mockBackend";

interface Sprint3MockState {
  currentUser: StaffUser;
  orders: StaffOrderDetail[];
  handledOrders: Record<string, "ALREADY_HANDLED" | "CANCELLED_BY_CUSTOMER">;
  tickets: DepartmentQueueTicket[];
  recentlyCancelled: RecentlyCancelledOrder[];
  assignedDepartments: string[];
  allDepartments: string[];
  aiRoutingEnabled: boolean;
  payments: StaffPaymentDetail[];
  refunds: StaffRefundDetail[];
  locationSettings: Record<string, LocationSettings>;
  openSessions: OpenBillSession[];
  notifications: StaffNotification[];
  refundIdempotency: Record<string, StaffRefundSummary>;
  lastReconciliation: ReconciliationRunSummary | null;
  recoveryHistory: RecoveryAuditEntry[];
  staffMembers: StaffMemberSummary[];
  aiFlags: Record<string, LocationAiFlags>;
  stockLevels: Record<string, number | null>;
}

function createInitialSprint3State(): Sprint3MockState {
  const now = Date.now();
  const minsAgo = (m: number) => new Date(now - m * 60_000).toISOString();

  const orders: StaffOrderDetail[] = [
    {
      orderId: "ord-s3-1",
      orderNumber: "A-0101",
      sessionId: "sess-open-1",
      venueId: "venue-1",
      resource: "Table 7",
      status: "PLACED",
      totalPaise: 48000,
      currency: "INR",
      placedAt: minsAgo(2),
      version: 1,
      items: [
        { id: "oi-1", name: "Masala Dosa", quantity: 2, notes: "less spicy", department: "KITCHEN", unitPricePaise: 18000 },
        { id: "oi-2", name: "Filter Coffee", quantity: 2, department: "BAR", unitPricePaise: 6000 }
      ],
      tickets: [],
      history: [
        { from: null, to: "PLACED", actorType: "CUSTOMER", actorName: "Guest", reason: null, at: minsAgo(2) }
      ],
      payment: { status: "UNPAID", paymentId: null, amountPaise: 48000 },
      aiSuggestion: {
        id: "ais-1",
        priority: "high",
        reason: "4 items across 2 stations",
        suggestedDepartments: ["KITCHEN", "BAR"],
        accepted: null
      }
    },
    {
      orderId: "ord-s3-2",
      orderNumber: "A-0102",
      sessionId: "sess-open-2",
      venueId: "venue-1",
      resource: "Table 8",
      status: "PLACED",
      totalPaise: 36000,
      currency: "INR",
      placedAt: minsAgo(4),
      version: 1,
      items: [
        { id: "oi-3", name: "Paneer Tikka", quantity: 1, notes: "extra mint chutney", department: "KITCHEN", unitPricePaise: 36000 }
      ],
      tickets: [],
      history: [
        { from: null, to: "PLACED", actorType: "CUSTOMER", actorName: "Guest", reason: null, at: minsAgo(4) }
      ],
      payment: { status: "UNPAID", paymentId: null, amountPaise: 36000 },
      aiSuggestion: null
    },
    {
      orderId: "ord-s3-3",
      orderNumber: "A-0103",
      sessionId: "sess-open-3",
      venueId: "venue-1",
      resource: "Table 9",
      status: "READY",
      totalPaise: 12000,
      currency: "INR",
      placedAt: minsAgo(14),
      version: 3,
      items: [
        { id: "oi-4", name: "Filter Coffee", quantity: 2, department: "KITCHEN", unitPricePaise: 6000 }
      ],
      tickets: [
        { ticketId: "tkt-4", department: "KITCHEN", status: "READY", updatedAt: minsAgo(1) }
      ],
      history: [
        { from: null, to: "PLACED", actorType: "CUSTOMER", actorName: "Guest", reason: null, at: minsAgo(14) },
        { from: "PLACED", to: "ACCEPTED", actorType: "STAFF", actorName: "Yuvan Nandan", reason: null, at: minsAgo(12) },
        { from: "ACCEPTED", to: "PREPARING", actorType: "SYSTEM", actorName: "System", reason: "Ticket started", at: minsAgo(10) },
        { from: "PREPARING", to: "READY", actorType: "SYSTEM", actorName: "System", reason: "All tickets ready", at: minsAgo(1) }
      ],
      payment: { status: "UNPAID", paymentId: null, amountPaise: 12000 },
      aiSuggestion: null
    },
    {
      orderId: "ord-s3-4",
      orderNumber: "A-0104",
      sessionId: "sess-paid-5",
      venueId: "venue-1",
      resource: "Table 5",
      status: "PREPARING",
      totalPaise: 64000,
      currency: "INR",
      placedAt: minsAgo(9),
      version: 2,
      items: [
        { id: "oi-5", name: "Veg Biryani", quantity: 2, notes: "extra raita", department: "KITCHEN", unitPricePaise: 32000 }
      ],
      tickets: [
        { ticketId: "tkt-3", department: "KITCHEN", status: "PREPARING", updatedAt: minsAgo(5) }
      ],
      history: [
        { from: null, to: "PLACED", actorType: "CUSTOMER", actorName: "Guest", reason: null, at: minsAgo(9) },
        { from: "PLACED", to: "ACCEPTED", actorType: "STAFF", actorName: "Yuvan Nandan", reason: null, at: minsAgo(7) },
        { from: "ACCEPTED", to: "PREPARING", actorType: "SYSTEM", actorName: "System", reason: "Ticket started", at: minsAgo(5) }
      ],
      payment: { status: "PAID", paymentId: "pay-1", amountPaise: 64000 },
      aiSuggestion: null
    },
    {
      orderId: "ord-s3-5",
      orderNumber: "A-0105",
      sessionId: "sess-open-5",
      venueId: "venue-1",
      resource: "Table 10",
      status: "CANCELLED",
      totalPaise: 24000,
      currency: "INR",
      placedAt: minsAgo(6),
      version: 2,
      items: [
        { id: "oi-6", name: "Cold Coffee", quantity: 2, department: "BAR", unitPricePaise: 12000 }
      ],
      tickets: [],
      history: [
        { from: null, to: "PLACED", actorType: "CUSTOMER", actorName: "Guest", reason: null, at: minsAgo(6) },
        { from: "PLACED", to: "CANCELLED", actorType: "CUSTOMER", actorName: "Guest", reason: "Cancelled by customer", at: minsAgo(3) }
      ],
      payment: { status: "UNPAID", paymentId: null, amountPaise: 24000 },
      aiSuggestion: null
    },
    {
      orderId: "ord-s3-6",
      orderNumber: "A-0106",
      sessionId: "sess-open-6",
      venueId: "venue-1",
      resource: "Table 2",
      status: "ACCEPTED",
      totalPaise: 28000,
      currency: "INR",
      placedAt: minsAgo(5),
      version: 2,
      items: [
        { id: "oi-7", name: "Gulab Jamun", quantity: 2, department: "DESSERT", unitPricePaise: 14000 }
      ],
      tickets: [
        { ticketId: "tkt-6", department: "DESSERT", status: "NEW", updatedAt: minsAgo(4) }
      ],
      history: [
        { from: null, to: "PLACED", actorType: "CUSTOMER", actorName: "Guest", reason: null, at: minsAgo(5) },
        { from: "PLACED", to: "ACCEPTED", actorType: "STAFF", actorName: "Asha Rao", reason: null, at: minsAgo(4) }
      ],
      payment: { status: "UNPAID", paymentId: null, amountPaise: 28000 },
      aiSuggestion: null
    }
  ];

  const tickets: DepartmentQueueTicket[] = [
    {
      ticketId: "tkt-1",
      orderId: "ord-s3-7",
      orderNumber: "A-0100",
      department: "KITCHEN",
      status: "NEW",
      resourceName: "Table 4",
      createdAt: minsAgo(18),
      statusChangedAt: minsAgo(18),
      ageMinutes: 18,
      late: true,
      version: 1,
      items: [
        { name: "Masala Dosa", quantity: 2, notes: "less spicy" },
        { name: "Idli Sambar", quantity: 2 }
      ],
      aiSuggestion: {
        id: "ais-tkt-1",
        priority: "high",
        reason: "high priority — 4 items",
        accepted: null
      }
    },
    {
      ticketId: "tkt-2",
      orderId: "ord-s3-8",
      orderNumber: "A-0107",
      department: "KITCHEN",
      status: "NEW",
      resourceName: "Table 6",
      createdAt: minsAgo(3),
      statusChangedAt: minsAgo(3),
      ageMinutes: 3,
      late: false,
      version: 1,
      items: [{ name: "Paneer Tikka", quantity: 1, notes: "no onion" }],
      aiSuggestion: {
        id: "ais-tkt-2",
        priority: "normal",
        reason: "normal",
        accepted: null
      }
    },
    {
      ticketId: "tkt-3",
      orderId: "ord-s3-4",
      orderNumber: "A-0104",
      department: "KITCHEN",
      status: "PREPARING",
      resourceName: "Table 5",
      createdAt: minsAgo(9),
      statusChangedAt: minsAgo(5),
      ageMinutes: 9,
      late: false,
      version: 2,
      items: [{ name: "Veg Biryani", quantity: 2, notes: "extra raita" }]
    },
    {
      ticketId: "tkt-4",
      orderId: "ord-s3-3",
      orderNumber: "A-0103",
      department: "KITCHEN",
      status: "READY",
      resourceName: "Table 9",
      createdAt: minsAgo(14),
      statusChangedAt: minsAgo(1),
      ageMinutes: 14,
      late: false,
      version: 3,
      items: [{ name: "Filter Coffee", quantity: 2 }]
    },
    {
      ticketId: "tkt-5",
      orderId: "ord-s3-9",
      orderNumber: "A-0108",
      department: "BAR",
      status: "NEW",
      resourceName: "Table 1",
      createdAt: minsAgo(2),
      statusChangedAt: minsAgo(2),
      ageMinutes: 2,
      late: false,
      version: 1,
      items: [{ name: "Fresh Lime Soda", quantity: 2, notes: "sweet & salted" }]
    },
    {
      ticketId: "tkt-6",
      orderId: "ord-s3-6",
      orderNumber: "A-0106",
      department: "DESSERT",
      status: "NEW",
      resourceName: "Table 2",
      createdAt: minsAgo(4),
      statusChangedAt: minsAgo(4),
      ageMinutes: 4,
      late: false,
      version: 1,
      items: [{ name: "Gulab Jamun", quantity: 2 }]
    }
  ];

  const refunds: StaffRefundDetail[] = [
    {
      refundId: "rfd-1",
      paymentId: "pay-1",
      venueId: "venue-1",
      resourceName: "Table 5",
      amountPaise: 20000,
      currency: "INR",
      reason: "Wrong item",
      status: "REQUESTED",
      requestedBy: "staff-other",
      requestedByName: "Asha Rao",
      requestedAt: minsAgo(20),
      paymentAmountPaise: 64000,
      paymentMethod: "UPI",
      timeline: [
        { status: "REQUESTED", at: minsAgo(20), actorName: "Asha Rao", note: "Wrong item" }
      ]
    },
    {
      refundId: "rfd-2",
      paymentId: "pay-4",
      venueId: "venue-1",
      resourceName: "Table 6",
      amountPaise: 15000,
      currency: "INR",
      reason: "Quality",
      status: "REQUESTED",
      requestedBy: "staff-1",
      requestedByName: "Yuvan Nandan",
      requestedAt: minsAgo(15),
      paymentAmountPaise: 95000,
      paymentMethod: "CARD",
      timeline: [
        { status: "REQUESTED", at: minsAgo(15), actorName: "Yuvan Nandan", note: "Quality" }
      ]
    },
    {
      refundId: "rfd-3",
      paymentId: "pay-4",
      venueId: "venue-1",
      resourceName: "Table 6",
      amountPaise: 20000,
      currency: "INR",
      reason: "Duplicate payment",
      status: "COMPLETED",
      requestedBy: "staff-other",
      requestedByName: "Asha Rao",
      decidedBy: "staff-1",
      decidedByName: "Yuvan Nandan",
      decisionNote: "Verified duplicate charge",
      requestedAt: minsAgo(180),
      decidedAt: minsAgo(170),
      completedAt: minsAgo(168),
      receiptId: "rcp-rfd-3",
      receiptNo: "R-IND01-20261217-R001",
      paymentAmountPaise: 95000,
      paymentMethod: "CARD",
      receiptUrl: "#receipt-rcp-rfd-3",
      timeline: [
        { status: "REQUESTED", at: minsAgo(180), actorName: "Asha Rao", note: "Duplicate payment" },
        { status: "APPROVED", at: minsAgo(170), actorName: "Yuvan Nandan", note: "Verified duplicate charge" },
        { status: "PROCESSING", at: minsAgo(169) },
        { status: "COMPLETED", at: minsAgo(168) }
      ]
    }
  ];

  const payments: StaffPaymentDetail[] = [
    {
      paymentId: "pay-1",
      sessionId: "sess-paid-5",
      venueId: "venue-1",
      resourceName: "Table 5",
      provider: "RAZORPAY",
      method: "UPI",
      amountPaise: 64000,
      refundedPaise: 0,
      currency: "INR",
      status: "PAID",
      needsReview: false,
      createdAt: minsAgo(25),
      paidAt: minsAgo(24),
      statusChangedAt: minsAgo(24),
      olderThan10Min: false,
      receiptId: "rcp-pay-1",
      receiptNo: "R-IND01-20261217-0001",
      maskedReference: "pay_••••8Kj1",
      orderLinks: [{ orderId: "ord-s3-4", orderNumber: "A-0104", amountPaise: 64000 }],
      receipts: [
        {
          receiptId: "rcp-pay-1",
          receiptNo: "R-IND01-20261217-0001",
          kind: "PAYMENT",
          issuedAt: minsAgo(24),
          downloadUrl: "#receipt-rcp-pay-1",
          expiresInSeconds: 900
        }
      ],
      refunds: [refunds[0]],
      timeline: [
        { status: "CREATED", at: minsAgo(25) },
        { status: "PROCESSING", at: minsAgo(25) },
        { status: "PAID", at: minsAgo(24) }
      ]
    },
    {
      paymentId: "pay-2",
      sessionId: "sess-proc-3",
      venueId: "venue-1",
      resourceName: "Table 3",
      provider: "RAZORPAY",
      method: "CARD",
      amountPaise: 48000,
      refundedPaise: 0,
      currency: "INR",
      status: "PROCESSING",
      needsReview: true,
      reviewNote: "Payment processing longer than 10 minutes",
      createdAt: minsAgo(16),
      paidAt: null,
      statusChangedAt: minsAgo(15),
      olderThan10Min: true,
      receiptId: null,
      receiptNo: null,
      maskedReference: "order_••••3Mn9",
      orderLinks: [{ orderId: "ord-s3-90", orderNumber: "A-0098", amountPaise: 48000 }],
      receipts: [],
      refunds: [],
      timeline: [
        { status: "CREATED", at: minsAgo(16) },
        { status: "PROCESSING", at: minsAgo(15) }
      ]
    },
    {
      paymentId: "pay-3",
      sessionId: "sess-fail-11",
      venueId: "venue-1",
      resourceName: "Table 11",
      provider: "RAZORPAY",
      method: "UPI",
      amountPaise: 32000,
      refundedPaise: 0,
      currency: "INR",
      status: "FAILED",
      needsReview: false,
      createdAt: minsAgo(22),
      paidAt: null,
      statusChangedAt: minsAgo(19),
      olderThan10Min: true,
      receiptId: null,
      receiptNo: null,
      maskedReference: "pay_••••1Qp4",
      orderLinks: [{ orderId: "ord-s3-91", orderNumber: "A-0097", amountPaise: 32000 }],
      receipts: [],
      refunds: [],
      timeline: [
        { status: "CREATED", at: minsAgo(22) },
        { status: "PROCESSING", at: minsAgo(21) },
        { status: "FAILED", at: minsAgo(19), note: "DECLINED" }
      ]
    },
    {
      paymentId: "pay-4",
      sessionId: "sess-paid-6",
      venueId: "venue-1",
      resourceName: "Table 6",
      provider: "RAZORPAY",
      method: "CARD",
      amountPaise: 95000,
      refundedPaise: 20000,
      currency: "INR",
      status: "PAID",
      needsReview: false,
      createdAt: minsAgo(210),
      paidAt: minsAgo(205),
      statusChangedAt: minsAgo(205),
      olderThan10Min: false,
      receiptId: "rcp-pay-4",
      receiptNo: "R-IND01-20261217-0002",
      maskedReference: "pay_••••5Wz7",
      orderLinks: [{ orderId: "ord-s3-92", orderNumber: "A-0095", amountPaise: 95000 }],
      receipts: [
        {
          receiptId: "rcp-pay-4",
          receiptNo: "R-IND01-20261217-0002",
          kind: "PAYMENT",
          issuedAt: minsAgo(205),
          downloadUrl: "#receipt-rcp-pay-4",
          expiresInSeconds: 900
        }
      ],
      refunds: [refunds[1], refunds[2]],
      timeline: [
        { status: "CREATED", at: minsAgo(210) },
        { status: "PROCESSING", at: minsAgo(208) },
        { status: "PAID", at: minsAgo(205) }
      ]
    }
  ];

  return {
    currentUser: {
      id: "staff-1",
      name: "Yuvan Nandan",
      email: "yuvan@venuenexus.app",
      roles: ["TENANT_ADMIN", "VENUE_MANAGER", "SUPERVISOR", "STAFF"],
      venueIds: ["venue-1", "venue-2"]
    },
    orders,
    handledOrders: {
      "ord-s3-5": "CANCELLED_BY_CUSTOMER",
      "ord-s3-6": "ALREADY_HANDLED"
    },
    tickets,
    recentlyCancelled: [
      {
        orderId: "ord-s3-99",
        orderNumber: "A-0099",
        resourceName: "Table 3",
        cancelledAt: minsAgo(3)
      }
    ],
    assignedDepartments: ["KITCHEN", "BAR", "DESSERT"],
    allDepartments: ["KITCHEN", "BAR", "DESSERT"],
    aiRoutingEnabled: true,
    payments,
    refunds,
    locationSettings: {
      "venue-1": {
        locationId: "venue-1",
        paymentMode: "PAY_ANY_TIME",
        offlineSettlementEnabled: true,
        refundWindowDays: 7,
        autoLogoutTrigger: "TRANSACTION_COMPLETE",
        orderCutoffRule: "UNTIL_ACCEPTED"
      },
      "venue-2": {
        locationId: "venue-2",
        paymentMode: "PAY_ANY_TIME",
        offlineSettlementEnabled: false,
        refundWindowDays: 7,
        autoLogoutTrigger: "TRANSACTION_COMPLETE",
        orderCutoffRule: "UNTIL_ACCEPTED"
      }
    },
    openSessions: [
      {
        sessionId: "sess-open-1",
        venueId: "venue-1",
        resourceName: "Table 7",
        outstandingPaise: 48000,
        paidPaise: 0,
        currency: "INR",
        hasProcessingPayment: false
      },
      {
        sessionId: "sess-open-2",
        venueId: "venue-1",
        resourceName: "Table 8",
        outstandingPaise: 36000,
        paidPaise: 0,
        currency: "INR",
        hasProcessingPayment: false
      }
    ],
    notifications: [
      {
        id: "notif-1",
        venueId: "venue-1",
        kind: "NEW_ORDER",
        refId: "ord-s3-1",
        text: "New order · Table 7",
        createdAt: minsAgo(2),
        read: false
      },
      {
        id: "notif-2",
        venueId: "venue-1",
        kind: "TICKET_READY",
        refId: "ord-s3-3",
        text: "Ready · Table 9 (Kitchen)",
        createdAt: minsAgo(1),
        read: false
      },
      {
        id: "notif-3",
        venueId: "venue-1",
        kind: "PAYMENT_FAILED",
        refId: "pay-3",
        text: "Payment failed · Table 11",
        createdAt: minsAgo(19),
        read: false
      },
      {
        id: "notif-4",
        venueId: "venue-1",
        kind: "REFUND_PENDING",
        refId: "rfd-1",
        text: "Refund waiting for approval · Table 5",
        createdAt: minsAgo(20),
        read: false
      }
    ],
    refundIdempotency: {},
    lastReconciliation: {
      id: "rec-1",
      runDate: new Date().toISOString().slice(0, 10),
      status: "MISMATCH",
      checkedCount: 4,
      mismatchCount: 1,
      startedAt: minsAgo(45),
      finishedAt: minsAgo(44),
      details: [
        {
          paymentId: "pay-2",
          resourceName: "Table 3",
          issue: "Local status PROCESSING differs from provider status"
        }
      ]
    },
    recoveryHistory: [
      {
        id: "rec-act-0",
        action: "RUN_RECONCILIATION",
        targetLabel: "Daily reconciliation",
        reason: "Scheduled 02:00 reconciliation check",
        actorName: "System",
        at: minsAgo(44)
      }
    ],
    staffMembers: [
      {
        id: "staff-1",
        name: "Yuvan Nandan",
        email: "yuvan@venuenexus.app",
        roles: ["TENANT_ADMIN", "VENUE_MANAGER", "SUPERVISOR", "STAFF"],
        departments: ["KITCHEN", "BAR", "DESSERT"]
      },
      {
        id: "staff-2",
        name: "Asha Rao",
        email: "asha@venuenexus.app",
        roles: ["STAFF"],
        departments: ["KITCHEN"]
      },
      {
        id: "staff-3",
        name: "Vikram Patel",
        email: "vikram@venuenexus.app",
        roles: ["STAFF"],
        departments: []
      }
    ],
    aiFlags: {
      "venue-1": {
        locationId: "venue-1",
        locationName: "Café Aroma — Indiranagar",
        flags: {
          "ai.routing": false,
          "ai.recommendations": false,
          "ai.chat": false,
          "ai.services_chat": false
        },
        changedBy: null,
        changedAt: null
      },
      "venue-2": {
        locationId: "venue-2",
        locationName: "Café Aroma — Koramangala",
        flags: {
          "ai.routing": false,
          "ai.recommendations": false,
          "ai.chat": false,
          "ai.services_chat": false
        },
        changedBy: null,
        changedAt: null
      }
    },
    stockLevels: {
      "menu-1": 15,
      "menu-2": 0
    }
  };
}

let s3State: Sprint3MockState = createInitialSprint3State();

export function resetSprint3MockState(): void {
  s3State = createInitialSprint3State();
}

export function getSprint3MockSnapshot(): Sprint3MockState {
  return s3State;
}

function toOrderSummary(o: StaffOrderDetail): StaffOrderSummary {
  return {
    orderId: o.orderId,
    orderNumber: o.orderNumber,
    sessionId: o.sessionId,
    venueId: o.venueId,
    resourceName: o.resource,
    status: o.status,
    paymentStatus: o.payment.status,
    totalPaise: o.totalPaise,
    currency: o.currency,
    placedAt: o.placedAt,
    updatedAt: o.history[o.history.length - 1]?.at || o.placedAt,
    version: o.version,
    handledState: s3State.handledOrders[o.orderId] || null,
    items: o.items,
    aiSuggestion: o.aiSuggestion
  };
}

export async function handleSprint3MockRequest<T>(
  pathname: string,
  url: URL,
  method: string,
  body: Record<string, any> | undefined,
  headers: Headers,
  traceId: string
): Promise<{ handled: true; data: T } | { handled: false }> {
  // --- STAFF USER PROFILE ---
  if (pathname === "/api/v1/staff/me" && method === "GET") {
    return { handled: true, data: { ...s3State.currentUser } as T };
  }

  // --- STAFF ORDERS ---
  if (pathname === "/api/v1/staff/orders" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const statusFilter = url.searchParams.get("status");
    const list = s3State.orders
      .filter((o) => o.venueId === venueId)
      .filter((o) => !statusFilter || o.status === statusFilter)
      .map(toOrderSummary);
    return { handled: true, data: list as T };
  }

  const orderDetailMatch = pathname.match(/^\/api\/v1\/staff\/orders\/([^/]+)$/);
  if (orderDetailMatch && method === "GET") {
    const orderId = decodeURIComponent(orderDetailMatch[1]);
    const order = s3State.orders.find((o) => o.orderId === orderId);
    if (!order) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Order not found.", traceId });
    }
    return { handled: true, data: { ...order } as T };
  }

  const orderActionMatch = pathname.match(/^\/api\/v1\/staff\/orders\/([^/]+)\/(accept|reject|cancel|served)$/);
  if (orderActionMatch && method === "POST") {
    const orderId = decodeURIComponent(orderActionMatch[1]);
    const action = orderActionMatch[2];
    const order = s3State.orders.find((o) => o.orderId === orderId);
    if (!order) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Order not found.", traceId });
    }
    if (typeof body?.version === "number" && body.version !== order.version) {
      throw new MockApiError({
        status: 409,
        code: "INVALID_ORDER_TRANSITION",
        message: "Order was already handled by someone else.",
        traceId
      });
    }

    const nowIso = new Date().toISOString();

    if (action === "accept") {
      if (order.status !== "PLACED") {
        throw new MockApiError({
          status: 409,
          code: "INVALID_ORDER_TRANSITION",
          message: "Order has already been handled.",
          traceId
        });
      }
      const prev = order.status;
      order.status = "ACCEPTED";
      order.version += 1;
      order.history.push({
        from: prev,
        to: "ACCEPTED",
        actorType: "STAFF",
        actorName: s3State.currentUser.name,
        reason: null,
        at: nowIso
      });

      const depts = Array.from(new Set(order.items.map((i) => i.department)));
      order.tickets = depts.map((dept) => {
        const ticketId = `tkt-${generateUuid().slice(0, 8)}`;
        const deptItems = order.items.filter((i) => i.department === dept);
        s3State.tickets.push({
          ticketId,
          orderId: order.orderId,
          orderNumber: order.orderNumber,
          department: dept,
          status: "NEW",
          resourceName: order.resource,
          createdAt: nowIso,
          statusChangedAt: nowIso,
          ageMinutes: 0,
          late: false,
          version: 1,
          items: deptItems.map((i) => ({ name: i.name, quantity: i.quantity, notes: i.notes })),
          aiSuggestion: order.aiSuggestion
        });
        return { ticketId, department: dept, status: "NEW" as TicketStatus, updatedAt: nowIso };
      });

      s3State.handledOrders[order.orderId] = "ALREADY_HANDLED";
      return { handled: true, data: toOrderSummary(order) as T };
    }

    if (action === "reject") {
      if (order.status !== "PLACED") {
        throw new MockApiError({
          status: 409,
          code: "INVALID_ORDER_TRANSITION",
          message: "Order has already been handled.",
          traceId
        });
      }
      const reason = String(body?.reason || "").trim();
      if (reason.length < 3 || reason.length > 200) {
        throw new MockApiError({
          status: 400,
          code: "VALIDATION_ERROR",
          message: "Rejection reason must be between 3 and 200 characters.",
          traceId
        });
      }
      order.status = "REJECTED";
      order.version += 1;
      order.history.push({
        from: "PLACED",
        to: "REJECTED",
        actorType: "STAFF",
        actorName: s3State.currentUser.name,
        reason,
        at: nowIso
      });
      s3State.handledOrders[order.orderId] = "ALREADY_HANDLED";
      return { handled: true, data: toOrderSummary(order) as T };
    }

    if (action === "cancel") {
      if (order.payment.status === "PAID") {
        throw new MockApiError({
          status: 409,
          code: "INVALID_ORDER_TRANSITION",
          message: "Paid orders are refunded, not cancelled.",
          traceId
        });
      }
      if (!["PLACED", "ACCEPTED", "PREPARING"].includes(order.status)) {
        throw new MockApiError({
          status: 409,
          code: "INVALID_ORDER_TRANSITION",
          message: "This order cannot be cancelled at its current stage.",
          traceId
        });
      }
      const reason = String(body?.reason || "").trim();
      if (reason.length < 3 || reason.length > 200) {
        throw new MockApiError({
          status: 400,
          code: "VALIDATION_ERROR",
          message: "Cancellation reason is required (3-200 characters).",
          traceId
        });
      }
      const prev: OrderStatus = order.status;
      order.status = "CANCELLED";
      order.version += 1;
      order.history.push({
        from: prev,
        to: "CANCELLED",
        actorType: "STAFF",
        actorName: s3State.currentUser.name,
        reason,
        at: nowIso
      });
      order.tickets = order.tickets.map((t) => ({ ...t, status: "CANCELLED", updatedAt: nowIso }));
      s3State.tickets = s3State.tickets.filter((t) => t.orderId !== order.orderId);
      s3State.recentlyCancelled.unshift({
        orderId: order.orderId,
        orderNumber: order.orderNumber,
        resourceName: order.resource,
        cancelledAt: nowIso
      });
      return { handled: true, data: { ...order } as T };
    }

    if (action === "served") {
      if (order.status !== "READY") {
        throw new MockApiError({
          status: 409,
          code: "INVALID_ORDER_TRANSITION",
          message: "Order can only be marked served when all tickets are Ready.",
          traceId
        });
      }
      order.status = "SERVED";
      order.version += 1;
      order.history.push({
        from: "READY",
        to: "SERVED",
        actorType: "STAFF",
        actorName: s3State.currentUser.name,
        reason: null,
        at: nowIso
      });
      return { handled: true, data: { ...order } as T };
    }
  }

  // --- DEPARTMENT QUEUE ---
  if (pathname === "/api/v1/staff/department-queue" && method === "GET") {
    const department = url.searchParams.get("department");
    const allowedDepts = s3State.assignedDepartments;
    const filteredTickets = s3State.tickets
      .filter((t) => allowedDepts.includes(t.department))
      .filter((t) => !department || t.department === department)
      .filter((t) => t.status !== "CANCELLED")
      .map((t) => {
        const ageMinutes = Math.max(0, Math.floor((Date.now() - new Date(t.createdAt).getTime()) / 60_000));
        return {
          ...t,
          ageMinutes,
          late: t.status === "NEW" && ageMinutes > 15
        };
      });

    const response: DepartmentQueueResponse = {
      departments: s3State.allDepartments,
      assignedDepartments: allowedDepts,
      aiRoutingEnabled: s3State.aiRoutingEnabled,
      tickets: filteredTickets,
      recentlyCancelled: [...s3State.recentlyCancelled]
    };
    return { handled: true, data: response as T };
  }

  const ticketStatusMatch = pathname.match(/^\/api\/v1\/staff\/tickets\/([^/]+)\/status$/);
  if (ticketStatusMatch && method === "POST") {
    const ticketId = decodeURIComponent(ticketStatusMatch[1]);
    const nextStatus = body?.status as TicketStatus;
    const ticket = s3State.tickets.find((t) => t.ticketId === ticketId);
    if (!ticket) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Ticket not found.", traceId });
    }
    if (typeof body?.version === "number" && body.version !== ticket.version) {
      throw new MockApiError({
        status: 409,
        code: "VERSION_CONFLICT",
        message: "Already updated by someone else.",
        traceId
      });
    }
    const valid =
      (ticket.status === "NEW" && nextStatus === "PREPARING") ||
      (ticket.status === "PREPARING" && nextStatus === "READY");
    if (!valid) {
      throw new MockApiError({
        status: 409,
        code: "INVALID_TICKET_TRANSITION",
        message: "Invalid ticket status transition.",
        traceId
      });
    }

    const nowIso = new Date().toISOString();
    ticket.status = nextStatus;
    ticket.statusChangedAt = nowIso;
    ticket.late = false;
    ticket.version += 1;

    // Sync parent order status automatically per TR-3-1
    const order = s3State.orders.find((o) => o.orderId === ticket.orderId);
    if (order) {
      const orderTicket = order.tickets.find((ot) => ot.ticketId === ticketId);
      if (orderTicket) {
        orderTicket.status = nextStatus;
        orderTicket.updatedAt = nowIso;
      }
      if (nextStatus === "PREPARING" && order.status === "ACCEPTED") {
        order.status = "PREPARING";
        order.version += 1;
        order.history.push({
          from: "ACCEPTED",
          to: "PREPARING",
          actorType: "SYSTEM",
          actorName: "System",
          reason: "First ticket started",
          at: nowIso
        });
      } else if (
        nextStatus === "READY" &&
        order.tickets.length > 0 &&
        order.tickets.every((ot) => ot.status === "READY" || ot.status === "CANCELLED")
      ) {
        const prev = order.status;
        order.status = "READY";
        order.version += 1;
        order.history.push({
          from: prev,
          to: "READY",
          actorType: "SYSTEM",
          actorName: "System",
          reason: "All tickets ready",
          at: nowIso
        });
      }
    }

    return {
      handled: true,
      data: { ticketId: ticket.ticketId, status: ticket.status, version: ticket.version } as T
    };
  }

  const aiRespMatch = pathname.match(/^\/api\/v1\/staff\/ai\/suggestions\/([^/]+)\/respond$/);
  if (aiRespMatch && method === "POST") {
    const suggestionId = decodeURIComponent(aiRespMatch[1]);
    const accepted = Boolean(body?.accepted);
    for (const t of s3State.tickets) {
      if (t.aiSuggestion && t.aiSuggestion.id === suggestionId) {
        t.aiSuggestion = { ...t.aiSuggestion, accepted };
      }
    }
    for (const o of s3State.orders) {
      if (o.aiSuggestion && o.aiSuggestion.id === suggestionId) {
        o.aiSuggestion = { ...o.aiSuggestion, accepted };
      }
    }
    return { handled: true, data: { id: suggestionId, accepted } as T };
  }

  // --- PAYMENTS, OFFLINE SETTLEMENT & RECEIPTS ---
  if (pathname === "/api/v1/staff/payments" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const status = url.searchParams.get("status");
    const needsReview = url.searchParams.get("needsReview") === "true";
    const from = url.searchParams.get("from");
    const to = url.searchParams.get("to");

    const list = s3State.payments
      .filter((p) => p.venueId === venueId)
      .filter((p) => !status || p.status === status)
      .filter((p) => !needsReview || p.needsReview)
      .filter((p) => !from || new Date(p.createdAt) >= new Date(from))
      .filter((p) => !to || new Date(p.createdAt) <= new Date(`${to}T23:59:59Z`));

    return { handled: true, data: list as T };
  }

  const paymentDetailMatch = pathname.match(/^\/api\/v1\/staff\/payments\/([^/]+)$/);
  if (paymentDetailMatch && method === "GET") {
    const paymentId = decodeURIComponent(paymentDetailMatch[1]);
    const payment = s3State.payments.find((p) => p.paymentId === paymentId);
    if (!payment) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Payment not found.", traceId });
    }
    return {
      handled: true,
      data: {
        ...payment,
        refunds: s3State.refunds.filter((r) => r.paymentId === paymentId)
      } as T
    };
  }

  const reverifyMatch = pathname.match(/^\/api\/v1\/staff\/payments\/([^/]+)\/reverify$/);
  if (reverifyMatch && method === "POST") {
    const paymentId = decodeURIComponent(reverifyMatch[1]);
    const payment = s3State.payments.find((p) => p.paymentId === paymentId);
    if (!payment) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Payment not found.", traceId });
    }
    const nowIso = new Date().toISOString();
    if (payment.status === "PROCESSING") {
      payment.status = "PAID";
      payment.paidAt = nowIso;
      payment.statusChangedAt = nowIso;
      payment.needsReview = false;
      payment.olderThan10Min = false;
      const receiptId = `rcp-${generateUuid().slice(0, 8)}`;
      const receiptNo = `R-IND01-20261217-${String(s3State.payments.length + 1).padStart(4, "0")}`;
      payment.receiptId = receiptId;
      payment.receiptNo = receiptNo;
      payment.receipts = [
        {
          receiptId,
          receiptNo,
          kind: "PAYMENT",
          issuedAt: nowIso,
          downloadUrl: `#receipt-${receiptId}`,
          expiresInSeconds: 900
        }
      ];
      payment.timeline.push({ status: "PAID", at: nowIso, note: "Verified via re-verify" });
    }
    return { handled: true, data: { ...payment } as T };
  }

  const resendMatch = pathname.match(/^\/api\/v1\/staff\/receipts\/([^/]+)\/resend$/);
  if (resendMatch && method === "POST") {
    const receiptId = decodeURIComponent(resendMatch[1]);
    return {
      handled: true,
      data: {
        receiptId,
        downloadUrl: `#receipt-${receiptId}?refreshed=${Date.now()}`,
        expiresInSeconds: 900
      } as T
    };
  }

  if (pathname === "/api/v1/staff/settings/location" && method === "GET") {
    const locationId = url.searchParams.get("locationId") || "venue-1";
    const settings = s3State.locationSettings[locationId] || {
      locationId,
      paymentMode: "PAY_ANY_TIME",
      offlineSettlementEnabled: false,
      refundWindowDays: 7,
      autoLogoutTrigger: "TRANSACTION_COMPLETE",
      orderCutoffRule: "UNTIL_ACCEPTED"
    };
    return { handled: true, data: settings as T };
  }

  if (pathname === "/api/v1/staff/sessions/open" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const list = s3State.openSessions.filter((s) => s.venueId === venueId);
    return { handled: true, data: list as T };
  }

  const settleOfflineMatch = pathname.match(/^\/api\/v1\/staff\/sessions\/([^/]+)\/settle-offline$/);
  if (settleOfflineMatch && method === "POST") {
    const sessionId = decodeURIComponent(settleOfflineMatch[1]);
    const sessionIdx = s3State.openSessions.findIndex((s) => s.sessionId === sessionId);
    if (sessionIdx === -1) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Open session not found.", traceId });
    }
    const sess = s3State.openSessions[sessionIdx];
    const locSettings = s3State.locationSettings[sess.venueId];
    if (!locSettings?.offlineSettlementEnabled) {
      throw new MockApiError({
        status: 403,
        code: "OFFLINE_SETTLEMENT_DISABLED",
        message: "Offline settlement is disabled for this location.",
        traceId
      });
    }
    const ref = String(body?.reference || "").trim();
    const reason = String(body?.reason || "").trim();
    const methodChoice = (body?.method || "CASH") as OfflineSettlementMethod;
    if (!ref || !reason) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Reference and reason are required.",
        traceId
      });
    }
    const nowIso = new Date().toISOString();
    const paymentId = `pay-${generateUuid().slice(0, 8)}`;
    const receiptId = `rcp-${generateUuid().slice(0, 8)}`;
    const receiptNo = `R-IND01-20261217-${String(s3State.payments.length + 1).padStart(4, "0")}`;
    s3State.payments.unshift({
      paymentId,
      sessionId: sess.sessionId,
      venueId: sess.venueId,
      resourceName: sess.resourceName,
      provider: "OFFLINE",
      method: methodChoice,
      amountPaise: sess.outstandingPaise,
      refundedPaise: 0,
      currency: "INR",
      status: "PAID",
      needsReview: false,
      createdAt: nowIso,
      paidAt: nowIso,
      statusChangedAt: nowIso,
      olderThan10Min: false,
      receiptId,
      receiptNo,
      offlineReference: ref,
      offlineReason: reason,
      maskedReference: ref,
      orderLinks: [],
      receipts: [
        {
          receiptId,
          receiptNo,
          kind: "PAYMENT",
          issuedAt: nowIso,
          downloadUrl: `#receipt-${receiptId}`,
          expiresInSeconds: 900
        }
      ],
      refunds: [],
      timeline: [{ status: "PAID", at: nowIso, note: `Offline settlement (${methodChoice})` }]
    });
    s3State.openSessions.splice(sessionIdx, 1);
    return {
      handled: true,
      data: {
        paymentId,
        sessionState: "CLOSED",
        message: "Bill settled. Session closed."
      } as T
    };
  }

  // --- REFUNDS ---
  if (pathname === "/api/v1/staff/refunds" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const status = url.searchParams.get("status");
    const list = s3State.refunds
      .filter((r) => r.venueId === venueId)
      .filter((r) => !status || r.status === status);
    return { handled: true, data: list as T };
  }

  if (pathname === "/api/v1/staff/refunds" && method === "POST") {
    const idemKey = headers.get("Idempotency-Key") || "";
    if (idemKey && s3State.refundIdempotency[idemKey]) {
      return { handled: true, data: s3State.refundIdempotency[idemKey] as T };
    }
    const paymentId = String(body?.paymentId || "");
    const amountPaise = Number(body?.amountPaise || 0);
    const reason = String(body?.reason || "").trim();
    const payment = s3State.payments.find((p) => p.paymentId === paymentId);
    if (!payment || payment.status !== "PAID" || payment.provider === "OFFLINE") {
      throw new MockApiError({
        status: 409,
        code: "REFUND_NOT_ALLOWED",
        message: "This payment is not eligible for a refund.",
        traceId
      });
    }
    const openRefundSum = s3State.refunds
      .filter((r) => r.paymentId === paymentId && ["REQUESTED", "APPROVED", "PROCESSING"].includes(r.status))
      .reduce((acc, r) => acc + r.amountPaise, 0);
    const maxRefundable = payment.amountPaise - payment.refundedPaise - openRefundSum;
    if (amountPaise <= 0 || amountPaise > maxRefundable) {
      throw new MockApiError({
        status: 422,
        code: "REFUND_EXCEEDS_PAID",
        message: `Amount can't be more than ₹${(maxRefundable / 100).toFixed(2)}.`,
        traceId
      });
    }
    const locSettings = s3State.locationSettings[payment.venueId];
    const windowDays = locSettings?.refundWindowDays ?? 7;
    const paidTime = payment.paidAt ? new Date(payment.paidAt).getTime() : Date.now();
    if (Date.now() - paidTime > windowDays * 86_400_000) {
      throw new MockApiError({
        status: 409,
        code: "REFUND_WINDOW_EXPIRED",
        message: "This payment is outside the refund window.",
        traceId
      });
    }
    if (reason.length < 3 || reason.length > 200) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Refund reason must be between 3 and 200 characters.",
        traceId
      });
    }
    const nowIso = new Date().toISOString();
    const newRefund: StaffRefundDetail = {
      refundId: `rfd-${generateUuid().slice(0, 8)}`,
      paymentId: payment.paymentId,
      venueId: payment.venueId,
      resourceName: payment.resourceName,
      amountPaise,
      currency: "INR",
      reason,
      status: "REQUESTED",
      requestedBy: s3State.currentUser.id,
      requestedByName: s3State.currentUser.name,
      requestedAt: nowIso,
      paymentAmountPaise: payment.amountPaise,
      paymentMethod: payment.method,
      timeline: [
        { status: "REQUESTED", at: nowIso, actorName: s3State.currentUser.name, note: reason }
      ]
    };
    s3State.refunds.unshift(newRefund);
    if (idemKey) s3State.refundIdempotency[idemKey] = newRefund;
    return { handled: true, data: newRefund as T };
  }

  const refundDetailMatch = pathname.match(/^\/api\/v1\/staff\/refunds\/([^/]+)$/);
  if (refundDetailMatch && method === "GET") {
    const refundId = decodeURIComponent(refundDetailMatch[1]);
    const refund = s3State.refunds.find((r) => r.refundId === refundId);
    if (!refund) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Refund not found.", traceId });
    }
    return { handled: true, data: { ...refund } as T };
  }

  const refundDecisionMatch = pathname.match(/^\/api\/v1\/staff\/refunds\/([^/]+)\/(approve|reject)$/);
  if (refundDecisionMatch && method === "POST") {
    const refundId = decodeURIComponent(refundDecisionMatch[1]);
    const decision = refundDecisionMatch[2];
    const refund = s3State.refunds.find((r) => r.refundId === refundId);
    if (!refund) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Refund not found.", traceId });
    }
    if (refund.status !== "REQUESTED") {
      throw new MockApiError({
        status: 409,
        code: "REFUND_NOT_ALLOWED",
        message: "This refund has already been decided.",
        traceId
      });
    }
    if (refund.requestedBy === s3State.currentUser.id && decision === "approve") {
      throw new MockApiError({
        status: 409,
        code: "REFUND_NOT_ALLOWED",
        message: "You can't approve your own request.",
        traceId
      });
    }
    const nowIso = new Date().toISOString();
    if (decision === "reject") {
      const note = String(body?.note || "").trim();
      if (!note) {
        throw new MockApiError({
          status: 400,
          code: "VALIDATION_ERROR",
          message: "A note is required when rejecting a refund.",
          traceId
        });
      }
      refund.status = "REJECTED";
      refund.decidedBy = s3State.currentUser.id;
      refund.decidedByName = s3State.currentUser.name;
      refund.decisionNote = note;
      refund.decidedAt = nowIso;
      refund.timeline.push({
        status: "REJECTED",
        at: nowIso,
        actorName: s3State.currentUser.name,
        note
      });
      return { handled: true, data: { ...refund } as T };
    }

    // Approve -> completes in mock
    const note = body?.note ? String(body.note).trim() : undefined;
    refund.status = "COMPLETED";
    refund.decidedBy = s3State.currentUser.id;
    refund.decidedByName = s3State.currentUser.name;
    refund.decisionNote = note || null;
    refund.decidedAt = nowIso;
    refund.completedAt = nowIso;
    refund.receiptId = `rcp-${generateUuid().slice(0, 8)}`;
    refund.receiptNo = `R-IND01-20261217-R${String(s3State.refunds.length + 1).padStart(3, "0")}`;
    refund.receiptUrl = `#receipt-${refund.receiptId}`;
    refund.timeline.push(
      { status: "APPROVED", at: nowIso, actorName: s3State.currentUser.name, note: note || null },
      { status: "PROCESSING", at: nowIso },
      { status: "COMPLETED", at: nowIso }
    );
    const payment = s3State.payments.find((p) => p.paymentId === refund.paymentId);
    if (payment) {
      payment.refundedPaise += refund.amountPaise;
    }
    return { handled: true, data: { ...refund } as T };
  }

  // --- NOTIFICATIONS ---
  if (pathname === "/api/v1/staff/notifications" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const list = s3State.notifications.filter((n) => n.venueId === venueId);
    return { handled: true, data: list as T };
  }

  const notifReadMatch = pathname.match(/^\/api\/v1\/staff\/notifications\/([^/]+)\/read$/);
  if (notifReadMatch && method === "POST") {
    const id = decodeURIComponent(notifReadMatch[1]);
    const notif = s3State.notifications.find((n) => n.id === id);
    if (notif) notif.read = true;
    return { handled: true, data: { id, read: true } as T };
  }

  // --- PHASE 7.4: SUPERVISOR RECOVERY PANEL & RECONCILIATION ---
  if (pathname === "/api/v1/staff/ops/attention" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const items: AttentionItem[] = [];

    for (const p of s3State.payments.filter((x) => x.venueId === venueId)) {
      if (p.needsReview) {
        items.push({
          id: `att-rev-${p.paymentId}`,
          kind: "PAYMENT_NEEDS_REVIEW",
          title: `Payment needs review · ${p.resourceName}`,
          subtitle: p.reviewNote || `₹${(p.amountPaise / 100).toFixed(2)} (${p.status})`,
          resourceName: p.resourceName,
          ageMinutes: Math.max(1, Math.floor((Date.now() - new Date(p.createdAt).getTime()) / 60_000)),
          refId: p.paymentId,
          sessionId: p.sessionId,
          receiptId: p.receiptId || null,
          allowedActions: p.receiptId
            ? ["REVERIFY_PAYMENT", "RESEND_RECEIPT", "CLOSE_TABLE"]
            : ["REVERIFY_PAYMENT", "CLOSE_TABLE"]
        });
      }
      if (p.status === "PROCESSING" && p.olderThan10Min) {
        items.push({
          id: `att-proc-${p.paymentId}`,
          kind: "PAYMENT_STALE_PROCESSING",
          title: `Processing > 10m · ${p.resourceName}`,
          subtitle: `₹${(p.amountPaise / 100).toFixed(2)} · Stuck in PROCESSING`,
          resourceName: p.resourceName,
          ageMinutes: Math.max(11, Math.floor((Date.now() - new Date(p.statusChangedAt).getTime()) / 60_000)),
          refId: p.paymentId,
          sessionId: p.sessionId,
          allowedActions: ["REVERIFY_PAYMENT", "CLOSE_TABLE"]
        });
      }
    }

    for (const r of s3State.refunds.filter((x) => x.venueId === venueId && x.status === "FAILED")) {
      items.push({
        id: `att-rfd-${r.refundId}`,
        kind: "REFUND_FAILED",
        title: `Failed refund · ${r.resourceName}`,
        subtitle: `₹${(r.amountPaise / 100).toFixed(2)} · ${r.failureReason || "Provider error"}`,
        resourceName: r.resourceName,
        ageMinutes: Math.max(1, Math.floor((Date.now() - new Date(r.requestedAt).getTime()) / 60_000)),
        refId: r.refundId,
        allowedActions: ["REVERIFY_PAYMENT"]
      });
    }

    for (const t of s3State.tickets) {
      const age = Math.max(0, Math.floor((Date.now() - new Date(t.createdAt).getTime()) / 60_000));
      if (t.status !== "CANCELLED" && age > 30) {
        items.push({
          id: `att-tkt-${t.ticketId}`,
          kind: "TICKET_STUCK",
          title: `Ticket stuck > 30m · ${t.resourceName} (${t.department})`,
          subtitle: `${t.orderNumber} · Status: ${t.status}`,
          resourceName: t.resourceName,
          ageMinutes: age,
          refId: t.ticketId,
          allowedActions: t.status === "PREPARING" || t.status === "READY" ? ["RESET_TICKET"] : []
        });
      }
    }

    if (s3State.lastReconciliation && s3State.lastReconciliation.status === "MISMATCH") {
      for (const d of s3State.lastReconciliation.details) {
        items.push({
          id: `att-rec-${d.paymentId || d.resourceName}`,
          kind: "RECONCILIATION_MISMATCH",
          title: `Reconciliation mismatch · ${d.resourceName || "Payment"}`,
          subtitle: d.issue,
          resourceName: d.resourceName || "Unknown",
          ageMinutes: 15,
          refId: d.paymentId || "",
          allowedActions: d.paymentId ? ["REVERIFY_PAYMENT"] : []
        });
      }
    }

    const resp: OpsAttentionResponse = {
      items,
      lastReconciliation: s3State.lastReconciliation,
      history: [...s3State.recoveryHistory]
    };
    return { handled: true, data: resp as T };
  }

  if (pathname === "/api/v1/staff/reconciliation/run" && method === "POST") {
    const nowIso = new Date().toISOString();
    const run: ReconciliationRunSummary = {
      id: `rec-${generateUuid().slice(0, 8)}`,
      runDate: nowIso.slice(0, 10),
      status: "OK",
      checkedCount: s3State.payments.length,
      mismatchCount: 0,
      startedAt: nowIso,
      finishedAt: nowIso,
      details: []
    };
    s3State.lastReconciliation = run;
    s3State.recoveryHistory.unshift({
      id: `rec-act-${generateUuid().slice(0, 8)}`,
      action: "RUN_RECONCILIATION",
      targetLabel: "On-demand reconciliation",
      reason: "Triggered by supervisor",
      actorName: s3State.currentUser.name,
      at: nowIso
    });
    return { handled: true, data: run as T };
  }

  const resetTicketMatch = pathname.match(/^\/api\/v1\/staff\/tickets\/([^/]+)\/reset$/);
  if (resetTicketMatch && method === "POST") {
    const ticketId = decodeURIComponent(resetTicketMatch[1]);
    const reason = String(body?.reason || "").trim();
    if (reason.length < 3) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Reason is required (at least 3 characters).",
        traceId
      });
    }
    const ticket = s3State.tickets.find((t) => t.ticketId === ticketId);
    if (!ticket) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Ticket not found.", traceId });
    }
    if (ticket.status !== "READY" && ticket.status !== "PREPARING") {
      throw new MockApiError({
        status: 409,
        code: "INVALID_TICKET_TRANSITION",
        message: "Only PREPARING or READY tickets can be reset.",
        traceId
      });
    }
    const nextStatus: TicketStatus = ticket.status === "READY" ? "PREPARING" : "NEW";
    const nowIso = new Date().toISOString();
    ticket.status = nextStatus;
    ticket.statusChangedAt = nowIso;
    ticket.version += 1;
    s3State.recoveryHistory.unshift({
      id: `rec-act-${generateUuid().slice(0, 8)}`,
      action: "RESET_TICKET",
      targetLabel: `${ticket.resourceName} · ${ticket.department}`,
      reason,
      actorName: s3State.currentUser.name,
      at: nowIso
    });
    return {
      handled: true,
      data: { ticketId: ticket.ticketId, status: nextStatus, message: "Done. This was recorded." } as T
    };
  }

  const closeSessionMatch = pathname.match(/^\/api\/v1\/staff\/sessions\/([^/]+)\/close$/);
  if (closeSessionMatch && method === "POST") {
    const sessionId = decodeURIComponent(closeSessionMatch[1]);
    const reason = String(body?.reason || "").trim();
    if (reason.length < 3) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Reason is required (at least 3 characters).",
        traceId
      });
    }
    const nowIso = new Date().toISOString();
    const sessIdx = s3State.openSessions.findIndex((s) => s.sessionId === sessionId);
    const label = sessIdx >= 0 ? s3State.openSessions[sessIdx].resourceName : sessionId;
    if (sessIdx >= 0) {
      s3State.openSessions.splice(sessIdx, 1);
    }
    s3State.recoveryHistory.unshift({
      id: `rec-act-${generateUuid().slice(0, 8)}`,
      action: "CLOSE_TABLE",
      targetLabel: label,
      reason,
      actorName: s3State.currentUser.name,
      at: nowIso
    });
    return {
      handled: true,
      data: { sessionId, state: "CLOSED", message: "Done. This was recorded." } as T
    };
  }

  // --- PHASE 7.4: LIVE OPERATIONS DASHBOARD ---
  if (pathname === "/api/v1/staff/ops/live" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const venueOrders = s3State.orders.filter((o) => o.venueId === venueId);
    const venuePayments = s3State.payments.filter((p) => p.venueId === venueId);
    const venueRefunds = s3State.refunds.filter((r) => r.venueId === venueId);
    const venueSessions = s3State.openSessions.filter((s) => s.venueId === venueId);

    const metrics: LiveOpsMetrics = {
      venueId,
      openTables: venueSessions.length,
      pendingConfirmations: 2,
      ordersPlaced: venueOrders.filter((o) => o.status === "PLACED").length,
      ordersPreparing: venueOrders.filter((o) => o.status === "PREPARING").length,
      ordersReady: venueOrders.filter((o) => o.status === "READY").length,
      lateTickets: s3State.tickets.filter((t) => t.status === "NEW" && t.late).length,
      unpaidTotalPaise: venueSessions.reduce((sum, s) => sum + s.outstandingPaise, 0),
      paidTodayPaise: venuePayments
        .filter((p) => p.status === "PAID")
        .reduce((sum, p) => sum + p.amountPaise, 0),
      failedPaymentsToday: venuePayments.filter((p) => p.status === "FAILED").length,
      refundsWaitingApproval: venueRefunds.filter((r) => r.status === "REQUESTED").length,
      needsReviewCount: venuePayments.filter((p) => p.needsReview).length,
      updatedAt: new Date().toISOString()
    };
    return { handled: true, data: metrics as T };
  }

  // --- PHASE 7.5: LOCATION SETTINGS (PUT) ---
  if (pathname === "/api/v1/staff/settings/location" && method === "PUT") {
    const locationId = String(body?.locationId || "");
    const refundWindowDays = Number(body?.refundWindowDays);
    if (!Number.isInteger(refundWindowDays) || refundWindowDays < 0 || refundWindowDays > 90) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Enter a number from 0 to 90.",
        traceId
      });
    }
    const updated: LocationSettings = {
      locationId,
      paymentMode: "PAY_ANY_TIME",
      offlineSettlementEnabled: Boolean(body?.offlineSettlementEnabled),
      refundWindowDays,
      autoLogoutTrigger:
        body?.autoLogoutTrigger === "ORDER_PLACED" ? "ORDER_PLACED" : "TRANSACTION_COMPLETE",
      orderCutoffRule: "UNTIL_ACCEPTED"
    };
    s3State.locationSettings[locationId] = updated;
    return { handled: true, data: updated as T };
  }

  // --- PHASE 7.5: STAFF DEPARTMENT ASSIGNMENT ---
  if (pathname === "/api/v1/staff/users" && method === "GET") {
    return { handled: true, data: [...s3State.staffMembers] as T };
  }

  const userDeptsMatch = pathname.match(/^\/api\/v1\/staff\/users\/([^/]+)\/departments$/);
  if (userDeptsMatch && method === "PUT") {
    const userId = decodeURIComponent(userDeptsMatch[1]);
    const member = s3State.staffMembers.find((m) => m.id === userId);
    if (!member) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Staff member not found.", traceId });
    }
    const depts = Array.isArray(body?.departments) ? body.departments.map(String) : [];
    member.departments = depts;
    if (userId === s3State.currentUser.id) {
      s3State.assignedDepartments = depts;
    }
    return { handled: true, data: { userId, departments: depts } as T };
  }

  // --- PHASE 7.5: AI SETTINGS (AI_ADMIN) ---
  if (pathname === "/api/v1/staff/ai/flags" && method === "GET") {
    const locationId = url.searchParams.get("locationId");
    const allFlags = Object.values(s3State.aiFlags);
    const filtered = locationId ? allFlags.filter((f) => f.locationId === locationId) : allFlags;
    return { handled: true, data: filtered as T };
  }

  if (pathname === "/api/v1/staff/ai/flags" && method === "PUT") {
    const locationId = String(body?.locationId || "");
    const flag = body?.flag as AiFlagKey;
    const enabled = Boolean(body?.enabled);
    const record = s3State.aiFlags[locationId];
    if (!record) {
      throw new MockApiError({ status: 404, code: "NOT_FOUND", message: "Location not found.", traceId });
    }
    record.flags = { ...record.flags, [flag]: enabled };
    record.changedBy = s3State.currentUser.name;
    record.changedAt = new Date().toISOString();
    if (locationId === "venue-1" && flag === "ai.routing") {
      s3State.aiRoutingEnabled = enabled;
    }
    return { handled: true, data: { ...record } as T };
  }

  // --- OPTIONAL STOCK MANAGEMENT ---
  if (pathname === "/api/v1/staff/stock" && method === "GET") {
    const entries: StockLevelEntry[] = Object.entries(s3State.stockLevels).map(
      ([menuItemId, quantity]) => ({ menuItemId, quantity })
    );
    return { handled: true, data: entries as T };
  }

  const stockMatch = pathname.match(/^\/api\/v1\/staff\/stock\/([^/]+)$/);
  if (stockMatch && method === "PUT") {
    const menuItemId = decodeURIComponent(stockMatch[1]);
    const qty = body?.quantity === null || body?.quantity === undefined ? null : Number(body.quantity);
    if (qty !== null && (!Number.isInteger(qty) || qty < 0)) {
      throw new MockApiError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Stock count must be 0 or greater, or empty for unlimited.",
        traceId
      });
    }
    s3State.stockLevels[menuItemId] = qty;
    return { handled: true, data: { menuItemId, quantity: qty } as T };
  }

  return { handled: false };
}
