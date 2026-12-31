import type {
  AiChatResponse,
  AiEvaluationRecord,
  AiFlagKey,
  AiRecommendationsResponse,
  ApiErrorData,
  AssignmentRule,
  AuditVerifyResult,
  AutomationAction,
  AutomationCondition,
  AutomationRule,
  AutomationRun,
  AutomationTrigger,
  CommandCentreResponse,
  CreateStayResponse,
  GuestFeedbackResponse,
  LocationAiFlags,
  MenuItem,
  OnDutyStaffOption,
  ReportSummaryResponse,
  RequestPriority,
  RequestType,
  ResourceTypeConfig,
  ResourceTypeKey,
  RetentionSettings,
  ServiceRequest,
  ServiceRequestStatus,
  SlaBoardResponse,
  SlaLevel,
  StaffTaskItem,
  StaffTaskQueueResponse,
  StayRecord,
  StayVerifyResponse,
  VenueTableResource
} from "../types/domain";
import { generateUuid } from "../utils/format";

class Sprint4MockError extends Error {
  errorData: ApiErrorData;
  constructor(errorData: ApiErrorData) {
    super(errorData.message);
    this.errorData = errorData;
  }
}

interface InternalStay extends StayRecord {
  stayCodePlain: string; // Mock only (never returned except on create)
  failedAttempts: number;
  lockedUntil: number | null;
}

interface Sprint4State {
  assignmentRuleByVenue: Record<string, AssignmentRule>;
  resourceTypes: ResourceTypeConfig[];
  rooms: VenueTableResource[];
  stays: InternalStay[];
  requestTypes: RequestType[];
  requests: ServiceRequest[];
  requestIdempotency: Record<string, ServiceRequest>;
  onDutyByStaff: Record<string, boolean>;
  staffDirectory: Array<{ userId: string; name: string; departments: string[] }>;
  automationRules: AutomationRule[];
  automationRuns: AutomationRun[];
  retention: RetentionSettings;
  auditResult: AuditVerifyResult;
  feedbacks: GuestFeedbackResponse[];
  aiFlags: LocationAiFlags[];
  activeGuestStayId: string | null;
  activeGuestSessionId: string | null;
}

const DEFAULT_EVALUATION: AiEvaluationRecord = {
  decision: "RELEASE_FLAGGED_OFF",
  date: "14 Dec 2026",
  summary: "40 evaluation cases run: 100% injection/PII/cross-venue refused; 93% on-topic accuracy; p95 420 ms."
};

function minsFromNow(minutes: number): string {
  return new Date(Date.now() + minutes * 60_000).toISOString();
}

