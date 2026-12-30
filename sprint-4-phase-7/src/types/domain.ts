export type UserRole =
  | "STAFF"
  | "SUPERVISOR"
  | "VENUE_MANAGER"
  | "TENANT_ADMIN"
  | "PLATFORM_ADMIN";

export interface StaffUser {
  id: string;
  name: string;
  email: string;
  roles: UserRole[];
  venueIds: string[];
}

export interface VenueLocation {
  id: string;
  name: string;
  timezone: string;
  currency: string;
  status: "ACTIVE" | "SUSPENDED";
}

export type ResourceStatus = "AVAILABLE" | "OCCUPIED" | "OUT_OF_SERVICE";
export type QrStatus = "NONE" | "ACTIVE" | "REVOKED";

export interface VenueTableResource {
  id: string;
  locationId: string;
  code: string;
  displayName: string;
  type: "TABLE" | "ROOM" | "COUNTER" | "SEAT" | "DESK" | "BED" | "EQUIPMENT" | "OTHER";
  spaceName?: string;
  departmentName?: string;
  status: ResourceStatus;
  qrStatus: QrStatus;
  qrVersion: number | null;
  qrIssuedAt?: string | null;
}

export interface QrIssueResult {
  resourceId: string;
  qrVersion: number;
  qrUrl: string;
  svg: string;
  pngBase64?: string | null;
  issuedAt: string;
}

export interface QrPrintSheetResult {
  resourceId: string;
  presignedUrl: string;
  expiresAt: string;
  format: "PDF" | "PNG";
  venueName: string;
  tableName: string;
  qrSvg: string;
}

export type SessionEndReason = "MANUAL" | "IDLE" | "REJECTED" | "REVOKED" | "PAID";
export type CustomerSessionState =
  | "PENDING_STAFF_CONFIRMATION"
  | "ACTIVE"
  | "ENDED_MANUAL"
  | "ENDED_PAID"
  | "EXPIRED"
  | "REVOKED";

export interface CustomerSession {
  sessionId: string;
  venueId: string;
  venueName: string;
  resourceId: string;
  resourceName: string;
  state: CustomerSessionState;
  idleExpiresInSeconds: number;
  cutoffPassed?: boolean;
}

