import React, { useState, useEffect } from 'react';
import { KeyRound, ShieldCheck, ArrowRight, Lock } from "lucide-react";
import { useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { api } from '../api/client';
import { PORTAL_OPTIONS, PORTAL_ROLES, getPortalDashboardPath } from '../utils/portalRoutes';

export default function Login() {
  const [portalRole, setPortalRole] = useState(PORTAL_ROLES.CUSTOMER);
  const [mode, setMode] = useState('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [mfaChallengeToken, setMfaChallengeToken] = useState(null);
  const [mfaCode, setMfaCode] = useState('');
  const [error, setError] = useState('');
  const [retryCountdown, setRetryCountdown] = useState(0);
  const [loading, setLoading] = useState(false);
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  useEffect(() => {
    if (location.state?.mfaChallengeToken) {
      setMfaChallengeToken(location.state.mfaChallengeToken);
      if (location.state.email) setEmail(location.state.email);
      if (location.state.role) setPortalRole(location.state.role);
    }
  }, [location.state]);

  const isCustomerPortal = portalRole === PORTAL_ROLES.CUSTOMER;
  const isRegister = isCustomerPortal && mode === 'register';
  const isMfaStep = Boolean(mfaChallengeToken);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const oauthError = params.get('error');
    if (!oauthError) {
      return;
    }
    const errorMap = {
      oauth_unverified_email: 'Google account email must be verified before signing in.',
      oauth_email_missing: 'Google did not provide an email address for this account.',
      account_disabled: 'This account is disabled. Contact an administrator.',
      account_locked: 'This account is temporarily locked. Try again later.',
      oauth_privileged_blocked: 'Privileged accounts must sign in using portal credentials and MFA.',
      invalid_state: 'Google sign-in session expired or was cancelled. Please try again.',
      oauth_failed: 'Google sign-in failed. Please try again.',
    };
    setError(errorMap[oauthError] || errorMap.oauth_failed);
    window.history.replaceState({}, document.title, window.location.pathname);
  }, []);

  useEffect(() => {
    if (retryCountdown <= 0) return undefined;
    const timer = setInterval(() => {
      setRetryCountdown((prev) => (prev > 1 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(timer);
  }, [retryCountdown]);

  const completeAuthLogin = (res) => {
    const accessToken = res.accessToken || res.token;
    const serverUser = res?.user && typeof res.user === 'object' ? res.user : {};
    const resolvedEmail = serverUser.email || res.email || email;
    const resolvedRole = serverUser.role || res.role || PORTAL_ROLES.CUSTOMER;
    const passwordExpired = Boolean(res?.passwordExpired || serverUser.mustChangePassword);
    const mfaEnrollmentRequired = Boolean(res?.mfaEnrollmentRequired || serverUser.mfaEnrollmentRequired);
    login(resolvedEmail, resolvedRole, accessToken, res.expiresInMs || 900000, {
      ...(serverUser.id !== undefined ? { id: serverUser.id } : {}),
      ...(serverUser.organizationId ? { organizationId: serverUser.organizationId } : {}),
      ...(serverUser.mfaEnabled !== undefined ? { mfaEnabled: serverUser.mfaEnabled } : {}),
      ...(serverUser.mustChangePassword !== undefined ? { mustChangePassword: serverUser.mustChangePassword } : {}),
      ...(mfaEnrollmentRequired ? { mfaEnrollmentRequired: true } : {}),
      passwordExpired,
    });
    if (passwordExpired || mfaEnrollmentRequired) {
      navigate('/security', { replace: true });
      return;
    }
    navigate(getPortalDashboardPath(resolvedRole), { replace: true });
  };

  const handlePortalChange = (nextPortal) => {
    setPortalRole(nextPortal);
    if (nextPortal !== PORTAL_ROLES.CUSTOMER) {
      setMode('login');
    }
    setError('');
    setRetryCountdown(0);
  };

  const handleErrorResponse = (err, fallbackMessage, wasMfaStep = false) => {
    if (err?.retryAfterSeconds > 0) {
      setRetryCountdown(err.retryAfterSeconds);
    }
    if (err?.status === 423) {
      const suffix = err.retryAfterSeconds
        ? ` Retry in ${err.retryAfterSeconds}s.`
        : ' Please wait before trying again.';
      setError(`Account temporarily locked due to failed attempts.${suffix}`);
      return;
    }
    if (err?.status === 429) {
      const suffix = err.retryAfterSeconds
        ? ` Please wait ${err.retryAfterSeconds}s before retrying.`
        : '';
      setError(`Too many authentication requests.${suffix}`);
      return;
    }
    if (err?.status === 401) {
      setError(
        wasMfaStep
          ? 'Invalid verification or recovery code.'
          : 'Authentication failed: invalid credentials for the selected portal.'
      );
      return;
    }
    setError(err?.message || fallbackMessage);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      if (isMfaStep) {
        const res = await api.post('/api/auth/mfa/verify', {
          mfaChallengeToken,
          code: mfaCode,
        });
        completeAuthLogin(res);
        return;
      }

      if (isRegister) {
        const res = await api.post('/api/auth/register', { email, password });
        completeAuthLogin(res);
        return;
      }

      const res = await api.post('/api/auth/login', {
        email,
        password,
        expectedRole: portalRole,
      });
      if (res?.mfaRequired && res?.mfaChallengeToken) {
        setMfaChallengeToken(res.mfaChallengeToken);
        setMfaCode('');
        return;
      }
      completeAuthLogin(res);
    } catch (err) {
      handleErrorResponse(
        err,
        isMfaStep
          ? 'Invalid verification or recovery code.'
          : 'Authentication failed: invalid credentials for the selected portal.',
        isMfaStep
      );
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen w-full flex items-center justify-center enterprise-grid-bg p-4">
      <div className="w-full max-w-md bento-panel overflow-hidden">
        <div className="bg-[#0C2A3A] px-6 py-5 border-b border-[#164258] flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 bg-[#E2E9E2] rounded-2xl flex items-center justify-center text-[#0C2A3A]">
              {isMfaStep ? <Lock size={18} /> : <KeyRound size={18} />}
            </div>
            <div>
              <h2 className="text-base font-bold text-[#F7FAF7] tracking-tight uppercase">VIREX LOGI</h2>
              <p className="text-[#B8C7C0] text-xs">
                {isMfaStep
                  ? 'Two-Factor Verification'
                  : (isRegister ? 'Create Customer Account' : 'Logistics Control Service')}
              </p>
            </div>
          </div>
        </div>

        <form className="p-6 space-y-4" onSubmit={handleSubmit}>
          {error && (
            <div role="alert" className="bg-rose-50 text-rose-700 text-xs font-medium p-3 rounded-2xl border border-rose-200 flex flex-col items-center text-center gap-1">
              <span>{error}</span>
              {retryCountdown > 0 && (
                <span className="font-mono text-[11px] text-rose-600 tabular-nums">
                  Cooldown remaining: {retryCountdown}s
                </span>
              )}
            </div>
          )}

          {isMfaStep ? (
            <div className="space-y-1.5">
              <label htmlFor="mfa-code-input" className="block text-xs font-medium text-[#0C2A3A]">
                Authenticator or Recovery Code
              </label>
              <input
                id="mfa-code-input"
                type="text"
                value={mfaCode}
                onChange={(e) => setMfaCode(e.target.value)}
                placeholder="123456 or XXXX-XXXX"
                autoComplete="one-time-code"
                className="w-full h-10 bg-[#EDF2ED] border border-[#C8D4C8] px-3.5 rounded-xl focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none text-[#0C2A3A] font-mono text-sm font-semibold tracking-widest text-center transition-all"
                required
              />
            </div>
          ) : (
            <>
              <div className="space-y-1.5">
                <label
                  htmlFor="login-portal-select"
                  className="block text-xs font-medium text-[#0C2A3A]"
                >
                  Login Portal
                </label>
                <select
                  id="login-portal-select"
                  aria-label="Login Portal"
                  value={portalRole}
                  onChange={(e) => handlePortalChange(e.target.value)}
                  className="w-full h-10 bg-[#EDF2ED] border border-[#C8D4C8] px-3.5 rounded-xl focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none text-[#0C2A3A] text-sm font-medium transition-all"
                >
                  {PORTAL_OPTIONS.map((opt) => (
                    <option key={opt.value} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1.5">
                <label htmlFor="login-email-input" className="block text-xs font-medium text-[#0C2A3A]">
                  Email
                </label>
                <input
                  id="login-email-input"
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="name@company.com"
                  className="w-full h-10 bg-[#EDF2ED] border border-[#C8D4C8] px-3.5 rounded-xl focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none text-[#0C2A3A] placeholder:text-[#43606E] text-sm transition-all"
                  required
                />
              </div>

              <div className="space-y-1.5">
                <label htmlFor="login-password-input" className="block text-xs font-medium text-[#0C2A3A]">
                  Security Key
                </label>
                <input
                  id="login-password-input"
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••"
                  minLength={isRegister ? 12 : undefined}
                  className="w-full h-10 bg-[#EDF2ED] border border-[#C8D4C8] px-3.5 rounded-xl focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none text-[#0C2A3A] placeholder:text-[#43606E] text-sm transition-all"
                  required
                />
              </div>

              {isRegister ? (
                <div className="space-y-1.5 text-xs text-[#43606E] bento-subcard px-3.5 py-2.5">
                  <p>
                    Use 12–128 characters including uppercase, lowercase, a digit, and a special character (without your email).
                  </p>
                  <p>
                    Self-registration provisions a standard <span className="font-semibold text-[#0C2A3A]">Customer</span> account.
                  </p>
                </div>
              ) : !isCustomerPortal && (
                <div className="text-xs text-[#43606E] bento-subcard px-3.5 py-2.5">
                  Privileged {portalRole === PORTAL_ROLES.ADMIN ? 'Admin' : 'Operator'} access requires designated credentials provisioned by an administrator.
                </div>
              )}
            </>
          )}

          {/* Google OAuth2 Divider + Button (Customer Portal only) */}
          {isCustomerPortal && !isMfaStep && (
            <div className="space-y-2">
              <div className="relative flex items-center justify-center">
                <span className="absolute inset-0 w-full border-t border-[#C8D4C8]" />
                <span className="relative z-10 px-2 bg-[#F7FAF7] text-[11px] font-medium text-[#0C2A3A] uppercase tracking-wider">
                  Or sign in with Google
                </span>
              </div>
              <button
                type="button"
                disabled={loading || retryCountdown > 0}
                onClick={() => {
                  const apiBase = import.meta.env.VITE_API_BASE_URL ?? (import.meta.env.PROD ? '' : 'http://localhost:8080');
                  const googleAuthUrl = `${apiBase}/oauth2/authorization/google`;
                  window.location.assign(googleAuthUrl);
                }}
                className="w-full h-10 flex items-center justify-center gap-2.5 rounded-lg bg-[#F7FAF7] border border-[#C8D4C8] text-[#0C2A3A] text-xs font-semibold hover:bg-[#EDF2ED] transition-colors disabled:opacity-60"
              >
                <svg
                  className="h-4 w-4 shrink-0"
                  viewBox="0 0 24 24"
                  aria-hidden="true"
                >
                  <path
                    fill="#4285F4"
                    d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.665-5.17 3.665-9.17Z"
                  />
                  <path
                    fill="#34A853"
                    d="M12 24c3.3 0 6.08-1.09 8.11-2.96l-3.88-3.05c-1.1.74-2.51 1.18-4.23 1.18-3.26 0-6.02-2.2-7-5.16H1.01v3.14C3.05 21.2 7.24 24 12 24Z"
                  />
                  <path
                    fill="#FBBC05"
                    d="M5 14.01c-.25-.74-.39-1.54-.39-2.36 0-.82.14-1.62.39-2.36V6.15H1.01C.37 7.43 0 8.87 0 10.39s.37 2.96 1.01 4.24l3.99-3.14Z"
                  />
                  <path
                    fill="#EA4335"
                    d="M12 4.75c1.79 0 3.41.62 4.68 1.82l3.51-3.51C18.07 1.19 15.3 0 12 0 7.24 0 3.05 2.8 1.01 6.85l3.99 3.14c.98-2.96 3.74-5.24 7-5.24Z"
                  />
                </svg>
                Continue with Google
              </button>
            </div>
          )}

          <button
            type="submit"
            disabled={loading || retryCountdown > 0}
            className="w-full h-10 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] rounded-lg text-sm font-semibold flex items-center justify-center gap-2 transition-colors disabled:opacity-60 shadow-xs"
          >
            {loading
              ? (isMfaStep ? 'Verifying...' : (isRegister ? 'Registering...' : 'Authorizing...'))
              : (isMfaStep ? 'Verify MFA Code' : (isRegister ? 'Create Account' : 'Authorize Access'))}
            <ArrowRight size={16} />
          </button>

          <div className="pt-1 text-center">
            {isMfaStep ? (
              <button
                type="button"
                onClick={() => {
                  setMfaChallengeToken(null);
                  setMfaCode('');
                  setError('');
                }}
                className="text-xs font-medium text-[#0C2A3A] hover:text-[#16445C] underline-offset-2 hover:underline transition-colors"
              >
                Back to Sign In
              </button>
            ) : isCustomerPortal ? (
              <button
                type="button"
                onClick={() => {
                  setMode(isRegister ? 'login' : 'register');
                  setError('');
                  setRetryCountdown(0);
                }}
                className="text-xs font-medium text-[#0C2A3A] hover:text-[#16445C] underline-offset-2 hover:underline transition-colors"
              >
                {isRegister ? 'Already have an account? Sign In' : 'Need an account? Create Account'}
              </button>
            ) : null}
          </div>
        </form>
      </div>
    </div>
  );
}