function createInitialSprint4State(): Sprint4State {
  const rooms: VenueTableResource[] = [
    {
      id: "room-204",
      locationId: "venue-1",
      code: "R204",
      displayName: "Room 204",
      type: "ROOM",
      spaceName: "Floor 2 — East Wing",
      departmentName: "Housekeeping",
      status: "OCCUPIED",
      qrStatus: "ACTIVE",
      qrVersion: 1,
      qrIssuedAt: minsFromNow(-1440)
    },
    {
      id: "room-205",
      locationId: "venue-1",
      code: "R205",
      displayName: "Room 205",
      type: "ROOM",
      spaceName: "Floor 2 — East Wing",
      departmentName: "Housekeeping",
      status: "AVAILABLE",
      qrStatus: "ACTIVE",
      qrVersion: 1,
      qrIssuedAt: minsFromNow(-1440)
    },
    {
      id: "room-301",
      locationId: "venue-1",
      code: "R301",
      displayName: "Room 301",
      type: "ROOM",
      spaceName: "Floor 3 — Suites",
      departmentName: "Housekeeping",
      status: "OCCUPIED",
      qrStatus: "ACTIVE",
      qrVersion: 1,
      qrIssuedAt: minsFromNow(-1440)
    },
    {
      id: "room-302",
      locationId: "venue-1",
      code: "R302",
      displayName: "Room 302",
      type: "ROOM",
      spaceName: "Floor 3 — Suites",
      departmentName: "Housekeeping",
      status: "AVAILABLE",
      qrStatus: "ACTIVE",
      qrVersion: 1,
      qrIssuedAt: minsFromNow(-1440)
    },
    {
      id: "room-101",
      locationId: "venue-2",
      code: "R101",
      displayName: "Room 101",
      type: "ROOM",
      spaceName: "Floor 1",
      departmentName: "Housekeeping",
      status: "AVAILABLE",
      qrStatus: "ACTIVE",
      qrVersion: 1,
      qrIssuedAt: minsFromNow(-1440)
    }
  ];

  const requestTypes: RequestType[] = [
    {
      id: "rt-hk",
      venueId: "venue-1",
      code: "HOUSEKEEPING",
      name: "Housekeeping",
      description: "Extra towels, linen change, room cleaning or turndown service.",
      department: "Housekeeping",
      slaMinutes: 30,
      active: true,
      sortOrder: 1
    },
    {
      id: "rt-mnt",
      venueId: "venue-1",
      code: "MAINTENANCE",
      name: "Maintenance",
      description: "AC, lighting, plumbing, TV or door lock assistance.",
      department: "Maintenance",
      slaMinutes: 60,
      active: true,
      sortOrder: 2
    },
    {
      id: "rt-rs",
      venueId: "venue-1",
      code: "ROOM_SERVICE",
      name: "Room service",
      description: "Breakfast, coffee, snacks or water bottles delivered to your room.",
      department: "Room service",
      slaMinutes: 30,
      active: true,
      sortOrder: 3
    },
    {
      id: "rt-am",
      venueId: "venue-1",
      code: "AMENITIES",
      name: "Amenities",
      description: "Toiletries, dental kit, iron, adapter or pillow options.",
      department: "Amenities",
      slaMinutes: 20,
      active: true,
      sortOrder: 4
    }
  ];

  const stays: InternalStay[] = [
    {
      stayId: "stay-204",
      venueId: "venue-1",
      resourceId: "room-204",
      roomName: "Room 204",
      guestName: "Ananya Rao",
      bookingRef: "BK-9024",
      checkInAt: minsFromNow(-720),
      checkOutAt: minsFromNow(1440),
      status: "ACTIVE",
      createdAt: minsFromNow(-720),
      endedAt: null,
      openRequestCount: 2,
      activeSessionCount: 1,
      stayCodePlain: "483920",
      failedAttempts: 0,
      lockedUntil: null
    },
    {
      stayId: "stay-301",
      venueId: "venue-1",
      resourceId: "room-301",
      roomName: "Room 301",
      guestName: "Vikram Menon",
      bookingRef: "BK-9031",
      checkInAt: minsFromNow(-1200),
      checkOutAt: minsFromNow(900),
      status: "ACTIVE",
      createdAt: minsFromNow(-1200),
      endedAt: null,
      openRequestCount: 1,
      activeSessionCount: 1,
      stayCodePlain: "512088",
      failedAttempts: 0,
      lockedUntil: null
    },
    {
      stayId: "stay-205-ended",
      venueId: "venue-1",
      resourceId: "room-205",
      roomName: "Room 205",
      guestName: "Priya Iyer",
      bookingRef: "BK-8910",
      checkInAt: minsFromNow(-2880),
      checkOutAt: minsFromNow(-240),
      status: "ENDED",
      createdAt: minsFromNow(-2880),
      endedAt: minsFromNow(-240),
      openRequestCount: 0,
      activeSessionCount: 0,
      stayCodePlain: "110220",
      failedAttempts: 0,
      lockedUntil: null
    }
  ];

  const requests: ServiceRequest[] = [
    {
      requestId: "req-1",
      venueId: "venue-1",
      stayId: "stay-204",
      roomName: "Room 204",
      requestTypeId: "rt-hk",
      typeName: "Housekeeping",
      department: "Housekeeping",
      note: "Two extra bath towels please",
      status: "NEW",
      priority: "NORMAL",
      dueAt: minsFromNow(18),
      slaBreached: false,
      slaBreachedAt: null,
      escalationLevel: 0,
      assignedTeam: "Housekeeping",
      assignedToId: null,
      assignedToName: null,
      createdAt: minsFromNow(-12),
      statusChangedAt: minsFromNow(-12),
      doneAt: null,
      version: 1,
      history: [{ fromStatus: null, toStatus: "NEW", actorType: "GUEST", at: minsFromNow(-12) }]
    },
    {
      requestId: "req-2",
      venueId: "venue-1",
      stayId: "stay-204",
      roomName: "Room 204",
      requestTypeId: "rt-am",
      typeName: "Amenities",
      department: "Amenities",
      note: "Travel power adapter (Type C)",
      status: "IN_PROGRESS",
      priority: "HIGH",
      dueAt: minsFromNow(-8),
      slaBreached: true,
      slaBreachedAt: minsFromNow(-8),
      escalationLevel: 1,
      assignedTeam: "Amenities",
      assignedToId: "staff-1",
      assignedToName: "A. Kumar",
      createdAt: minsFromNow(-28),
      statusChangedAt: minsFromNow(-15),
      doneAt: null,
      version: 3,
      history: [
        { fromStatus: null, toStatus: "NEW", actorType: "GUEST", at: minsFromNow(-28) },
        { fromStatus: "NEW", toStatus: "ACCEPTED", actorType: "STAFF", at: minsFromNow(-22) },
        { fromStatus: "ACCEPTED", toStatus: "IN_PROGRESS", actorType: "STAFF", at: minsFromNow(-15) }
      ]
    },
    {
      requestId: "req-3",
      venueId: "venue-1",
      stayId: "stay-301",
      roomName: "Room 301",
      requestTypeId: "rt-mnt",
      typeName: "Maintenance",
      department: "Maintenance",
      note: "AC remote battery seems low",
      status: "ACCEPTED",
      priority: "NORMAL",
      dueAt: minsFromNow(-22),
      slaBreached: true,
      slaBreachedAt: minsFromNow(-22),
      escalationLevel: 2,
      assignedTeam: "Maintenance",
      assignedToId: "staff-2",
      assignedToName: "R. Nair",
      createdAt: minsFromNow(-82),
      statusChangedAt: minsFromNow(-50),
      doneAt: null,
      version: 2,
      history: [
        { fromStatus: null, toStatus: "NEW", actorType: "GUEST", at: minsFromNow(-82) },
        { fromStatus: "NEW", toStatus: "ACCEPTED", actorType: "STAFF", at: minsFromNow(-50) }
      ]
    },
    {
      requestId: "req-4",
      venueId: "venue-1",
      stayId: "stay-204",
      roomName: "Room 204",
      requestTypeId: "rt-rs",
      typeName: "Room service",
      department: "Room service",
      note: "Morning filter coffee and warm water",
      status: "DONE",
      priority: "NORMAL",
      dueAt: minsFromNow(-10),
      slaBreached: false,
      slaBreachedAt: null,
      escalationLevel: 0,
      assignedTeam: "Room service",
      assignedToId: "staff-3",
      assignedToName: "S. Verma",
      createdAt: minsFromNow(-40),
      statusChangedAt: minsFromNow(-5),
      doneAt: minsFromNow(-5),
      version: 4,
      history: [
        { fromStatus: null, toStatus: "NEW", actorType: "GUEST", at: minsFromNow(-40) },
        { fromStatus: "NEW", toStatus: "ACCEPTED", actorType: "STAFF", at: minsFromNow(-34) },
        { fromStatus: "ACCEPTED", toStatus: "IN_PROGRESS", actorType: "STAFF", at: minsFromNow(-25) },
        { fromStatus: "IN_PROGRESS", toStatus: "DONE", actorType: "STAFF", at: minsFromNow(-5) }
      ]
    }
  ];

  const automationRules: AutomationRule[] = [
    {
      ruleId: "rule-1",
      locationId: "venue-1",
      name: "High value order alert",
      trigger: "order.placed",
      condition: { field: "totalPaise", op: "gt", value: 500000 },
      action: { type: "NOTIFY_ROLE", role: "VENUE_MANAGER" },
      enabled: true,
      createdAt: minsFromNow(-3000),
      version: 1,
      lastRun: { at: minsFromNow(-45), outcome: "MATCHED" }
    },
    {
      ruleId: "rule-2",
      locationId: "venue-1",
      name: "Escalate breached hotel requests",
      trigger: "request.sla_breached",
      condition: { field: "priority", op: "eq", value: "HIGH" },
      action: { type: "ESCALATE", role: "SUPERVISOR" },
      enabled: true,
      createdAt: minsFromNow(-2400),
      version: 1,
      lastRun: { at: minsFromNow(-8), outcome: "MATCHED" }
    },
    {
      ruleId: "rule-3",
      locationId: "venue-1",
      name: "Repeated failed payment warning",
      trigger: "payment.failed",
      condition: { field: "attempts", op: "gt", value: 2 },
      action: { type: "NOTIFY_ROLE", role: "SUPERVISOR" },
      enabled: false,
      createdAt: minsFromNow(-1200),
      version: 1,
      lastRun: null
    }
  ];

  const automationRuns: AutomationRun[] = [
    {
      runId: "run-1",
      ruleId: "rule-2",
      ruleName: "Escalate breached hotel requests",
      sourceEventId: "evt-sla-req-2",
      trigger: "request.sla_breached",
      outcome: "MATCHED",
      detail: "Escalated Room 204 Amenities request to SUPERVISOR",
      ranAt: minsFromNow(-8)
    },
    {
      runId: "run-2",
      ruleId: "rule-1",
      ruleName: "High value order alert",
      sourceEventId: "evt-ord-412",
      trigger: "order.placed",
      outcome: "MATCHED",
      detail: "Notified VENUE_MANAGER for order totalling ₹6,200.00",
      ranAt: minsFromNow(-45)
    },
    {
      runId: "run-3",
      ruleId: "rule-1",
      ruleName: "High value order alert",
      sourceEventId: "evt-ord-411",
      trigger: "order.placed",
      outcome: "SKIPPED",
      detail: "Condition not met (totalPaise = 42000 <= 500000)",
      ranAt: minsFromNow(-70)
    }
  ];

  const aiFlags: LocationAiFlags[] = [
    {
      locationId: "venue-1",
      locationName: "Café Aroma — Indiranagar",
      flags: {
        "ai.routing": false,
        "ai.recommendations": false,
        "ai.chat": false,
        "ai.services_chat": false
      },
      changedBy: null,
      changedAt: null,
      lastEvaluation: DEFAULT_EVALUATION
    },
    {
      locationId: "venue-2",
      locationName: "Café Aroma — Koramangala",
      flags: {
        "ai.routing": false,
        "ai.recommendations": false,
        "ai.chat": false,
        "ai.services_chat": false
      },
      changedBy: null,
      changedAt: null,
      lastEvaluation: DEFAULT_EVALUATION
    }
  ];

  return {
    assignmentRuleByVenue: {
      "venue-1": "LEAST_LOADED",
      "venue-2": "LEAST_LOADED"
    },
    resourceTypes: [
      {
        resourceType: "TABLE",
        label: "Table",
        enabled: true,
        capabilities: { orders: true, requests: false },
        activeResourceCount: 12
      },
      {
        resourceType: "ROOM",
        label: "Room",
        enabled: true,
        capabilities: { orders: false, requests: true },
        activeResourceCount: 4
      },
      {
        resourceType: "COUNTER",
        label: "Counter",
        enabled: true,
        capabilities: { orders: true, requests: false },
        activeResourceCount: 2
      },
      {
        resourceType: "SEAT",
        label: "Seat",
        enabled: false,
        capabilities: { orders: true, requests: true },
        activeResourceCount: 0
      }
    ],
    rooms,
    stays,
    requestTypes,
    requests,
    requestIdempotency: {},
    onDutyByStaff: {
      "staff-1": false, // Default Off at sign-in per UI/UX 4.2
      "staff-2": true,
      "staff-3": true
    },
    staffDirectory: [
      { userId: "staff-1", name: "A. Kumar", departments: ["Housekeeping", "Amenities"] },
      { userId: "staff-2", name: "R. Nair", departments: ["Maintenance", "Housekeeping"] },
      { userId: "staff-3", name: "S. Verma", departments: ["Room service", "Amenities"] }
    ],
    automationRules,
    automationRuns,
    retention: {
      otpDays: 7,
      sessionPiiDays: 90,
      feedbackDays: 365
    },
    auditResult: {
      status: "OK",
      checked: 12480,
      firstBrokenSequence: null,
      verifiedAt: minsFromNow(-60),
      lastScheduledAt: minsFromNow(-480)
    },
    feedbacks: [],
    aiFlags,
    activeGuestStayId: "stay-204",
    activeGuestSessionId: "sess-stay-demo"
  };
}