export interface MenuItem {
  id: string;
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

export interface MenuResponse {
  venueName: string;
  resourceName: string;
  categories: string[];
  items: MenuItem[];
  suggestedItems: MenuItem[]; // Reserved slot for Sprint 4
}

export interface CartItem {
  menuItemId: string;
  name: string;
  unitPricePaise: number;
  quantity: number;
  notes: string;
  available: boolean;
  lineTotalPaise: number;
}

export interface CartResponse {
  sessionId: string;
  items: CartItem[];
  totalPaise: number;
  currency: "INR";
  notices: CartNotice[];
}

export interface CartNotice {
  code: "ITEM_REMOVED_UNAVAILABLE" | "PRICE_CHANGED";
  message: string;
  itemName?: string;
}

export interface OrderItemSnapshot {
  id: string;
  menuItemId: string;
  nameSnapshot: string;
  unitPricePaise: number;
  quantity: number;
  notes?: string;
}

export interface CustomerOrder {
  orderId: string;
  orderNumber: string;
  status: "PLACED" | "ACCEPTED" | "PREPARING" | "READY" | "COMPLETED" | "CANCELLED";
  totalPaise: number;
  currency: "INR";
  placedAt: string;
  items: OrderItemSnapshot[];
}

export type PendingActivationStatus = "REQUESTED" | "EXPIRED" | "ALREADY_HANDLED";

export interface PendingTableActivation {
  sessionId: string;
  venueId: string;
  resourceId: string;
  tableName: string;
  requestedAt: string;
  maskedMobile: string;
  status: PendingActivationStatus;
  version: number;
  handledReason?: string;
}

export type RejectReason = "WRONG_TABLE" | "NOT_PRESENT" | "OTHER";

export interface ApiErrorData {
  status: number;
  code: string;
  message: string;
  path?: string;
  traceId?: string;
  details?: Array<{ field: string; issue: string }>;
}

// --- Sprint 3 Phase 7: Staff Operations, Payments, Refunds & AI ---

export type OrderStatus =
  | "PLACED"
  | "ACCEPTED"
  | "PREPARING"
  | "READY"
  | "SERVED"
  | "COMPLETED"
  | "REJECTED"
  | "CANCELLED";

export type PaymentStatus = "CREATED" | "PROCESSING" | "PAID" | "FAILED" | "CANCELLED";
export type DerivedOrderPaymentStatus = "UNPAID" | "PROCESSING" | "PAID";
export type TicketStatus = "NEW" | "PREPARING" | "READY" | "CANCELLED";
export type RefundStatus =
  | "REQUESTED"
  | "APPROVED"
  | "REJECTED"
  | "PROCESSING"
  | "COMPLETED"
  | "FAILED";

export type PaymentMethod = "UPI" | "CARD" | "CASH" | "OTHER";
export type OfflineSettlementMethod = "CASH" | "CARD" | "UPI" | "OTHER";

export interface AiSuggestionChip {
  id: string;
  priority: "normal" | "high";
  reason: string;
  suggestedDepartments?: string[];
  accepted: boolean | null;
}

export interface StaffOrderItem {
  id: string;
  name: string;
  quantity: number;
  notes?: string;
  department: string;
  unitPricePaise?: number;
}

export interface StaffOrderSummary {
  orderId: string;
  orderNumber: string;
  sessionId: string;
  venueId: string;
  resourceName: string;
  status: OrderStatus;
  paymentStatus: DerivedOrderPaymentStatus;
  totalPaise: number;
  currency: "INR";
  placedAt: string;
  updatedAt: string;
  version: number;
  handledState?: "ALREADY_HANDLED" | "CANCELLED_BY_CUSTOMER" | null;
  items: StaffOrderItem[];
  aiSuggestion?: AiSuggestionChip | null;
}

export interface OrderStatusHistoryEntry {
  from: OrderStatus | null;
  to: OrderStatus;
  actorType: "CUSTOMER" | "STAFF" | "SYSTEM";
  actorName?: string;
  reason: string | null;
  at: string;
}

export interface OrderTicketSummary {
  ticketId: string;
  department: string;
  status: TicketStatus;
  updatedAt?: string;
}

export interface StaffOrderDetail {
  orderId: string;
  orderNumber: string;
  sessionId: string;
  venueId: string;
  resource: string;
  status: OrderStatus;
  totalPaise: number;
  currency: "INR";
  placedAt: string;
  version: number;
  items: StaffOrderItem[];
  tickets: OrderTicketSummary[];
  history: OrderStatusHistoryEntry[];
  payment: {
    status: DerivedOrderPaymentStatus;
    paymentId: string | null;
    amountPaise?: number;
  };
  aiSuggestion: AiSuggestionChip | null;
}

export interface DepartmentQueueTicket {
  ticketId: string;
  orderId: string;
  orderNumber: string;
  department: string;
  status: TicketStatus;
  resourceName: string;
  createdAt: string;
  statusChangedAt: string;
  ageMinutes: number;
  late: boolean;
  version: number;
  items: Array<{
    name: string;
    quantity: number;
    notes?: string;
  }>;
  aiSuggestion?: AiSuggestionChip | null;
}

export interface RecentlyCancelledOrder {
  orderId: string;
  orderNumber: string;
  resourceName: string;
  cancelledAt: string;
}

export interface DepartmentQueueResponse {
  departments: string[];
  assignedDepartments: string[];
  aiRoutingEnabled: boolean;
  tickets: DepartmentQueueTicket[];
  recentlyCancelled: RecentlyCancelledOrder[];
}

export interface PaymentTimelineEntry {
  status: PaymentStatus;
  at: string;
  note?: string;
}

export interface StaffPaymentSummary {
  paymentId: string;
  sessionId: string;
  venueId: string;
  resourceName: string;
  provider: "RAZORPAY" | "FAKE" | "OFFLINE";
  method: PaymentMethod | null;
  amountPaise: number;
  refundedPaise: number;
  currency: "INR";
  status: PaymentStatus;
  needsReview: boolean;
  reviewNote?: string | null;
  createdAt: string;
  paidAt: string | null;
  statusChangedAt: string;
  olderThan10Min: boolean;
  receiptId?: string | null;
  receiptNo?: string | null;
}

export interface StaffPaymentDetail extends StaffPaymentSummary {
  maskedReference?: string | null;
  offlineReference?: string | null;
  offlineReason?: string | null;
  orderLinks: Array<{
    orderId: string;
    orderNumber: string;
    amountPaise: number;
  }>;
  receipts: Array<{
    receiptId: string;
    receiptNo: string;
    kind: "PAYMENT" | "REFUND";
    issuedAt: string;
    downloadUrl: string;
    expiresInSeconds: number;
  }>;
  refunds: StaffRefundSummary[];
  timeline: PaymentTimelineEntry[];
}

export interface RefundTimelineEntry {
  status: RefundStatus;
  at: string;
  actorName?: string;
  note?: string | null;
}

export interface StaffRefundSummary {
  refundId: string;
  paymentId: string;
  venueId: string;
  resourceName: string;
  amountPaise: number;
  currency: "INR";
  reason: string;
  status: RefundStatus;
  requestedBy: string;
  requestedByName: string;
  decidedBy?: string | null;
  decidedByName?: string | null;
  decisionNote?: string | null;
  failureReason?: string | null;
  requestedAt: string;
  decidedAt?: string | null;
  completedAt?: string | null;
  receiptId?: string | null;
  receiptNo?: string | null;
}

export interface StaffRefundDetail extends StaffRefundSummary {
  paymentAmountPaise: number;
  paymentMethod: PaymentMethod | null;
  receiptUrl?: string | null;
  timeline: RefundTimelineEntry[];
}

export type AssignmentRule = "LEAST_LOADED" | "ROUND_ROBIN";

export interface LocationSettings {
  locationId: string;
  paymentMode: "PAY_ANY_TIME" | "PAY_BEFORE_ACCEPT";
  offlineSettlementEnabled: boolean;
  refundWindowDays: number;
  autoLogoutTrigger: "TRANSACTION_COMPLETE" | "ORDER_PLACED";
  orderCutoffRule: "UNTIL_ACCEPTED";
  assignmentRule?: AssignmentRule;
}

export interface OpenBillSession {
  sessionId: string;
  venueId: string;
  resourceName: string;
  outstandingPaise: number;
  paidPaise: number;
  currency: "INR";
  hasProcessingPayment: boolean;
}

export interface StaffNotification {
  id: string;
  venueId: string;
  kind: "NEW_ORDER" | "TICKET_READY" | "PAYMENT_FAILED" | "REFUND_PENDING" | "NEEDS_REVIEW";
  refId: string;
  text: string;
  createdAt: string;
  read: boolean;
}

// --- Sprint 3 Phase 7.4 & 7.5: Recovery, Live Ops, Staff Departments, AI Flags & Stock ---

export type AttentionItemKind =
  | "PAYMENT_NEEDS_REVIEW"
  | "PAYMENT_STALE_PROCESSING"
  | "REFUND_FAILED"
  | "TICKET_STUCK"
  | "RECONCILIATION_MISMATCH";

export type RecoveryActionType =
  | "REVERIFY_PAYMENT"
  | "RESEND_RECEIPT"
  | "RESET_TICKET"
  | "CLOSE_TABLE";

export interface AttentionItem {
  id: string;
  kind: AttentionItemKind;
  title: string;
  subtitle: string;
  resourceName: string;
  ageMinutes: number;
  refId: string;
  sessionId?: string | null;
  receiptId?: string | null;
  allowedActions: RecoveryActionType[];
}

export interface ReconciliationRunSummary {
  id: string;
  runDate: string;
  status: "RUNNING" | "OK" | "MISMATCH" | "FAILED";
  checkedCount: number;
  mismatchCount: number;
  startedAt: string;
  finishedAt: string | null;
  details: Array<{
    paymentId?: string;
    resourceName?: string;
    issue: string;
  }>;
}

export interface RecoveryAuditEntry {
  id: string;
  action: RecoveryActionType | "RUN_RECONCILIATION";
  targetLabel: string;
  reason: string;
  actorName: string;
  at: string;
}

export interface OpsAttentionResponse {
  items: AttentionItem[];
  lastReconciliation: ReconciliationRunSummary | null;
  history: RecoveryAuditEntry[];
}

export interface LiveOpsMetrics {
  venueId: string;
  openTables: number;
  pendingConfirmations: number;
  ordersPlaced: number;
  ordersPreparing: number;
  ordersReady: number;
  lateTickets: number;
  unpaidTotalPaise: number;
  paidTodayPaise: number;
  failedPaymentsToday: number;
  refundsWaitingApproval: number;
  needsReviewCount: number;
  updatedAt: string;
}

export interface StaffMemberSummary {
  id: string;
  name: string;
  email: string;
  roles: UserRole[];
  departments: string[];
}

export type AiFlagKey = "ai.routing" | "ai.recommendations" | "ai.chat" | "ai.services_chat";

export interface AiEvaluationRecord {
  decision: "RELEASE_ON" | "RELEASE_FLAGGED_OFF" | "NOT_RELEASED";
  date: string;
  summary: string;
}

export interface LocationAiFlags {
  locationId: string;
  locationName: string;
  flags: Record<AiFlagKey, boolean>;
  changedBy: string | null;
  changedAt: string | null;
  lastEvaluation?: AiEvaluationRecord;
}

export interface StockLevelEntry {
  menuItemId: string;
  quantity: number | null; // null = unlimited
}

// --- Sprint 4 Phase 7: Hotel Vertical, Task Queue, SLA, Automation, Reports, Settings & AI ---

export type ResourceTypeKey = "TABLE" | "ROOM" | "COUNTER" | "SEAT";

export interface ResourceTypeConfig {
  tenantId?: string;
  resourceType: ResourceTypeKey;
  label: string;
  enabled: boolean;
  capabilities: {
    orders: boolean;
    requests: boolean;
  };
  activeResourceCount: number;
}

export type StayStatus = "ACTIVE" | "ENDED";

export interface StayRecord {
  stayId: string;
  venueId: string;
  resourceId: string;
  roomName: string;
  guestName: string;
  bookingRef?: string;
  checkInAt: string;
  checkOutAt: string;
  status: StayStatus;
  createdAt: string;
  endedAt?: string | null;
  openRequestCount: number;
  activeSessionCount: number;
}

export interface CreateStayInput {
  venueId: string;
  resourceId: string;
  guestName: string;
  bookingRef?: string;
  checkInAt: string;
  checkOutAt: string;
}

export interface CreateStayResponse {
  stayId: string;
  stayCode: string;
  roomName: string;
  stay: StayRecord;
}

export interface StayVerifyResponse {
  sessionId: string;
  stayId: string;
  venueId: string;
  venueName: string;
  resourceId: string;
  roomName: string;
  state: CustomerSessionState;
  sessionKind: "STAY";
  checkOutAt: string;
}

export interface RequestType {
  id: string;
  venueId: string;
  code: string;
  name: string;
  description: string;
  department: string;
  slaMinutes: number;
  active: boolean;
  sortOrder: number;
}

export type ServiceRequestStatus =
  | "NEW"
  | "ACCEPTED"
  | "IN_PROGRESS"
  | "DONE"
  | "CONFIRMED"
  | "REOPENED"
  | "CANCELLED";

export type RequestPriority = "NORMAL" | "HIGH";

export interface RequestHistoryEntry {
  fromStatus: ServiceRequestStatus | null;
  toStatus: ServiceRequestStatus;
  actorType: "GUEST" | "STAFF" | "SYSTEM";
  reason?: string | null;
  at: string;
}

export interface ServiceRequest {
  requestId: string;
  venueId: string;
  stayId: string;
  roomName: string;
  requestTypeId: string;
  typeName: string;
  department: string;
  note?: string;
  status: ServiceRequestStatus;
  priority: RequestPriority;
  dueAt: string;
  slaBreached: boolean;
  slaBreachedAt?: string | null;
  escalationLevel: number;
  assignedTeam: string;
  assignedToId?: string | null;
  assignedToName?: string | null;
  createdAt: string;
  statusChangedAt: string;
  doneAt?: string | null;
  version: number;
  history: RequestHistoryEntry[];
  cancelReason?: string | null;
}

export interface StaffTaskItem {
  taskId: string;
  stayId: string;
  venueId: string;
  room: string;
  type: string;
  department: string;
  note?: string;
  status: ServiceRequestStatus;
  priority: RequestPriority;
  dueAt: string;
  overdue: boolean;
  slaBreached: boolean;
  assignedToId: string | null;
  assignedToName: string | null;
  assignedToMe: boolean;
  unassigned: boolean;
  createdAt: string;
  statusChangedAt: string;
  version: number;
}

export interface StaffTaskQueueResponse {
  onDuty: boolean;
  tasks: StaffTaskItem[];
}

export type SlaLevel = "NONE" | "BREACHED" | "ESCALATED_2";

export interface SlaBoardRow {
  requestId: string;
  room: string;
  type: string;
  department: string;
  assignedToId: string | null;
  assignedTo: string | null;
  status: ServiceRequestStatus;
  priority: RequestPriority;
  dueAt: string;
  remainingMinutes: number;
  level: SlaLevel;
  note?: string;
  escalationLevel: number;
  version: number;
}

export interface SlaBoardResponse {
  tiles: {
    open: number;
    dueSoon: number;
    breached: number;
    unassigned: number;
  };
  rows: SlaBoardRow[];
}

export interface OnDutyStaffOption {
  userId: string;
  name: string;
  departments: string[];
  openTaskCount: number;
  onDuty: boolean;
}

export type AutomationTrigger =
  | "order.placed"
  | "ticket.late"
  | "payment.failed"
  | "request.created"
  | "request.sla_breached";

export type AutomationConditionOp = "eq" | "gt" | "lt" | "in";

export type AutomationActionType =
  | "NOTIFY_ROLE"
  | "SET_PRIORITY"
  | "ASSIGN_DEPARTMENT"
  | "ESCALATE";

export interface AutomationCondition {
  field: string;
  op: AutomationConditionOp;
  value: string | number;
}

export interface AutomationAction {
  type: AutomationActionType;
  role?: UserRole;
  department?: string;
  priority?: RequestPriority;
}

export interface AutomationRule {
  ruleId: string;
  locationId: string;
  name: string;
  trigger: AutomationTrigger;
  condition: AutomationCondition | null;
  action: AutomationAction;
  enabled: boolean;
  createdAt: string;
  version: number;
  lastRun: { at: string; outcome: "MATCHED" | "SKIPPED" | "FAILED" | "DRY_RUN" } | null;
}

export interface AutomationRun {
  runId: string;
  ruleId: string;
  ruleName: string;
  sourceEventId: string;
  trigger: AutomationTrigger;
  outcome: "MATCHED" | "SKIPPED" | "FAILED" | "DRY_RUN";
  detail: string;
  ranAt: string;
}

export interface ReportTotals {
  orders: number;
  revenuePaise: number;
  refundsPaise: number;
  paymentSuccessRate: number;
  avgPrepMinutes: number;
  requests: number;
  avgResolutionMinutes: number;
  slaBreaches: number;
  peakActiveSessions: number;
  ordersTrendPct?: number;
}

export interface ReportDayRow {
  day: string;
  orders: number;
  revenuePaise: number;
  refundsPaise: number;
  paymentsOk: number;
  paymentsFailed: number;
  avgPrepMinutes: number;
  requests: number;
  avgResolutionMinutes: number;
  slaBreaches: number;
}

export interface HourlyOrderAverage {
  hour: number;
  avg: number;
}

export interface ReportSummaryResponse {
  from: string;
  to: string;
  venueId: string;
  venueName: string;
  totals: ReportTotals;
  days: ReportDayRow[];
  hourlyOrderAverage: HourlyOrderAverage[];
}

export interface CommandCentreLocationRow {
  locationId: string;
  name: string;
  ordersToday: number;
  revenueTodayPaise: number;
  openRequests: number;
  slaBreaches: number;
  failedPayments: number;
  pendingRefunds: number;
  status: "NORMAL" | "ATTENTION";
}

export interface CommandCentreResponse {
  updatedAt: string;
  locations: CommandCentreLocationRow[];
}

export interface RetentionSettings {
  otpDays: number;
  sessionPiiDays: number;
  feedbackDays: number;
}

export interface AuditVerifyResult {
  status: "OK" | "BROKEN";
  checked: number;
  firstBrokenSequence: number | null;
  verifiedAt: string;
  lastScheduledAt?: string | null;
}

export interface GuestFeedbackResponse {
  feedbackId: string;
  rating: number;
  comment?: string;
  createdAt: string;
}

export interface AiChatResponse {
  answer: string;
  refused: boolean;
  label: "AI-generated";
  scope: "MENU" | "SERVICES";
}

export interface AiRecommendationsResponse {
  enabled: boolean;
  items: MenuItem[];
  label: "AI-generated";
}
