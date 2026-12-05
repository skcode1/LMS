import React, { useState, useEffect } from 'react';
import { KeyRound, ShieldCheck, ArrowRight, Lock } from "lucide-react";
import { useNavigate } from 'react-router-dom';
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

  const isCustomerPortal = portalRole === PORTAL_ROLES.CUSTOMER;
  const isRegister = isCustomerPortal && mode === 'register';
  const isMfaStep = Boolean(mfaChallengeToken);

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
    login(resolvedEmail, resolvedRole, accessToken, res.expiresInMs || 900000, {
      ...(serverUser.id !== undefined ? { id: serverUser.id } : {}),
      ...(serverUser.mfaEnabled !== undefined ? { mfaEnabled: serverUser.mfaEnabled } : {}),
      ...(serverUser.mustChangePassword !== undefined ? { mustChangePassword: serverUser.mustChangePassword } : {}),
      passwordExpired,
    });
    if (passwordExpired) {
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
    <div className="min-h-screen w-full flex items-center justify-center bg-slate-100 enterprise-grid-bg p-4">
      <div className="w-full max-w-md bg-white rounded-xl shadow-sm border border-slate-200/90 overflow-hidden">
        <div className="bg-slate-900 px-6 py-5 border-b border-slate-800 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 bg-blue-600 rounded-lg flex items-center justify-center text-white">
              {isMfaStep ? <Lock size={18} /> : <KeyRound size={18} />}
            </div>
            <div>
              <h2 className="text-base font-bold text-white tracking-tight uppercase">VIREX LOGI</h2>
              <p className="text-slate-400 text-xs">
                {isMfaStep
                  ? 'Two-Factor Verification'
                  : (isRegister ? 'Create Customer Account' : 'Logistics Control Service')}
              </p>
            </div>
          </div>
          <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide bg-emerald-500/15 text-emerald-300 border border-emerald-500/30">
            Enterprise
          </span>
        </div>

        <form className="p-6 space-y-4" onSubmit={handleSubmit}>
          {error && (
            <div role="alert" className="bg-rose-50 text-rose-700 text-xs font-medium p-3 rounded-lg border border-rose-200 flex flex-col items-center text-center gap-1">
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
              <label htmlFor="mfa-code-input" className="block text-xs font-medium text-slate-700">
                Authenticator or Recovery Code
              </label>
              <input
                id="mfa-code-input"
                type="text"
                value={mfaCode}
                onChange={(e) => setMfaCode(e.target.value)}
                placeholder="123456 or XXXX-XXXX"
                autoComplete="one-time-code"
                className="w-full h-10 bg-slate-50 border border-slate-200 px-3 rounded-lg focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none text-slate-900 font-mono text-sm font-semibold tracking-widest text-center transition-all"
                required
              />
            </div>
          ) : (
            <>
              <div className="space-y-1.5">
                <label
                  htmlFor="login-portal-select"
                  className="block text-xs font-medium text-slate-700"
                >
                  Login Portal
                </label>
                <select
                  id="login-portal-select"
                  aria-label="Login Portal"
                  value={portalRole}
                  onChange={(e) => handlePortalChange(e.target.value)}
                  className="w-full h-10 bg-slate-50 border border-slate-200 px-3 rounded-lg focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none text-slate-900 text-sm font-medium transition-all"
                >
                  {PORTAL_OPTIONS.map((opt) => (
                    <option key={opt.value} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1.5">
                <label htmlFor="login-email-input" className="block text-xs font-medium text-slate-700">
                  Email
                </label>
                <input
                  id="login-email-input"
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="e.g. admin@virex.com"
                  className="w-full h-10 bg-slate-50 border border-slate-200 px-3 rounded-lg focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none text-slate-900 placeholder:text-slate-400 text-sm transition-all"
                  required
                />
              </div>

              <div className="space-y-1.5">
                <label htmlFor="login-password-input" className="block text-xs font-medium text-slate-700">
                  Security Key
                </label>
                <input
                  id="login-password-input"
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••"
                  minLength={isRegister ? 12 : undefined}
                  className="w-full h-10 bg-slate-50 border border-slate-200 px-3 rounded-lg focus:bg-white focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20 outline-none text-slate-900 placeholder:text-slate-400 text-sm transition-all"
                  required
                />
              </div>

              {isRegister ? (
                <div className="space-y-1.5 text-xs text-slate-600 bg-slate-50 border border-slate-200 rounded-lg px-3.5 py-2.5">
                  <p>
                    Use 12–128 characters including uppercase, lowercase, a digit, and a special character (without your email).
                  </p>
                  <p>
                    Self-registration provisions a standard <span className="font-semibold text-slate-800">Customer</span> account.
                  </p>
                </div>
              ) : !isCustomerPortal && (
                <div className="text-xs text-slate-600 bg-slate-50 border border-slate-200 rounded-lg px-3.5 py-2.5">
                  Privileged {portalRole === PORTAL_ROLES.ADMIN ? 'Admin' : 'Operator'} access requires designated credentials provisioned by an administrator.
                </div>
              )}
            </>
          )}

          <button
            type="submit"
            disabled={loading || retryCountdown > 0}
            className="w-full h-10 bg-blue-600 hover:bg-blue-700 text-white rounded-lg text-sm font-medium flex items-center justify-center gap-2 transition-colors disabled:opacity-60"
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
                className="text-xs font-medium text-blue-600 hover:text-blue-700 transition-colors"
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
                className="text-xs font-medium text-blue-600 hover:text-blue-700 transition-colors"
              >
                {isRegister ? 'Already have an account? Sign In' : 'Need an account? Create Account'}
              </button>
            ) : null}
          </div>

          <div className="pt-4 border-t border-slate-100 flex items-center justify-center">
            <div className="inline-flex items-center gap-1.5 bg-emerald-50 px-2.5 py-1 rounded-full border border-emerald-200">
              <ShieldCheck size={13} className="text-emerald-600" />
              <span className="text-[11px] font-semibold text-emerald-700 uppercase tracking-wide">
                JWT Session Active
              </span>
            </div>
          </div>
        </form>
      </div>
    </div>
  );
}
