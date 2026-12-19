import { Link } from 'react-router-dom';
import { Lock, Radio } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';

export function LoginPage() {
  const { isAuthenticated, login } = useAuth();

  return (
    <div className="min-h-screen bg-[#F8FAFC] flex items-center justify-center px-4">
      <div className="max-w-md w-full bg-white rounded-2xl border border-slate-200 p-8 shadow-sm space-y-6">
        <div className="flex items-center gap-2.5">
          <Radio className="h-6 w-6 text-[#0D9488]" aria-hidden="true" />
          <h1 className="text-xl font-bold text-[#0F172A]">JanSignal Operator Sign In</h1>
        </div>

        <p className="text-sm text-slate-600 leading-relaxed">
          Sign in securely through Amazon Cognito Managed Login (Authorization Code + PKCE).
          Access tokens are validated by the Spring Boot OAuth2 Resource Server.
        </p>

        {isAuthenticated ? (
          <Link
            to="/operator/dashboard"
            className="w-full inline-flex items-center justify-center gap-2 rounded-lg bg-[#0D9488] px-4 py-2.5 text-sm font-semibold text-white hover:bg-teal-700"
          >
            Continue to Operator Dashboard
          </Link>
        ) : (
          <button
            type="button"
            onClick={() => void login()}
            className="w-full inline-flex items-center justify-center gap-2 rounded-lg bg-[#0D9488] px-4 py-2.5 text-sm font-semibold text-white hover:bg-teal-700"
          >
            <Lock className="h-4 w-4" aria-hidden="true" />
            Sign In with Amazon Cognito
          </button>
        )}

        <div className="text-center">
          <Link to="/" className="text-xs font-medium text-slate-500 hover:text-[#0F172A]">
            ← Back to JanSignal Home
          </Link>
        </div>
      </div>
    </div>
  );
}
