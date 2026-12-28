interface LoginUser {
  id?: string;
  name?: string;
  full_name?: string;
  email?: string;
  roles?: string[];
  venueIds?: string[];
}

interface LoginProps {
  onLogin: (user: LoginUser) => void;
}

declare const Login: (props: LoginProps) => JSX.Element;
export default Login;
