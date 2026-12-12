import React, { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { api } from '../api/client';
import { getPortalDashboardPath } from '../utils/portalRoutes';

/**
 * OAuth2 callback page.
 *
 * Receives the JWT access token from the backend OAuth2SuccessHandler
 * via query parameter, stores it in the AuthContext, hydrates the user
 * profile, and navigates to the role-appropriate dashboard.
 *
 * Guards against React 18 StrictMode double-invocation via a mounted ref.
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
    const token = params.get('token');
    const oauthError = params.get('error');

    // Clear sensitive query params from the URL without a page reload
    window.history.replaceState({}, document.title, window.location.pathname);

    if (oauthError) {
      setError(oauthError);
      setProcessing(false);
      return;
    }

    if (!token) {
      setError('No authorization token received from the identity provider.');
      setProcessing(false);
      return;
    }

    (async () => {
      setProcessing(true);
      try {
        // Persist the JWT token issued by the backend OAuth2 success handler
        const expiresInMs = 900000;
        const userInfo = {
          email: params.get('email') || '',
          role: params.get('role') || 'CUSTOMER',
          provider: 'google',
        };
        login(params.get('token'), userInfo.role, token, expiresInMs, userInfo);

        // Try to fetch full profile from /api/auth/me
        try {
          const me = await api.get('/api/auth/me');
          if (me?.email) {
            // Re-hydrate with full server profile
            const fullUserInfo = {
              id: me.id,
              email: me.email,
              role: me.role,
              ...(me.mfaEnabled !== undefined ? { mfaEnabled: me.mfaEnabled } : {}),
              ...(me.mustChangePassword ? { mustChangePassword: me.mustChangePassword } : {}),
              ...(me.passwordExpired ? { passwordExpired: true } : {}),
            };
            login(me.email, me.role, token, expiresInMs, fullUserInfo);
          }
        } catch {
          // /api/auth/me may require a valid session cookie; token-only auth is still valid
        }

        const role = params.get('role') || 'CUSTOMER';
        navigate(getPortalDashboardPath(role), { replace: true });
      } catch (err) {
        setError(err?.message || 'Failed to complete sign-in.');
        setProcessing(false);
      }
    })();

    return () => {
      mountedRef.current = false;
    };
  }, []);

  if (error) {
    return (
      <div className="min-h-screen w-full flex items-center justify-center enterprise-grid-bg p-4">
        <div className="w-full max-w-md bento-panel overflow-hidden">
          <div className="bg-[#0C2A3A] px-6 py-5 border-b border-[#164258] flex items-center justify-between">
            <div className="flex items-center gap-3">
              <button type="button" className="w-10 h-10 bg-[#E2E9E2] rounded-2xl flex items-center justify-center text-[#0C2A3A]">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="#0C2A3A"><path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-1 17.93c-3.95-.49-7-3.85-7-7.93 0-.62.07-1.21.2-1.79L9 15v1c0 1.1.9 2 2 2h1v-1c0-.63.27-1.21.7-1.63-.27-.48-.4-1.01-.4-1.6 0-1.1.89-2 2-2h1v-1c0-.63.27-1.21.7-1.63-.27-.48-.4-1.01-.4-1.6 0-1.1.89-2 2-2h1v-1c0-.63.27-1.21.7-1.63.33-1.17.99-2.1 1.9-2.64v-.12C7.32 6.04 4.59 7.95 3 10.77c-1.76 3.16-.4 7.36 2.34 8.78 2.27 1.18 4.95-.01 5.84-2.36.18-1.75 1.84-3.14 3.6-3.14 2.25 0 4.08 1.92 4.08 4.28 0 2.36-1.82 4.31-4.21 4.61v2.73c0 .14-.01.28-.02.42 2.53-.48 4.52-2.68 4.92-5.32.15-1.11-.34-2.19-.88-3.14 1.48 1.25 3.26 2.01 5.24 2.01 6.11 0 10.96-4.88 10.96-10.96 0-.15-.01-.3-.02-.45h3.12c-.02-3.52-2.73-6.43-6.24-6.76.31-.27.6-.57.84-.93 2.43 1.19 4.13 3.62 4.13 6.17 0 4.18-3.4 7.6-7.78 7.6-2.16 0-4.12-.77-5.65-2.01zm6.44-6.94c-.6-1.13-1.75-1.88-3-1.88-1.65 0-3.07 1.14-3.35 2.62.19-.14.37-.31.57-.46 1.46-1.11 3.27-1.75 5.22-1.75 3.28 0 6 2.64 6 5.94 0 3.26-2.74 5.94-6 5.94-3.27 0-6-2.67-6-5.95 0-.19.01-.37.03-.56 1.06-.54 1.9-1.48 2.25-2.47 1.12-2.22.17-4.76-2.23-6.46-.48-.36-.99-.67-1.58-.85-.84-.38-1.67-.56-2.46-.56-2.2 0-4 1.78-4 3.97 0 .42.11.83.27 1.21-.04-.7-.19-1.41-.19-2.18 0-2.08 1.64-3.76 3.76-3.76 2.01 0 3.77 1.63 3.77 3.76 0 2.12-1.67 3.88-3.76 3.88-2.06 0-3.76-1.7-3.76-3.76 0-.46.1-.9.29-1.31-.94 1.49-1.56 3.27-1.56 5.15 0 4.28 3.48 7.76 7.77 7.76 4.29 0 7.78-3.49 7.78-7.78 0-.19-.01-.39-.02-.57 1.49-.88 2.57-2.28 2.94-4.02h-.11c-.03-.56-.14-1.07-.27-1.57z" /></svg>
              </button>
              <div className="flex items-center gap-2">
                <h3 className="text-lg font-bold text-[#F7FAF7] tracking-tight uppercase">VIREX LOGI</h3>
                <p className="text-[#B8C7C0] text-xs">
                  Sign-in Error
                </p>
              </div>
            </div>
          </div>

          <div className="bg-[#F7FAF7] p-6 rounded-2xl border border-[#C8D4C8] text-center">
            <h3 className="text-lg font-bold text-[#0C2A3A] mb-2">Sign-in Error</h3>
            <p className="text-sm text-[#43606E] mb-4">{error}</p>
            <button
              type="button"
              onClick={() => navigate('/login', { replace: true })}
              className="w-full h-10 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] rounded-full text-sm font-semibold transition-colors"
            >
              Return to Sign In
            </button>
          </div>
        </div>
      </div>
    );
  }

  if (processing) {
    return (
      <div className="min-h-screen w-full flex items-center justify-center enterprise-grid-bg p-4">
        <div className="w-full max-w-md bento-panel overflow-hidden">
          <div className="bg-[#0C2A3A] px-6 py-5 border-b border-[#164258] flex items-center justify-between">
            <div className="flex items-center gap-3">
              <button type="button" className="w-10 h-10 bg-[#E2E9E2] rounded-2xl flex items-center justify-center text-[#0C2A3A]">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="#0C2A3A"><path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-1 17.93c-3.95-.49-7-3.85-7-7.93 0-.62.07-1.21.2-1.79L9 15v1c0 1.1.9 2 2 2h1v-1c0-.63.27-1.21.7-1.63-.27-.48-.4-1.01-.4-1.6 0-1.1.89-2 2-2h1v-1c0-.63.27-1.21.7-1.63-.27-.48-.4-1.01-.4-1.6 0-1.1.89-2 2-2h1v-1c0-.63.27-1.21.7-1.63.33-1.17.99-2.1 1.9-2.64v-.12C7.32 6.04 4.59 7.95 3 10.77c-1.76 3.16-.4 7.36 2.34 8.78 2.27 1.18 4.95-.01 5.84-2.36.18-1.75 1.84-3.14 3.6-3.14 2.25 0 4.08 1.92 4.08 4.28 0 2.36-1.82 4.31-4.21 4.61v2.73c0 .14-.01.28-.02.42 2.53-.48 4.52-2.68 4.92-5.32.15-1.11-.34-2.19-.88-3.14 1.48 1.25 3.26 2.01 5.24 2.01 6.11 0 10.96-4.88 10.96-10.96 0-.15-.01-.3-.02-.45h3.12c-.02-3.52-2.73-6.43-6.24-6.76.31-.27.6-.57.84-.93 2.43 1.19 4.13 3.62 4.13 6.17 0 4.18-3.4 7.6-7.78 7.6-2.16 0-4.12-.77-5.65-2.01zm6.44-6.94c-.6-1.13-1.75-1.88-3-1.88-1.65 0-3.07 1.14-3.35 2.62.19-.14.37-.31.57-.46 1.46-1.11 3.27-1.75 5.22-1.75 3.28 0 6 2.64 6 5.94 0 3.26-2.74 5.94-6 5.94-3.27 0-6-2.67-6-5.95 0-.19.01-.37.03-.56 1.06-.54 1.9-1.48 2.25-2.47 1.12-2.22.17-4.76-2.23-6.46-.48-.36-.99-.67-1.58-.85-.84-.38-1.67-.56-2.46-.56-2.2 0-4 1.78-4 3.97 0 .42.11.83.27 1.21-.04-.7-.19-1.41-.19-2.18 0-2.08 1.64-3.76 3.76-3.76 2.01 0 3.77 1.63 3.77 3.76 0 2.12-1.67 3.88-3.76 3.88-2.06 0-3.76-1.7-3.76-3.76 0-.46.1-.9.29-1.31-.94 1.49-1.56 3.27-1.56 5.15 0 4.28 3.48 7.76 7.77 7.76 4.29 0 7.78-3.49 7.78-7.78 0-.19-.01-.39-.02-.57 1.49-.88 2.57-2.28 2.94-4.02h-.11c-.03-.56-.14-1.07-.27-1.57z" /></svg>
              </button>
              <div className="flex items-center gap-2">
                <h3 className="text-lg font-bold text-[#F7FAF7] tracking-tight uppercase">VIREX LOGI</h3>
                <p className="text-[#B8C7C0] text-xs">
                  Signing in with Google…
                </p>
              </div>
            </div>
          </div>
        </div>
      </div>
    );
  }

  return null;
}
