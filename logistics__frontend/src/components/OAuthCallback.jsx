import React, { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { api } from '../api/client';
import { getPortalDashboardPath } from '../utils/portalRoutes';

/**
 * OAuth2 callback page.
 *
 * Exchanges a single-use opaque code via POST /api/auth/oauth/exchange so raw
 * JWT access tokens and user PII are never delivered in redirect query strings.
 */
export default function OAuthCallback() {
  const [error, setError] = useState(null);
  const [processing, setProcessing] = useState(false);
  const mountedRef = useRef(false);
  const { login } = useAuth();
  const navigate = useNavigate();

  useEffect(() => {
    if (mountedRef.current) return;
    mountedRef.current = true;

    const params = new URLSearchParams(window.location.search);
    const code = params.get('code');
    const oauthError = params.get('error');

    // Clear query params immediately from URL bar and history
    window.history.replaceState({}, document.title, window.location.pathname);

    if (oauthError) {
      setError(oauthError);
      setProcessing(false);
      return;
    }

    if (!code) {
      setError('No authorization exchange code received from the identity provider.');
      setProcessing(false);
      return;
    }

    (async () => {
      setProcessing(true);
      try {
        const res = await api.post('/api/auth/oauth/exchange', { code });
        if (res?.mfaRequired && res?.mfaChallengeToken) {
          navigate('/login', {
            replace: true,
            state: {
              mfaChallengeToken: res.mfaChallengeToken,
              email: res.email,
              role: res.role,
            },
          });
          return;
        }
        const token = res?.accessToken || res?.token;
        if (!token) {
          setError('Authorization exchange did not return an access token.');
          setProcessing(false);
          return;
        }

        const serverUser = res.user || {
          email: res.email || '',
          role: res.role || 'CUSTOMER',
        };
        const userInfo = {
          ...(serverUser.id ? { id: serverUser.id } : {}),
          email: serverUser.email || res.email || '',
          role: serverUser.role || res.role || 'CUSTOMER',
          ...(serverUser.organizationId ? { organizationId: serverUser.organizationId } : {}),
          ...(serverUser.mfaEnabled !== undefined ? { mfaEnabled: serverUser.mfaEnabled } : {}),
          ...(serverUser.mustChangePassword ? { mustChangePassword: serverUser.mustChangePassword } : {}),
          ...(res.passwordExpired ? { passwordExpired: true } : {}),
          provider: 'google',
        };
        login(userInfo.email, userInfo.role, token, res.expiresInMs || 900000, userInfo);

        if (res.passwordExpired) {
          navigate('/security', { replace: true });
          return;
        }
        navigate(getPortalDashboardPath(userInfo.role), { replace: true });
      } catch (err) {
        setError(err?.message || 'Failed to complete sign-in.');
        setProcessing(false);
      }
    })();
  }, []);

  if (error) {
    return (
      <div className="min-h-screen w-full flex items-center justify-center enterprise-grid-bg p-4">
        <div className="w-full max-w-md bento-panel overflow-hidden">
          <div className="bg-[#0C2A3A] px-6 py-5 border-b border-[#164258] flex items-center justify-between">
            <div className="flex items-center gap-3">
              <div className="w-9 h-9 rounded-full bg-[#E2E9E2] text-[#0C2A3A] font-bold text-xs flex items-center justify-center tracking-tight">
                VL
              </div>
              <div>
                <h1 className="text-sm font-semibold text-[#F7FAF7] tracking-tight">
                  VIREX LOGI
                </h1>
                <p className="text-[11px] text-[#B8C7C0]">Google Sign-In Error</p>
              </div>
            </div>
          </div>

          <div className="p-6 space-y-4">
            <div
              role="alert"
              className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs font-medium leading-relaxed"
            >
              {error}
            </div>
            <button
              type="button"
              onClick={() => navigate('/login', { replace: true })}
              className="w-full h-10 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] rounded-full text-sm font-semibold transition-colors shadow-xs"
            >
              Back to Sign In
            </button>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen w-full flex items-center justify-center enterprise-grid-bg p-4">
      <div className="w-full max-w-sm bento-panel p-6 text-center space-y-3">
        <div className="w-10 h-10 mx-auto rounded-full bg-[#0C2A3A] text-[#E2E9E2] font-bold text-xs flex items-center justify-center tracking-tight animate-pulse">
          VL
        </div>
        <p className="text-sm font-semibold text-[#0C2A3A]">
          {processing ? 'Completing Google sign-in...' : 'Redirecting to your workspace...'}
        </p>
        <p className="text-xs text-[#43606E]">
          Securing your session and verifying workspace permissions.
        </p>
      </div>
    </div>
  );
}
