import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { exchangeCognitoCallback } from '../features/auth/cognitoAuth';
import { useAuth } from '../features/auth/AuthContext';

export function AuthCallbackPage() {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { refreshWorkspace } = useAuth();
  const [error, setError] = useState<string | null>(null);
  const exchangedRef = useRef(false);

  useEffect(() => {
    if (exchangedRef.current) {
      return;
    }
    const code = searchParams.get('code');
    const state = searchParams.get('state');
    const oauthError = searchParams.get('error');

    if (oauthError) {
      setError(`Cognito login failed: ${oauthError}`);
      return;
    }
    if (!code || !state) {
      setError('Missing authorization code or state from Cognito callback.');
      return;
    }

    exchangedRef.current = true;
    exchangeCognitoCallback(code, state)
      .then(() => refreshWorkspace())
      .then(() => navigate('/operator/dashboard', { replace: true }))
      .catch((err: unknown) => {
        setError(err instanceof Error ? err.message : 'Authentication callback failed.');
      });
  }, [navigate, refreshWorkspace, searchParams]);

  return (
    <div className="min-h-screen bg-[#F8FAFC] flex items-center justify-center px-4">
      <div className="max-w-md w-full bg-white rounded-2xl border border-slate-200 p-8 text-center space-y-4">
        {error ? (
          <>
            <h1 className="text-lg font-bold text-[#DC2626]">Authentication Failed</h1>
            <p className="text-sm text-slate-600">{error}</p>
            <Link
              to="/login"
              className="inline-block rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white"
            >
              Try Again
            </Link>
          </>
        ) : (
          <>
            <h1 className="text-lg font-bold text-[#0F172A]">Completing Sign In…</h1>
            <p className="text-sm text-slate-600">Exchanging Cognito PKCE authorization code.</p>
          </>
        )}
      </div>
    </div>
  );
}