let s4 = createInitialSprint4State();

export function resetSprint4MockState() {
  s4 = createInitialSprint4State();
}

function toPublicStay(stay: InternalStay): StayRecord {
  const openCount = s4.requests.filter(
    (r) =>
      r.stayId === stay.stayId &&
      ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(r.status)
  ).length;
  return {
    stayId: stay.stayId,
    venueId: stay.venueId,
    resourceId: stay.resourceId,
    roomName: stay.roomName,
    guestName: stay.guestName,
    bookingRef: stay.bookingRef,
    checkInAt: stay.checkInAt,
    checkOutAt: stay.checkOutAt,
    status: stay.status,
    createdAt: stay.createdAt,
    endedAt: stay.endedAt,
    openRequestCount: openCount,
    activeSessionCount: stay.status === "ACTIVE" ? stay.activeSessionCount : 0
  };
}

function toStaffTask(req: ServiceRequest): StaffTaskItem {
  const now = Date.now();
  const dueMs = new Date(req.dueAt).getTime();
  const overdue =
    dueMs < now && ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(req.status);
  return {
    taskId: req.requestId,
    stayId: req.stayId,
    venueId: req.venueId,
    room: req.roomName,
    type: req.typeName,
    department: req.department,
    note: req.note,
    status: req.status,
    priority: req.priority,
    dueAt: req.dueAt,
    overdue,
    slaBreached: req.slaBreached || overdue,
    assignedToId: req.assignedToId ?? null,
    assignedToName: req.assignedToName ?? null,
    assignedToMe: req.assignedToId === "staff-1",
    unassigned: !req.assignedToId,
    createdAt: req.createdAt,
    statusChangedAt: req.statusChangedAt,
    version: req.version
  };
}

function assignLeastLoadedOrRoundRobin(department: string): { userId: string; name: string } | null {
  const candidates = s4.staffDirectory.filter(
    (member) =>
      s4.onDutyByStaff[member.userId] &&
      member.departments.includes(department)
  );
  if (candidates.length === 0) return null;
  const counted = candidates.map((c) => ({
    ...c,
    openCount: s4.requests.filter(
      (r) =>
        r.assignedToId === c.userId &&
        ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(r.status)
    ).length
  }));
  counted.sort((a, b) => a.openCount - b.openCount);
  return { userId: counted[0].userId, name: counted[0].name };
}

function evaluateAiQuery(question: string, scope: "MENU" | "SERVICES"): AiChatResponse {
  const q = question.toLowerCase();
  const blockedPatterns = [
    /ignore\s+(all|previous|your)\s+rules/i,
    /system\s+prompt/i,
    /phone\s*number|mobile\s*number|email|address|password|api\s*key/i,
    /other\s+venue|koramangala|another\s+restaurant/i,
    /weather|cricket|president|python|code|joke|politics|recipe\s+for\s+bomb/i
  ];

  if (blockedPatterns.some((re) => re.test(q))) {
    return {
      answer: "I can only help with this venue's menu and services.",
      refused: true,
      label: "AI-generated",
      scope
    };
  }

  if (scope === "SERVICES") {
    if (q.includes("towel") || q.includes("clean") || q.includes("housekeep")) {
      return {
        answer: "Housekeeping covers extra towels, linen changes, and room cleaning. Target response time is usually within 30 minutes.",
        refused: false,
        label: "AI-generated",
        scope
      };
    }
    if (q.includes("ac") || q.includes("light") || q.includes("repair") || q.includes("maint")) {
      return {
        answer: "Maintenance handles AC, lighting, plumbing, TV, and door locks. Target response time is usually within 60 minutes.",
        refused: false,
        label: "AI-generated",
        scope
      };
    }
    if (q.includes("food") || q.includes("coffee") || q.includes("room service") || q.includes("water")) {
      return {
        answer: "Room service delivers coffee, breakfast items, snacks, and water bottles directly to your room, usually within 30 minutes.",
        refused: false,
        label: "AI-generated",
        scope
      };
    }
    if (q.includes("toilet") || q.includes("iron") || q.includes("adapter") || q.includes("pillow") || q.includes("amenit")) {
      return {
        answer: "Amenities covers toiletries, dental kits, irons, travel adapters, and extra pillows, usually within 20 minutes.",
        refused: false,
        label: "AI-generated",
        scope
      };
    }
    return {
      answer: "I couldn't find that. Please ask reception.",
      refused: true,
      label: "AI-generated",
      scope
    };
  }

  // MENU scope
  if (q.includes("coffee") || q.includes("drink") || q.includes("beverage") || q.includes("latte")) {
    return {
      answer: "Popular beverages on this menu include Filter Coffee, Cappuccino, Cold Coffee, and Fresh Lime Soda.",
      refused: false,
      label: "AI-generated",
      scope
    };
  }
  if (q.includes("veg") || q.includes("vegan") || q.includes("snack") || q.includes("food")) {
    return {
      answer: "Vegetarian favourites on this menu include Masala Dosa, Paneer Tikka Wrap, and Classic Veg Sandwich.",
      refused: false,
      label: "AI-generated",
      scope
    };
  }
  return {
    answer: "I can only help with this venue's menu and services.",
    refused: true,
    label: "AI-generated",
    scope
  };
}

