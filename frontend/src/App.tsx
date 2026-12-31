import { useEffect, useState } from "react";
import CustomerPortal from "./features/customer/CustomerPortal";
import Login from "./components/Login.jsx";
import Dashboard from "./components/Dashboard.jsx";
import {
  getCurrentUser,
  logout
} from "./features/shared/apiClient.js";

interface AppUser {
  id?: string;
  name?: string;
  full_name?: string;
  email?: string;
  roles?: string[];
  venueIds?: string[];
}
type Experience = "workspace" | "customer";

const CUSTOMER_DEMO_ENABLED =
  import.meta.env.MODE === "test" ||
  import.meta.env.VITE_USE_MOCK_API === "true";

function getInitialExperience(): Experience {
  return /^\/t\/[^/]+\/?$/.test(window.location.pathname) ||
    new URLSearchParams(window.location.search).get("experience") === "customer"
    ? "customer"
    : "workspace";
}

export default function App() {
  const [user, setUser] = useState<AppUser | null>(null);
  const [experience, setExperience] = useState<Experience>(getInitialExperience);
  const [checkingSession, setCheckingSession] = useState(
    () => getInitialExperience() !== "customer"
  );

  useEffect(() => {
    if (getInitialExperience() === "customer") return;

    let active = true;
    getCurrentUser()
      .then((currentUser) => {
        if (active) setUser(currentUser);
      })
      .catch(() => {
        if (active) setUser(null);
      })
      .finally(() => {
        if (active) setCheckingSession(false);
      });

    const onAuthExpired = () => setUser(null);
    window.addEventListener("vn:auth-expired", onAuthExpired);
    return () => {
      active = false;
      window.removeEventListener("vn:auth-expired", onAuthExpired);
    };
  }, []);

  async function handleLogout() {
    try {
      await logout();
    } finally {
      setUser(null);
    }
  }

  if (experience === "customer") {
    return (
      <div className="vn-root vn-customer-experience">
        <header className="vn-customer-experience-header">
          <div className="vn-mode-brand">
            <span className="brand-mark small" aria-hidden="true">VN</span>
            <span className="vn-mode-brand-copy">
              <strong>Venue Nexus</strong>
              <span className="vn-mode-label">CUSTOMER PORTAL</span>
            </span>
          </div>
          <button
            type="button"
            className="secondary-button vn-touch-target"
            onClick={() => {
              window.history.replaceState({}, "", "/");
              setExperience("workspace");
            }}
          >
            Back to workspace
          </button>
        </header>
        <CustomerPortal />
      </div>
    );
  }

  if (checkingSession) {
    return <div className="loading-screen">Checking your session…</div>;
  }

  return (
    user
      ? (
        <Dashboard
          user={user}
          onLogout={handleLogout}
          onOpenCustomerPortal={
            CUSTOMER_DEMO_ENABLED ? () => setExperience("customer") : undefined
          }
        />
      )
      : (
        <Login
          onLogin={setUser}
        />
      )
  );
}
