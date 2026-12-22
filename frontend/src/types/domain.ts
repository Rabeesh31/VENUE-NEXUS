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