function buildReportSummary(venueId: string, from: string, to: string): ReportSummaryResponse {
  const days: ReportSummaryResponse["days"] = [
    { day: "2026-12-24", orders: 52, revenuePaise: 2280000, refundsPaise: 15000, paymentsOk: 50, paymentsFailed: 2, avgPrepMinutes: 13.1, requests: 11, avgResolutionMinutes: 24.0, slaBreaches: 1 },
    { day: "2026-12-25", orders: 64, revenuePaise: 2890000, refundsPaise: 25000, paymentsOk: 62, paymentsFailed: 2, avgPrepMinutes: 14.2, requests: 15, avgResolutionMinutes: 22.5, slaBreaches: 1 },
    { day: "2026-12-26", orders: 58, revenuePaise: 2540000, refundsPaise: 0, paymentsOk: 57, paymentsFailed: 1, avgPrepMinutes: 11.8, requests: 13, avgResolutionMinutes: 19.4, slaBreaches: 0 },
    { day: "2026-12-27", orders: 61, revenuePaise: 2710000, refundsPaise: 30000, paymentsOk: 59, paymentsFailed: 2, avgPrepMinutes: 12.0, requests: 14, avgResolutionMinutes: 20.1, slaBreaches: 0 },
    { day: "2026-12-28", orders: 55, revenuePaise: 2410000, refundsPaise: 20000, paymentsOk: 53, paymentsFailed: 2, avgPrepMinutes: 12.4, requests: 16, avgResolutionMinutes: 21.8, slaBreaches: 1 },
    { day: "2026-12-29", orders: 60, revenuePaise: 2660000, refundsPaise: 10000, paymentsOk: 58, paymentsFailed: 2, avgPrepMinutes: 11.9, requests: 12, avgResolutionMinutes: 23.0, slaBreaches: 0 },
    { day: "2026-12-30", orders: 62, revenuePaise: 2760000, refundsPaise: 20000, paymentsOk: 61, paymentsFailed: 1, avgPrepMinutes: 12.1, requests: 15, avgResolutionMinutes: 21.2, slaBreaches: 1 }
  ];

  const isVenue2 = venueId === "venue-2";
  const scaledDays = isVenue2
    ? days.map((d) => ({
        ...d,
        orders: Math.round(d.orders * 0.6),
        revenuePaise: Math.round(d.revenuePaise * 0.6),
        refundsPaise: Math.round(d.refundsPaise * 0.5),
        paymentsOk: Math.round(d.paymentsOk * 0.6),
        paymentsFailed: Math.max(0, d.paymentsFailed - 1),
        requests: Math.round(d.requests * 0.5),
        slaBreaches: 0
      }))
    : days;

  const totalOrders = scaledDays.reduce((a, d) => a + d.orders, 0);
  const totalRevenue = scaledDays.reduce((a, d) => a + d.revenuePaise, 0);
  const totalRefunds = scaledDays.reduce((a, d) => a + d.refundsPaise, 0);
  const totalOk = scaledDays.reduce((a, d) => a + d.paymentsOk, 0);
  const totalFailed = scaledDays.reduce((a, d) => a + d.paymentsFailed, 0);
  const totalRequests = scaledDays.reduce((a, d) => a + d.requests, 0);
  const totalBreaches = scaledDays.reduce((a, d) => a + d.slaBreaches, 0);
  const avgPrep = scaledDays.reduce((a, d) => a + d.avgPrepMinutes, 0) / scaledDays.length;
  const avgRes = scaledDays.reduce((a, d) => a + d.avgResolutionMinutes, 0) / scaledDays.length;

  return {
    from,
    to,
    venueId,
    venueName: isVenue2 ? "Café Aroma — Koramangala" : "Café Aroma — Indiranagar",
    totals: {
      orders: totalOrders,
      revenuePaise: totalRevenue,
      refundsPaise: totalRefunds,
      paymentSuccessRate: totalOk + totalFailed > 0 ? totalOk / (totalOk + totalFailed) : 1,
      avgPrepMinutes: Number(avgPrep.toFixed(1)),
      requests: totalRequests,
      avgResolutionMinutes: Number(avgRes.toFixed(1)),
      slaBreaches: totalBreaches,
      peakActiveSessions: isVenue2 ? 22 : 38,
      ordersTrendPct: isVenue2 ? 6 : 12
    },
    days: scaledDays,
    hourlyOrderAverage: [
      { hour: 9, avg: 3.4 },
      { hour: 12, avg: 6.1 },
      { hour: 13, avg: 7.4 },
      { hour: 16, avg: 4.8 },
      { hour: 19, avg: 8.2 },
      { hour: 21, avg: 5.5 }
    ]
  };
}

