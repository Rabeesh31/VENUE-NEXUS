interface DashboardUser {
  id?: string;
  name?: string;
  full_name?: string;
  email?: string;
  roles?: string[];
  venueIds?: string[];
}

interface DashboardProps {
  user: DashboardUser;
  onLogout: () => void | Promise<void>;
  onOpenCustomerPortal?: () => void;
}

declare const Dashboard: (props: DashboardProps) => JSX.Element;
export default Dashboard;
