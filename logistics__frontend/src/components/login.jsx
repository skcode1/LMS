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
    <div className="min-h-screen w-full flex items-center justify-center bg-slate-50 font-sans p-4 selection:bg-blue-100">
      <div className="relative bg-white p-8 rounded-[2.5rem] shadow-2xl border border-slate-200 w-full max-w-[400px]">
        <div className="flex flex-col items-center mb-8">
          <div className="w-14 h-14 bg-slate-900 rounded-2xl flex items-center justify-center text-white mb-4 shadow-lg shadow-slate-200">
            {isMfaStep ? <Lock size={28} /> : <KeyRound size={28} />}
          </div>
          <h2 className="text-2xl font-black text-slate-900 tracking-tight uppercase">VIREX LOGI</h2>
          <p className="text-slate-500 text-sm font-medium">
            {isMfaStep
              ? 'Two-Factor Verification'
              : (isRegister ? 'Create Customer Account' : 'Logistics Control Service')}
          </p>
        </div>

        <form className="space-y-5" onSubmit={handleSubmit}>
          {error && (
            <div role="alert" className="bg-red-50 text-red-600 text-[11px] font-bold p-3.5 rounded-xl border border-red-100 flex flex-col items-center text-center gap-1">
              <span>{error}</span>
              {retryCountdown > 0 && (
                <span className="text-[10px] text-red-500">
                  Cooldown remaining: {retryCountdown}s
                </span>
              )}
            </div>
          )}

          {isMfaStep ? (
            <div className="space-y-1.5">
              <label className="text-[10px] font-black text-slate-400 uppercase tracking-[0.15em] ml-1">
                Authenticator or Recovery Code
              </label>
              <input
                type="text"
                value={mfaCode}
                onChange={(e) => setMfaCode(e.target.value)}
                placeholder="123456 or XXXX-XXXX"
                autoComplete="one-time-code"
                className="w-full bg-slate-50 border border-slate-200 p-4 rounded-2xl focus:border-blue-500 focus:ring-4 focus:ring-blue-500/5 outline-none text-slate-900 caret-blue-600 placeholder:text-slate-300 font-bold tracking-widest text-center transition-all"
                required
              />
            </div>
          ) : (
            <>
              <div className="space-y-1.5">
                <label
                  htmlFor="login-portal-select"
                  className="text-[10px] font-black text-slate-400 uppercase tracking-[0.15em] ml-1"
                >
                  Login Portal
                </label>
                <select
                  id="login-portal-select"
                  aria-label="Login Portal"
                  value={portalRole}
                  onChange={(e) => handlePortalChange(e.target.value)}
                  className="w-full bg-slate-50 border border-slate-200 p-4 rounded-2xl focus:border-blue-500 focus:ring-4 focus:ring-blue-500/5 outline-none text-slate-900 font-bold transition-all"
                >
                  {PORTAL_OPTIONS.map((opt) => (
                    <option key={opt.value} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
              </div>

              <div className="space-y-1.5">
                <label className="text-[10px] font-black text-slate-400 uppercase tracking-[0.15em] ml-1">
                  Email
                </label>
                <input
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="e.g. admin@virex.com"
                  className="w-full bg-slate-50 border border-slate-200 p-4 rounded-2xl focus:border-blue-500 focus:ring-4 focus:ring-blue-500/5 outline-none text-slate-900 caret-blue-600 placeholder:text-slate-300 font-bold transition-all"
                  required
                />
              </div>

              <div className="space-y-1.5">
                <label className="text-[10px] font-black text-slate-400 uppercase tracking-[0.15em] ml-1">
                  Security Key
                </label>
                <input
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••"
                  minLength={isRegister ? 12 : undefined}
                  className="w-full bg-slate-50 border border-slate-200 p-4 rounded-2xl focus:border-blue-500 focus:ring-4 focus:ring-blue-500/5 outline-none text-slate-900 caret-blue-600 placeholder:text-slate-300 font-bold transition-all"
                  required
                />
              </div>

              {isRegister ? (
                <div className="space-y-2 text-[11px] font-medium text-slate-500 bg-slate-50 border border-slate-100 rounded-xl px-3.5 py-2.5">
                  <p>
                    Use 12–128 characters including uppercase, lowercase, a digit, and a special character (without your email).
                  </p>
                  <p>
                    Self-registration provisions a standard <span className="font-bold text-slate-700">Customer</span> account.
                  </p>
                </div>
              ) : !isCustomerPortal && (
                <div className="text-[11px] font-medium text-slate-500 bg-slate-50 border border-slate-100 rounded-xl px-3.5 py-2.5">
                  Privileged {portalRole === PORTAL_ROLES.ADMIN ? 'Admin' : 'Operator'} access requires designated credentials provisioned by an administrator.
                </div>
              )}
            </>
          )}

          <button
            type="submit"
            disabled={loading || retryCountdown > 0}
            className="w-full bg-slate-900 text-white p-4 rounded-2xl font-bold flex items-center justify-center gap-2 hover:bg-slate-800 transition-all active:scale-[0.98] shadow-xl shadow-slate-200 mt-2 disabled:opacity-60"
          >
            {loading
              ? (isMfaStep ? 'Verifying...' : (isRegister ? 'Registering...' : 'Authorizing...'))
              : (isMfaStep ? 'Verify MFA Code' : (isRegister ? 'Create Account' : 'Authorize Access'))}
            <ArrowRight size={18} />
          </button>
        </form>

        <div className="mt-5 text-center">
          {isMfaStep ? (
            <button
              type="button"
              onClick={() => {
                setMfaChallengeToken(null);
                setMfaCode('');
                setError('');
              }}
              className="text-xs font-bold text-blue-600 hover:text-blue-700 transition-colors"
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
              className="text-xs font-bold text-blue-600 hover:text-blue-700 transition-colors"
            >
              {isRegister ? 'Already have an account? Sign In' : 'Need an account? Create Account'}
            </button>
          ) : null}
        </div>

        <div className="mt-6 pt-6 border-t border-slate-100 flex items-center justify-center gap-2">
          <div className="flex items-center gap-1.5 bg-green-50 px-3 py-1 rounded-full border border-green-100">
            <ShieldCheck size={14} className="text-green-500" />
            <span className="text-[9px] font-bold text-green-600 uppercase tracking-tight">
              JWT Session Active
            </span>
          </div>
        </div>
      </div>
    </div>
  );
}