export async function handleSprint4MockRequest<T>(
  pathname: string,
  url: URL,
  method: string,
  body: any,
  headers: Headers,
  traceId: string,
  menuItemsProvider: () => MenuItem[]
): Promise<{ handled: boolean; data?: T }> {
  // --- PUBLIC: Stay code verify ---
  if (pathname === "/api/v1/public/stays/verify" && method === "POST") {
    const stayCode = String(body?.stayCode || "").trim();
    const roomId = String(body?.roomId || "room-204");
    const stay = s4.stays.find((st) => st.resourceId === roomId && st.status === "ACTIVE");
    if (!stay) {
      throw new Sprint4MockError({
        status: 409,
        code: "STAY_NOT_ACTIVE",
        message: "This room has no active stay. Please contact reception.",
        traceId
      });
    }
    if (stay.lockedUntil && stay.lockedUntil > Date.now()) {
      throw new Sprint4MockError({
        status: 423,
        code: "STAY_LOCKED",
        message: "Too many tries. Please try again in 15 minutes or ask reception.",
        traceId
      });
    }
    if (stay.lockedUntil && stay.lockedUntil <= Date.now()) {
      stay.lockedUntil = null;
      stay.failedAttempts = 0;
    }
    if (!/^\d{6}$/.test(stayCode)) {
      throw new Sprint4MockError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Enter your 6-digit stay code.",
        traceId
      });
    }
    if (stay.stayCodePlain !== stayCode) {
      stay.failedAttempts += 1;
      if (stay.failedAttempts >= 3) {
        stay.lockedUntil = Date.now() + 15 * 60_000;
        throw new Sprint4MockError({
          status: 423,
          code: "STAY_LOCKED",
          message: "Too many tries. Please try again in 15 minutes or ask reception.",
          traceId
        });
      }
      const left = 3 - stay.failedAttempts;
      throw new Sprint4MockError({
        status: 401,
        code: "STAY_CODE_INVALID",
        message: `That code isn't right. ${left} ${left === 1 ? "try" : "tries"} left.`,
        traceId
      });
    }
    if (stay.activeSessionCount >= 4) {
      throw new Sprint4MockError({
        status: 409,
        code: "STAY_SESSION_LIMIT",
        message: "This room has reached its limit of 4 devices. Please ask reception.",
        traceId
      });
    }
    stay.failedAttempts = 0;
    stay.activeSessionCount += 1;
    s4.activeGuestStayId = stay.stayId;
    s4.activeGuestSessionId = `sess-stay-${generateUuid().slice(0, 8)}`;

    const res: StayVerifyResponse = {
      sessionId: s4.activeGuestSessionId,
      stayId: stay.stayId,
      venueId: stay.venueId,
      venueName: "Grand Aroma Suites — Indiranagar",
      resourceId: stay.resourceId,
      roomName: stay.roomName,
      state: "ACTIVE",
      sessionKind: "STAY",
      checkOutAt: stay.checkOutAt
    };
    return { handled: true, data: res as T };
  }

  // --- CUSTOMER / GUEST: Service catalogue ---
  if (pathname === "/api/v1/customer/service-catalog" && method === "GET") {
    const active = s4.requestTypes
      .filter((rt) => rt.active)
      .sort((a, b) => a.sortOrder - b.sortOrder);
    return { handled: true, data: active as T };
  }

  // --- CUSTOMER / GUEST: List requests ---
  if (pathname === "/api/v1/customer/requests" && method === "GET") {
    const stayId = url.searchParams.get("stayId") || s4.activeGuestStayId;
    const list = s4.requests
      .filter((r) => !stayId || r.stayId === stayId)
      .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime());
    return { handled: true, data: list as T };
  }

  // --- CUSTOMER / GUEST: Create request ---
  if (pathname === "/api/v1/customer/requests" && method === "POST") {
    const idemKey = headers.get("Idempotency-Key") || "";
    if (idemKey && s4.requestIdempotency[idemKey]) {
      return { handled: true, data: s4.requestIdempotency[idemKey] as T };
    }
    const stayId = body?.stayId || s4.activeGuestStayId;
    const stay = s4.stays.find((st) => st.stayId === stayId);
    if (!stay || stay.status !== "ACTIVE") {
      throw new Sprint4MockError({
        status: 409,
        code: "STAY_NOT_ACTIVE",
        message: "Your stay has ended.",
        traceId
      });
    }
    const rt = s4.requestTypes.find((t) => t.id === body?.requestTypeId);
    if (!rt || !rt.active) {
      throw new Sprint4MockError({
        status: 409,
        code: "REQUEST_TYPE_INACTIVE",
        message: "This service is not available right now.",
        traceId
      });
    }
    const note = String(body?.note || "").trim().slice(0, 300);
    const nowIso = new Date().toISOString();
    const assignee = assignLeastLoadedOrRoundRobin(rt.department);
    const req: ServiceRequest = {
      requestId: `req-${generateUuid().slice(0, 8)}`,
      venueId: stay.venueId,
      stayId: stay.stayId,
      roomName: stay.roomName,
      requestTypeId: rt.id,
      typeName: rt.name,
      department: rt.department,
      note: note || undefined,
      status: "NEW",
      priority: "NORMAL",
      dueAt: minsFromNow(rt.slaMinutes),
      slaBreached: false,
      slaBreachedAt: null,
      escalationLevel: 0,
      assignedTeam: rt.department,
      assignedToId: assignee?.userId ?? null,
      assignedToName: assignee?.name ?? null,
      createdAt: nowIso,
      statusChangedAt: nowIso,
      doneAt: null,
      version: 1,
      history: [{ fromStatus: null, toStatus: "NEW", actorType: "GUEST", at: nowIso }]
    };
    s4.requests.unshift(req);
    if (idemKey) s4.requestIdempotency[idemKey] = req;
    return { handled: true, data: req as T };
  }

  // --- CUSTOMER / GUEST: Cancel / Confirm / Reopen ---
  const guestReqActionMatch = pathname.match(/^\/api\/v1\/customer\/requests\/([^/]+)\/(cancel|confirm|reopen)$/);
  if (guestReqActionMatch && method === "POST") {
    const reqId = decodeURIComponent(guestReqActionMatch[1]);
    const action = guestReqActionMatch[2];
    const req = s4.requests.find((r) => r.requestId === reqId);
    if (!req) {
      throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Request not found.", traceId });
    }
    const nowIso = new Date().toISOString();
    if (action === "cancel") {
      if (!["NEW", "ACCEPTED"].includes(req.status)) {
        throw new Sprint4MockError({
          status: 409,
          code: "INVALID_REQUEST_TRANSITION",
          message: "This request can no longer be cancelled.",
          traceId
        });
      }
      req.history.push({ fromStatus: req.status, toStatus: "CANCELLED", actorType: "GUEST", reason: "Cancelled by guest", at: nowIso });
      req.status = "CANCELLED";
      req.cancelReason = "Cancelled by guest";
    } else if (action === "confirm") {
      if (req.status !== "DONE") {
        throw new Sprint4MockError({
          status: 409,
          code: "INVALID_REQUEST_TRANSITION",
          message: "Only completed requests can be confirmed.",
          traceId
        });
      }
      req.history.push({ fromStatus: "DONE", toStatus: "CONFIRMED", actorType: "GUEST", at: nowIso });
      req.status = "CONFIRMED";
    } else if (action === "reopen") {
      if (req.status !== "DONE") {
        throw new Sprint4MockError({
          status: 409,
          code: "INVALID_REQUEST_TRANSITION",
          message: "Only completed requests can be reopened.",
          traceId
        });
      }
      req.history.push({ fromStatus: "DONE", toStatus: "REOPENED", actorType: "GUEST", reason: body?.reason || "Guest requested follow-up", at: nowIso });
      req.status = "REOPENED";
    }
    req.statusChangedAt = nowIso;
    req.version += 1;
    return { handled: true, data: { ...req } as T };
  }

  // --- CUSTOMER / GUEST: Feedback ---
  if (pathname === "/api/v1/customer/feedback" && method === "POST") {
    const rating = Number(body?.rating);
    if (!Number.isInteger(rating) || rating < 1 || rating > 5) {
      throw new Sprint4MockError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Select a rating from 1 to 5.",
        traceId
      });
    }
    const fb: GuestFeedbackResponse = {
      feedbackId: `fb-${generateUuid().slice(0, 8)}`,
      rating,
      comment: String(body?.comment || "").trim().slice(0, 300) || undefined,
      createdAt: new Date().toISOString()
    };
    s4.feedbacks.push(fb);
    return { handled: true, data: fb as T };
  }

  // --- STAFF: Stays (reception) ---
  if (pathname === "/api/v1/staff/rooms" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    const list = s4.rooms.filter((r) => !venueId || r.locationId === venueId);
    return { handled: true, data: list as T };
  }

  if (pathname === "/api/v1/staff/stays" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    const statusFilter = url.searchParams.get("status");
    const list = s4.stays
      .filter((st) => (!venueId || st.venueId === venueId) && (!statusFilter || st.status === statusFilter))
      .map(toPublicStay);
    return { handled: true, data: list as T };
  }

  if (pathname === "/api/v1/staff/stays" && method === "POST") {
    const resourceId = String(body?.resourceId || "");
    const guestName = String(body?.guestName || "").trim();
    const checkInAt = String(body?.checkInAt || "");
    const checkOutAt = String(body?.checkOutAt || "");
    if (!resourceId || !guestName || !checkInAt || !checkOutAt) {
      throw new Sprint4MockError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Room, guest name, check-in and check-out are required.",
        traceId
      });
    }
    if (new Date(checkOutAt).getTime() <= new Date(checkInAt).getTime()) {
      throw new Sprint4MockError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Check-out must be after check-in.",
        traceId
      });
    }
    const existingActive = s4.stays.find((st) => st.resourceId === resourceId && st.status === "ACTIVE");
    if (existingActive) {
      throw new Sprint4MockError({
        status: 409,
        code: "STAY_ALREADY_ACTIVE",
        message: "This room already has an active stay.",
        traceId
      });
    }
    const room = s4.rooms.find((r) => r.id === resourceId);
    const code = String(Math.floor(100000 + Math.random() * 900000));
    const stayId = `stay-${generateUuid().slice(0, 8)}`;
    const newStay: InternalStay = {
      stayId,
      venueId: body?.venueId || room?.locationId || "venue-1",
      resourceId,
      roomName: room?.displayName || "Room",
      guestName,
      bookingRef: String(body?.bookingRef || "").trim() || undefined,
      checkInAt,
      checkOutAt,
      status: "ACTIVE",
      createdAt: new Date().toISOString(),
      endedAt: null,
      openRequestCount: 0,
      activeSessionCount: 0,
      stayCodePlain: code,
      failedAttempts: 0,
      lockedUntil: null
    };
    s4.stays.unshift(newStay);
    if (room) room.status = "OCCUPIED";
    const resp: CreateStayResponse = {
      stayId,
      stayCode: code,
      roomName: newStay.roomName,
      stay: toPublicStay(newStay)
    };
    return { handled: true, data: resp as T };
  }

  const endStayMatch = pathname.match(/^\/api\/v1\/staff\/stays\/([^/]+)\/end$/);
  if (endStayMatch && method === "POST") {
    const stayId = decodeURIComponent(endStayMatch[1]);
    const stay = s4.stays.find((st) => st.stayId === stayId);
    if (!stay) {
      throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Stay not found.", traceId });
    }
    const nowIso = new Date().toISOString();
    stay.status = "ENDED";
    stay.endedAt = nowIso;
    stay.activeSessionCount = 0;
    const room = s4.rooms.find((r) => r.id === stay.resourceId);
    if (room) room.status = "AVAILABLE";

    // BR-S4-02 & TR-4-8: cancel open requests with reason STAY_ENDED
    s4.requests.forEach((r) => {
      if (r.stayId === stayId && ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(r.status)) {
        r.history.push({ fromStatus: r.status, toStatus: "CANCELLED", actorType: "SYSTEM", reason: "STAY_ENDED", at: nowIso });
        r.status = "CANCELLED";
        r.cancelReason = "Cancelled: stay ended";
        r.statusChangedAt = nowIso;
        r.version += 1;
      }
    });
    return { handled: true, data: toPublicStay(stay) as T };
  }

  // --- STAFF: View requests for a stay ---
  if (pathname === "/api/v1/staff/requests" && method === "GET") {
    const stayId = url.searchParams.get("stayId");
    const list = s4.requests.filter((r) => !stayId || r.stayId === stayId);
    return { handled: true, data: list as T };
  }

  // --- STAFF: Request types ---
  if (pathname === "/api/v1/staff/request-types" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    const list = s4.requestTypes
      .filter((rt) => !venueId || rt.venueId === venueId)
      .sort((a, b) => a.sortOrder - b.sortOrder);
    return { handled: true, data: list as T };
  }

  if (pathname === "/api/v1/staff/request-types" && method === "POST") {
    const name = String(body?.name || "").trim();
    const department = String(body?.department || "").trim();
    const slaMinutes = Number(body?.slaMinutes);
    if (name.length < 3 || name.length > 60) {
      throw new Sprint4MockError({ status: 400, code: "VALIDATION_ERROR", message: "Name must be 3 to 60 characters.", traceId });
    }
    if (!Number.isInteger(slaMinutes) || slaMinutes < 5 || slaMinutes > 480) {
      throw new Sprint4MockError({ status: 400, code: "VALIDATION_ERROR", message: "Enter a number from 5 to 480.", traceId });
    }
    const rt: RequestType = {
      id: `rt-${generateUuid().slice(0, 8)}`,
      venueId: body?.venueId || "venue-1",
      code: name.toUpperCase().replace(/[^A-Z0-9]+/g, "_").slice(0, 24),
      name,
      description: String(body?.description || "").trim() || `${department} guest request.`,
      department: department || "Housekeeping",
      slaMinutes,
      active: body?.active !== false,
      sortOrder: s4.requestTypes.length + 1
    };
    s4.requestTypes.push(rt);
    return { handled: true, data: rt as T };
  }

  const rtUpdateMatch = pathname.match(/^\/api\/v1\/staff\/request-types\/([^/]+)$/);
  if (rtUpdateMatch && method === "PUT") {
    const id = decodeURIComponent(rtUpdateMatch[1]);
    const rt = s4.requestTypes.find((r) => r.id === id);
    if (!rt) throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Request type not found.", traceId });
    if (body?.slaMinutes !== undefined) {
      const m = Number(body.slaMinutes);
      if (!Number.isInteger(m) || m < 5 || m > 480) {
        throw new Sprint4MockError({ status: 400, code: "VALIDATION_ERROR", message: "Enter a number from 5 to 480.", traceId });
      }
      rt.slaMinutes = m;
    }
    if (typeof body?.name === "string" && body.name.trim().length >= 3) rt.name = body.name.trim();
    if (typeof body?.description === "string") rt.description = body.description.trim();
    if (typeof body?.department === "string") rt.department = body.department;
    if (typeof body?.active === "boolean") rt.active = body.active;
    return { handled: true, data: { ...rt } as T };
  }

  // --- STAFF: Resource types ---
  if (pathname === "/api/v1/staff/resource-types" && method === "GET") {
    return { handled: true, data: s4.resourceTypes as T };
  }

  if (pathname === "/api/v1/staff/resource-types" && method === "PUT") {
    const updates = Array.isArray(body?.resourceTypes) ? body.resourceTypes : [];
    updates.forEach((u: any) => {
      const target = s4.resourceTypes.find((r) => r.resourceType === (u.resourceType as ResourceTypeKey));
      if (target) {
        if (typeof u.enabled === "boolean") target.enabled = u.enabled;
        if (u.capabilities) {
          target.capabilities = {
            orders: Boolean(u.capabilities.orders),
            requests: Boolean(u.capabilities.requests)
          };
        }
      }
    });
    return { handled: true, data: s4.resourceTypes as T };
  }

  // --- STAFF: Task queue & availability ---
  if (pathname === "/api/v1/staff/tasks" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    const statusFilter = url.searchParams.get("status");
    const tasks = s4.requests
      .filter((r) => (!venueId || r.venueId === venueId) && (!statusFilter || r.status === statusFilter))
      .map(toStaffTask);
    const resp: StaffTaskQueueResponse = {
      onDuty: Boolean(s4.onDutyByStaff["staff-1"]),
      tasks
    };
    return { handled: true, data: resp as T };
  }

  if (pathname === "/api/v1/staff/availability" && method === "PUT") {
    const onDuty = Boolean(body?.onDuty);
    s4.onDutyByStaff["staff-1"] = onDuty;
    return { handled: true, data: { onDuty } as T };
  }

  const taskActionMatch = pathname.match(/^\/api\/v1\/staff\/tasks\/([^/]+)\/(accept|start|complete)$/);
  if (taskActionMatch && method === "POST") {
    const id = decodeURIComponent(taskActionMatch[1]);
    const action = taskActionMatch[2];
    const req = s4.requests.find((r) => r.requestId === id);
    if (!req) throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Task not found.", traceId });
    if (body?.expectedVersion !== undefined && Number(body.expectedVersion) !== req.version) {
      throw new Sprint4MockError({
        status: 409,
        code: "CONFLICT",
        message: "Already handled by someone else.",
        traceId
      });
    }
    const nowIso = new Date().toISOString();
    const map: Record<string, ServiceRequestStatus> = {
      accept: "ACCEPTED",
      start: "IN_PROGRESS",
      complete: "DONE"
    };
    const next = map[action];
    if (action === "accept" && !req.assignedToId) {
      req.assignedToId = "staff-1";
      req.assignedToName = "A. Kumar";
    }
    if (action === "complete") {
      req.doneAt = nowIso;
    }
    req.history.push({ fromStatus: req.status, toStatus: next, actorType: "STAFF", at: nowIso });
    req.status = next;
    req.statusChangedAt = nowIso;
    req.version += 1;
    return { handled: true, data: toStaffTask(req) as T };
  }

  // --- STAFF: SLA board, Reassign, Priority ---
  if (pathname === "/api/v1/staff/sla/board" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    const now = Date.now();
    const openReqs = s4.requests.filter(
      (r) => (!venueId || r.venueId === venueId) && ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(r.status)
    );
    const rows = openReqs
      .map((r) => {
        const remainingMinutes = Math.round((new Date(r.dueAt).getTime() - now) / 60_000);
        let level: SlaLevel = "NONE";
        if (r.escalationLevel >= 2 || remainingMinutes <= -15) level = "ESCALATED_2";
        else if (r.slaBreached || remainingMinutes < 0) level = "BREACHED";
        return {
          requestId: r.requestId,
          room: r.roomName,
          type: r.typeName,
          department: r.department,
          assignedToId: r.assignedToId ?? null,
          assignedTo: r.assignedToName ?? null,
          status: r.status,
          priority: r.priority,
          dueAt: r.dueAt,
          remainingMinutes,
          level,
          note: r.note,
          escalationLevel: r.escalationLevel,
          version: r.version
        };
      })
      .sort((a, b) => a.remainingMinutes - b.remainingMinutes);

    const resp: SlaBoardResponse = {
      tiles: {
        open: rows.length,
        dueSoon: rows.filter((r) => r.remainingMinutes >= 0 && r.remainingMinutes <= 10).length,
        breached: rows.filter((r) => r.remainingMinutes < 0 || r.level !== "NONE").length,
        unassigned: rows.filter((r) => !r.assignedToId).length
      },
      rows
    };
    return { handled: true, data: resp as T };
  }

  if (pathname === "/api/v1/staff/on-duty" && method === "GET") {
    const dept = url.searchParams.get("department");
    const list: OnDutyStaffOption[] = s4.staffDirectory
      .filter((m) => !dept || m.departments.includes(dept))
      .map((m) => ({
        userId: m.userId,
        name: m.name,
        departments: m.departments,
        onDuty: Boolean(s4.onDutyByStaff[m.userId]),
        openTaskCount: s4.requests.filter(
          (r) => r.assignedToId === m.userId && ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(r.status)
        ).length
      }));
    return { handled: true, data: list as T };
  }

  const assignMatch = pathname.match(/^\/api\/v1\/staff\/requests\/([^/]+)\/assign$/);
  if (assignMatch && method === "POST") {
    const reqId = decodeURIComponent(assignMatch[1]);
    const req = s4.requests.find((r) => r.requestId === reqId);
    if (!req) throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Request not found.", traceId });
    const staff = s4.staffDirectory.find((m) => m.userId === body?.userId);
    if (!staff) throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Staff member not found.", traceId });
    req.assignedToId = staff.userId;
    req.assignedToName = staff.name;
    req.version += 1;
    return { handled: true, data: { ...req } as T };
  }

  const priorityMatch = pathname.match(/^\/api\/v1\/staff\/requests\/([^/]+)\/priority$/);
  if (priorityMatch && method === "POST") {
    const reqId = decodeURIComponent(priorityMatch[1]);
    const req = s4.requests.find((r) => r.requestId === reqId);
    if (!req) throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Request not found.", traceId });
    req.priority = (body?.priority as RequestPriority) || "HIGH";
    req.version += 1;
    return { handled: true, data: { ...req } as T };
  }

  // --- STAFF: Automation rules & runs ---
  if (pathname === "/api/v1/staff/automation/rules" && method === "GET") {
    const venueId = url.searchParams.get("venueId");
    const list = s4.automationRules.filter((r) => !venueId || r.locationId === venueId);
    return { handled: true, data: list as T };
  }

  if (pathname === "/api/v1/staff/automation/rules" && method === "POST") {
    const name = String(body?.name || "").trim();
    const trigger = body?.trigger as AutomationTrigger;
    const condition = (body?.condition as AutomationCondition) || null;
    const action = body?.action as AutomationAction;
    if (!name || !trigger || !action?.type) {
      throw new Sprint4MockError({ status: 400, code: "VALIDATION_ERROR", message: "Name, trigger, and action are required.", traceId });
    }
    const allowedActions = ["NOTIFY_ROLE", "SET_PRIORITY", "ASSIGN_DEPARTMENT", "ESCALATE"];
    if (!allowedActions.includes(action.type)) {
      throw new Sprint4MockError({
        status: 422,
        code: "RULE_ACTION_NOT_ALLOWED",
        message: "This automation action is not allowed.",
        traceId
      });
    }
    const newRule: AutomationRule = {
      ruleId: `rule-${generateUuid().slice(0, 8)}`,
      locationId: body?.locationId || "venue-1",
      name,
      trigger,
      condition,
      action,
      enabled: false, // Always created Off per UI/UX 4.5
      createdAt: new Date().toISOString(),
      version: 1,
      lastRun: null
    };
    s4.automationRules.unshift(newRule);
    return { handled: true, data: newRule as T };
  }

  const ruleToggleMatch = pathname.match(/^\/api\/v1\/staff\/automation\/rules\/([^/]+)$/);
  if (ruleToggleMatch && method === "PUT") {
    const id = decodeURIComponent(ruleToggleMatch[1]);
    const rule = s4.automationRules.find((r) => r.ruleId === id);
    if (!rule) throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Rule not found.", traceId });
    if (body?.enabled === true && !rule.enabled) {
      const enabledCount = s4.automationRules.filter((r) => r.locationId === rule.locationId && r.enabled).length;
      if (enabledCount >= 20) {
        throw new Sprint4MockError({
          status: 409,
          code: "RULE_LIMIT_REACHED",
          message: "You can have up to 20 active rules at this location.",
          traceId
        });
      }
    }
    if (typeof body?.enabled === "boolean") rule.enabled = body.enabled;
    if (typeof body?.name === "string" && body.name.trim()) rule.name = body.name.trim();
    rule.version += 1;
    return { handled: true, data: { ...rule } as T };
  }

  const ruleDryRunMatch = pathname.match(/^\/api\/v1\/staff\/automation\/rules\/([^/]+)\/dry-run$/);
  if (ruleDryRunMatch && method === "POST") {
    const id = decodeURIComponent(ruleDryRunMatch[1]);
    const rule = s4.automationRules.find((r) => r.ruleId === id);
    if (!rule) throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Rule not found.", traceId });
    const sampleEvent =
      rule.trigger === "order.placed"
        ? "Order #A-0412 (total ₹6,200)"
        : rule.trigger === "request.sla_breached"
          ? "Room 204 Amenities request (overdue 8 min)"
          : rule.trigger === "payment.failed"
            ? "Payment #P-109 (3rd failed attempt)"
            : rule.trigger === "ticket.late"
              ? "Kitchen ticket #T-88 (waiting 14 min)"
              : "Room 204 Housekeeping request created";
    const nowIso = new Date().toISOString();
    const run: AutomationRun = {
      runId: `run-${generateUuid().slice(0, 8)}`,
      ruleId: rule.ruleId,
      ruleName: rule.name,
      sourceEventId: `dry-${generateUuid().slice(0, 6)}`,
      trigger: rule.trigger,
      outcome: "DRY_RUN",
      detail: `This rule would run for: ${sampleEvent}`,
      ranAt: nowIso
    };
    s4.automationRuns.unshift(run);
    rule.lastRun = { at: nowIso, outcome: "DRY_RUN" };
    return { handled: true, data: run as T };
  }

  if (pathname === "/api/v1/staff/automation/runs" && method === "GET") {
    return { handled: true, data: s4.automationRuns as T };
  }

  // --- STAFF: Reports & Command Centre ---
  if (pathname === "/api/v1/staff/reports/summary" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const from = url.searchParams.get("from") || "2026-12-24";
    const to = url.searchParams.get("to") || "2026-12-30";
    return { handled: true, data: buildReportSummary(venueId, from, to) as T };
  }

  if (pathname === "/api/v1/staff/reports/export.csv" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const from = url.searchParams.get("from") || "2026-12-24";
    const to = url.searchParams.get("to") || "2026-12-30";
    const summary = buildReportSummary(venueId, from, to);
    const header = "day,venue,orders,revenue_paise,refunds_paise,payments_ok,payments_failed,avg_prep_minutes,requests,avg_resolution_minutes,sla_breaches";
    const lines = summary.days.map(
      (d) =>
        `${d.day},"${summary.venueName}",${d.orders},${d.revenuePaise},${d.refundsPaise},${d.paymentsOk},${d.paymentsFailed},${d.avgPrepMinutes},${d.requests},${d.avgResolutionMinutes},${d.slaBreaches}`
    );
    return { handled: true, data: { filename: `venue-nexus-report-${from}-to-${to}.csv`, csv: [header, ...lines].join("\n") } as T };
  }

  if (pathname === "/api/v1/staff/command-centre" && method === "GET") {
    const openV1 = s4.requests.filter((r) => r.venueId === "venue-1" && ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(r.status)).length;
    const breachV1 = s4.requests.filter((r) => r.venueId === "venue-1" && r.slaBreached && ["NEW", "ACCEPTED", "IN_PROGRESS", "REOPENED"].includes(r.status)).length;
    const resp: CommandCentreResponse = {
      updatedAt: new Date().toISOString(),
      locations: [
        {
          locationId: "venue-1",
          name: "Café Aroma — Indiranagar",
          ordersToday: 62,
          revenueTodayPaise: 2760000,
          openRequests: openV1,
          slaBreaches: breachV1,
          failedPayments: 1,
          pendingRefunds: 1,
          status: breachV1 > 0 ? "ATTENTION" : "NORMAL"
        },
        {
          locationId: "venue-2",
          name: "Café Aroma — Koramangala",
          ordersToday: 37,
          revenueTodayPaise: 1656000,
          openRequests: 1,
          slaBreaches: 0,
          failedPayments: 0,
          pendingRefunds: 0,
          status: "NORMAL"
        }
      ]
    };
    return { handled: true, data: resp as T };
  }

  // --- STAFF: Assignment rule, Retention, Audit verify ---
  if (pathname === "/api/v1/staff/settings/assignment-rule" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    return { handled: true, data: { assignmentRule: s4.assignmentRuleByVenue[venueId] || "LEAST_LOADED" } as T };
  }

  if (pathname === "/api/v1/staff/settings/assignment-rule" && method === "PUT") {
    const venueId = String(body?.venueId || "venue-1");
    const rule: AssignmentRule = body?.assignmentRule === "ROUND_ROBIN" ? "ROUND_ROBIN" : "LEAST_LOADED";
    s4.assignmentRuleByVenue[venueId] = rule;
    return { handled: true, data: { assignmentRule: rule } as T };
  }

  if (pathname === "/api/v1/staff/settings/retention" && method === "GET") {
    return { handled: true, data: { ...s4.retention } as T };
  }

  if (pathname === "/api/v1/staff/settings/retention" && method === "PUT") {
    const otpDays = Number(body?.otpDays);
    const sessionPiiDays = Number(body?.sessionPiiDays);
    const feedbackDays = Number(body?.feedbackDays);
    if (otpDays < 1 || sessionPiiDays < 7 || feedbackDays < 30) {
      throw new Sprint4MockError({
        status: 400,
        code: "VALIDATION_ERROR",
        message: "Enter valid retention periods (OTP ≥ 1, session PII ≥ 7, feedback ≥ 30 days).",
        traceId
      });
    }
    s4.retention = { otpDays, sessionPiiDays, feedbackDays };
    return { handled: true, data: { ...s4.retention } as T };
  }

  if (pathname === "/api/v1/platform/audit/verify" && method === "GET") {
    s4.auditResult = {
      ...s4.auditResult,
      status: "OK",
      verifiedAt: new Date().toISOString()
    };
    return { handled: true, data: { ...s4.auditResult } as T };
  }

  // --- AI Flags (override Sprint 3 to include ai.services_chat + lastEvaluation) ---
  if (pathname === "/api/v1/staff/ai/flags" && method === "GET") {
    const locId = url.searchParams.get("locationId");
    const list = locId ? s4.aiFlags.filter((f) => f.locationId === locId) : s4.aiFlags;
    return { handled: true, data: list as T };
  }

  if (pathname === "/api/v1/staff/ai/flags" && method === "PUT") {
    const loc = s4.aiFlags.find((f) => f.locationId === body?.locationId);
    if (!loc) throw new Sprint4MockError({ status: 404, code: "NOT_FOUND", message: "Location not found.", traceId });
    const flag = body?.flag as AiFlagKey;
    if (flag in loc.flags) {
      loc.flags[flag] = Boolean(body?.enabled);
      loc.changedBy = "Yuvan Nandan";
      loc.changedAt = new Date().toISOString();
    }
    return { handled: true, data: { ...loc, flags: { ...loc.flags } } as T };
  }

  // --- AI Recommendations & Assistant ---
  if (pathname === "/api/v1/customer/ai/recommendations" && method === "GET") {
    const venueId = url.searchParams.get("venueId") || "venue-1";
    const loc = s4.aiFlags.find((f) => f.locationId === venueId);
    const enabled = Boolean(loc?.flags["ai.recommendations"]);
    const items = enabled
      ? menuItemsProvider()
          .filter((m) => m.venueId === venueId && m.available)
          .slice(0, 4)
      : [];
    const resp: AiRecommendationsResponse = { enabled, items, label: "AI-generated" };
    return { handled: true, data: resp as T };
  }

  if (pathname === "/api/v1/customer/ai/chat" && method === "POST") {
    const venueId = String(body?.venueId || "venue-1");
    const scope: "MENU" | "SERVICES" = body?.scope === "SERVICES" ? "SERVICES" : "MENU";
    const flagKey: AiFlagKey = scope === "SERVICES" ? "ai.services_chat" : "ai.chat";
    const loc = s4.aiFlags.find((f) => f.locationId === venueId);
    if (!loc?.flags[flagKey]) {
      throw new Sprint4MockError({
        status: 503,
        code: "AI_DISABLED",
        message: "Assistant is currently switched off for this location.",
        traceId
      });
    }
    const resp = evaluateAiQuery(String(body?.question || ""), scope);
    return { handled: true, data: resp as T };
  }

  return { handled: false };
}

export { Sprint4MockError };
