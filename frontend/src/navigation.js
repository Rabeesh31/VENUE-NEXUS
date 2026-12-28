// Single source of truth for sidebar and workspace navigation.
export const NAV_ITEMS = [
  { label: "Overview", shortLabel: "Home", icon: "grid", blurb: "Your workspace at a glance",
    roles: ["user", "admin", "staff", "supervisor", "venue_manager", "tenant_admin", "platform_admin"] },
  { label: "Space Hierarchy", shortLabel: "Spaces", icon: "layers", blurb: "Buildings, floors and zones",
    roles: ["admin", "venue_manager", "tenant_admin"] },
  { label: "Departments", shortLabel: "Teams", icon: "people", blurb: "Teams that run each space",
    roles: ["admin", "venue_manager", "tenant_admin"] },
  { label: "Resources", shortLabel: "Assets", icon: "box", blurb: "Register and track physical assets",
    roles: ["user", "admin", "staff", "supervisor", "venue_manager", "tenant_admin"] },
  { label: "QR Management", shortLabel: "QR", icon: "qr", blurb: "Issue, print, revoke and reissue QR tags",
    roles: ["admin", "venue_manager", "tenant_admin", "supervisor"] },
  { label: "Locations", shortLabel: "Sites", icon: "pin", blurb: "Sites your organisation operates",
    roles: ["admin", "venue_manager", "tenant_admin"] },
  { label: "Organisations", shortLabel: "Orgs", icon: "building", blurb: "Organisations under your tenant",
    roles: ["admin", "tenant_admin"] },
  { label: "Staff Management", shortLabel: "Staff", icon: "people", blurb: "Manage staff access and roles",
    roles: ["admin", "venue_manager", "tenant_admin"] },
  { label: "Venue Operations", shortLabel: "Operations", icon: "grid", blurb: "Guest check-ins, tables and menu catalogue",
    roles: ["staff", "supervisor", "venue_manager", "tenant_admin"] },
  { label: "Tenants", shortLabel: "Tenants", icon: "key", blurb: "Platform-wide tenant control",
    roles: ["admin", "platform_admin"] }
];

export function getNavItems(roles = []) {
  const normalized = roles.map((role) => String(role).toLowerCase());
  return NAV_ITEMS.filter((item) => item.roles.some((role) => normalized.includes(role)));
}

