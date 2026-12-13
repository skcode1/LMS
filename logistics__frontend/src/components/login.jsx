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
          <span className="px-2.5 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide bg-[#E2E9E2]/15 text-[#E2E9E2] border border-[#E2E9E2]/30">
            Enterprise
          </span>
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
                className="w-full h-10 flex items-center justify-center gap-2 rounded-full bg-[#FFFFFF] border border-[#C8D4C8] text-[#0C2A3A] text-xs font-semibold hover:bg-[#F7FAF7] transition-colors disabled:opacity-60 shadow-sm"
              >
                <svg width="18" height="18" viewBox="0 0 24 24" className="text-[#4285F4]">
                  <path fill="#4285F4" d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.27-4.5 3.27-7.27zM12 18.88c-4.18 0-7.62-2.92-8.37-6.93H.63c.75 4.01 4.13 7.16 8.21 7.78v-6.76h3.27c-1.13 1.19-2.8 1.92-4.7 1.92-4.02 0-7.28-3.28-7.28-7.3 0-4.08 3.38-7.43 7.5-7.43 1.78 0 3.36.6 4.56 1.58V3.27h3.43c2.58-1.37 5.69-.38 7.32 2.27V7.1h-3.43c-1.29-2.01-3.79-3.25-6.39-3.25C4.87 3.94 1 8.23 1 12.8c0 4.54 3.69 8.13 8.31 8.06V18.2h3.12c-.42-2.09-.69-4.28-.69-6.48zM12 5.4c-1.76 0-3.29 1.16-3.96 2.83H5.2c.21-.87.75-1.52 1.54-1.82 1.4-.5 3.17-.65 4.75-.64v2.81h-2.81c-.58 0-1 .37-1.12.94h-.11c-.46.67-.69 1.46-.69 2.29v3.89c0 .82.23 1.62.69 2.29h.11c.42.57 1.13.94 1.71.94h2.81v2.78h3.27c2.43-.58 4.36-2.16 5.27-4.39H19.4c-.34 2.3-2.29 4.2-4.74 4.71v-2.47h3.27c3.29-.34 5.8-2.95 5.8-6.11 0-3.31-2.58-6.01-5.83-6.53zM12 6.54c1.11 0 2.09.7 2.45 1.68H9.25c.36-.98 1.34-1.68 2.45-1.68zM12 17.7c-2.69 0-4.88-1.95-5.23-4.65h-2.17c.32 3.06 2.72 5.49 5.9 5.76v-1.98h-3c-.67 0-1-.3-1.12-.94h-.11c-.46-.67-.69-1.46-.69-2.29v-2.7c0-.83.23-1.62.69-2.29h.11c.42-.57 1.14-.94 1.71-.94h2.79v-2.78h3.27c2.43-.58 4.36-2.16 5.27-4.39H19.4c-.34 2.3-2.29 4.2-4.74 4.71v2.47h3.27c3.29-.34 5.8-2.95 5.8-6.11 0-3.31-2.58-6.01-5.83-6.53z" />
                </svg>
                Google
              </button>
            </div>
          )}

          <button
            type="submit"
            disabled={loading || retryCountdown > 0}
            className="w-full h-10 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] rounded-full text-sm font-semibold flex items-center justify-center gap-2 transition-colors disabled:opacity-60 shadow-xs"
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

          <div className="pt-4 border-t border-[#DCE5DC] flex items-center justify-center">
            <div className="inline-flex items-center gap-1.5 bg-emerald-50 px-2.5 py-1 rounded-full border border-emerald-200">
              <ShieldCheck size={13} className="text-emerald-600" />
              <span className="text-[11px] font-semibold text-emerald-700 uppercase tracking-wide">
                Zero-Storage Protected Auth
              </span>
            </div>
          </div>
        </form>
      </div>
    </div>
  );
}
