import { getNavItems } from "../navigation";
import Icon from "./Icon";

export default function Sidebar({ roles = [], activePage, user, onNavigate, onLogout }) {
  const items = getNavItems(roles);
  const displayName = user?.name || user?.full_name || user?.email || "Signed in";
  const initials = displayName
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0])
    .join("")
    .toUpperCase();
  const roleLabel = roles[0]?.replace(/_/g, " ") || "Member";

  return (
    <aside className="sidebar">
      <div className="sidebar-brand">
        <span className="brand-mark small">VN</span>
        <span className="brand-word">Venue<br />Nexus</span>
      </div>
      <nav aria-label="Main navigation">
        {items.map((item) => (
          <button key={item.label}
            className={`nav-item ${activePage === item.label ? "selected" : ""}`}
            aria-current={activePage === item.label ? "page" : undefined}
            title={item.label}
            onClick={() => onNavigate(item.label)}>
            <Icon name={item.icon} />
            <span className="nav-label-full">{item.label}</span>
            <span className="nav-label-short" aria-hidden="true">
              {item.shortLabel || item.label}
            </span>
          </button>
        ))}
      </nav>
      <div className="sidebar-account">
      <div className="sidebar-account-user">
        <span className="sidebar-avatar" aria-hidden="true">{initials}</span>
        <span className="sidebar-account-copy">
          <strong title={displayName}>{displayName}</strong>
          <span>{roleLabel}</span>
        </span>
      </div>
      <button
        type="button"
        className="sidebar-logout"
        aria-label="Log out"
        title="Log out"
        onClick={onLogout}
      >
        <Icon name="logout" />
        <span className="sidebar-logout-label">Log out</span>
      </button>
      </div>
    </aside>
  );
}
