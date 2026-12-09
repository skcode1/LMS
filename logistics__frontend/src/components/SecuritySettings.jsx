import React, { useEffect, useState } from 'react';
import { Shield, Key, Lock, LogOut, CheckCircle2, AlertTriangle, ShieldCheck } from 'lucide-react';
import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';

export default function SecuritySettings() {
  const { user, logout, logoutAll } = useAuth();
  const [mfaEnabled, setMfaEnabled] = useState(false);
  const [remainingRecoveryCodes, setRemainingRecoveryCodes] = useState(null);
  const [setupData, setSetupData] = useState(null);
  const [verifyCode, setVerifyCode] = useState('');
  const [recoveryCodes, setRecoveryCodes] = useState([]);
  const [disablePassword, setDisablePassword] = useState('');
  const [disableCode, setDisableCode] = useState('');
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [passwordLoading, setPasswordLoading] = useState(false);
  const [statusMessage, setStatusMessage] = useState('');
  const [error, setError] = useState('');

  const isPasswordExpired = Boolean(user?.passwordExpired);

  useEffect(() => {
    if (isPasswordExpired) {
      return undefined;
    }
    let active = true;
    api.get('/api/auth/mfa/status')
      .then((res) => {
        if (active) {
          setMfaEnabled(Boolean(res?.enabled));
          if (typeof res?.remainingRecoveryCodes === 'number') {
            setRemainingRecoveryCodes(res.remainingRecoveryCodes);
          }
        }
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [isPasswordExpired]);

  const handleChangePassword = async (e) => {
    e.preventDefault();
    setError('');
    setStatusMessage('');
    if (newPassword !== confirmPassword) {
      setError('New password and confirmation do not match.');
      return;
    }
    setPasswordLoading(true);
    try {
      await api.post('/api/auth/change-password', {
        currentPassword,
        newPassword,
      });
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      setStatusMessage('Password updated successfully. Please sign in again with your new password.');
      await logout();
    } catch (err) {
      setError(err?.message || 'Unable to update password.');
    } finally {
      setPasswordLoading(false);
    }
  };

  const handleStartSetup = async () => {
    setError('');
    setStatusMessage('');
    try {
      const data = await api.post('/api/auth/mfa/setup');
      setSetupData(data);
    } catch (err) {
      setError(err.message || 'Unable to start MFA setup');
    }
  };

  const handleEnableMfa = async (e) => {
    e.preventDefault();
    setError('');
    setStatusMessage('');
    try {
      const res = await api.post('/api/auth/mfa/enable', { code: verifyCode });
      setMfaEnabled(Boolean(res?.enabled));
      setRecoveryCodes(res?.recoveryCodes || []);
      setSetupData(null);
      setVerifyCode('');
      setStatusMessage('Two-factor authentication is now enabled. Store your recovery codes safely.');
    } catch (err) {
      setError(err.message || 'Invalid verification code');
    }
  };

  const handleDisableMfa = async (e) => {
    e.preventDefault();
    setError('');
    setStatusMessage('');
    try {
      await api.post('/api/auth/mfa/disable', {
        password: disablePassword,
        code: disableCode,
      });
      setMfaEnabled(false);
      setRecoveryCodes([]);
      setDisablePassword('');
      setDisableCode('');
      setStatusMessage('Two-factor authentication has been disabled.');
    } catch (err) {
      setError(err.message || 'Could not disable MFA');
    }
  };

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      <div className="bg-[#F7FAF7] rounded-xl border border-[#C8D4C8] px-5 py-4 shadow-xs flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-center gap-3.5">
          <div className="w-10 h-10 rounded-lg bg-[#0C2A3A] text-[#E2E9E2] flex items-center justify-center shrink-0">
            <Shield size={18} />
          </div>
          <div>
            <h1 className="text-xl font-semibold tracking-tight text-[#0C2A3A]">Account Security & MFA</h1>
            <p className="text-xs text-[#43606E] mt-0.5 flex items-center gap-2">
              <span className="font-mono">{user?.email}</span>
              {user?.role && (
                <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide border bg-[#EDF2ED] text-[#0C2A3A] border-[#C8D4C8]">
                  {user.role}
                </span>
              )}
            </p>
          </div>
        </div>

        <span className={`px-2.5 py-0.5 rounded-full text-[11px] font-semibold uppercase tracking-wide border self-start sm:self-center ${
          mfaEnabled
            ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
            : 'bg-amber-50 text-amber-700 border-amber-200'
        }`}>
          {mfaEnabled ? 'MFA Active' : 'MFA Disabled'}
        </span>
      </div>

      {isPasswordExpired && (
        <div
          role="alert"
          className="bg-amber-50 text-amber-900 text-xs font-medium p-4 rounded-xl border border-amber-200 flex items-start gap-2.5"
        >
          <AlertTriangle size={16} className="text-amber-600 shrink-0 mt-0.5" />
          <span>
            Your password has expired or requires mandatory rotation before accessing portal dashboards. Update your password below and re-authenticate.
          </span>
        </div>
      )}

      {error && (
        <div className="bg-rose-50 text-rose-700 text-xs font-medium p-3.5 rounded-xl border border-rose-200">
          {error}
        </div>
      )}
      {statusMessage && (
        <div className="bg-emerald-50 text-emerald-700 text-xs font-medium p-3.5 rounded-xl border border-emerald-200 flex items-center gap-2">
          <CheckCircle2 size={16} className="shrink-0" />
          <span>{statusMessage}</span>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:col-span-5 space-y-6">
          <div className="bg-[#F7FAF7] rounded-xl border border-[#C8D4C8] shadow-xs p-5 space-y-4">
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 className="text-sm font-semibold text-[#0C2A3A]">TOTP Multi-Factor Authentication</h2>
                <p className="text-xs text-[#43606E] mt-1">
                  Protect privileged portal access using an RFC 6238 authenticator app and single-use backup codes.
                </p>
              </div>
              <span className={`px-2 py-0.5 rounded-full text-[10px] font-semibold uppercase tracking-wide border shrink-0 ${
                mfaEnabled
                  ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                  : 'bg-amber-50 text-amber-700 border-amber-200'
              }`}>
                {mfaEnabled ? 'MFA Active' : 'MFA Disabled'}
              </span>
            </div>

            {!isPasswordExpired && !mfaEnabled && !setupData && (
              <button
                type="button"
                onClick={handleStartSetup}
                className="w-full h-9 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-4 rounded-lg text-xs font-medium transition-colors"
              >
                Enroll TOTP Authenticator
              </button>
            )}

            {!isPasswordExpired && setupData && !mfaEnabled && (
              <form onSubmit={handleEnableMfa} className="space-y-3 bg-[#EDF2ED] p-4 rounded-lg border border-[#C8D4C8]">
                <div className="space-y-1">
                  <p className="text-[11px] font-semibold text-[#0C2A3A] uppercase tracking-wider">1. Add Secret Key to Authenticator App</p>
                  <code className="block bg-[#F7FAF7] p-2.5 rounded-lg border border-[#C8D4C8] text-xs font-mono break-all text-[#0C2A3A]">
                    {setupData.secret}
                  </code>
                  <p className="text-[11px] font-mono text-[#43606E] break-all">URI: {setupData.otpauthUri}</p>
                </div>
                <div className="space-y-1">
                  <label htmlFor="mfa-verify-code" className="block text-xs font-medium text-[#0C2A3A]">
                    2. Confirm 6-Digit Code
                  </label>
                  <input
                    id="mfa-verify-code"
                    type="text"
                    value={verifyCode}
                    onChange={(e) => setVerifyCode(e.target.value)}
                    placeholder="123456"
                    className="w-full h-9 bg-[#F7FAF7] border border-[#C8D4C8] px-3 rounded-lg font-mono text-sm font-medium text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20"
                    required
                  />
                </div>
                <button
                  type="submit"
                  className="w-full h-9 bg-[#0C2A3A] text-[#F7FAF7] px-4 rounded-lg text-xs font-medium hover:bg-[#16445C] transition-colors"
                >
                  Verify & Enable MFA
                </button>
              </form>
            )}

            {recoveryCodes.length > 0 && (
              <div className="bg-amber-50 border border-amber-200 rounded-lg p-3.5 space-y-2">
                <p className="text-[11px] font-semibold text-amber-900 uppercase tracking-wider">One-Time Recovery Codes (shown once)</p>
                <div className="grid grid-cols-2 gap-1.5 font-mono text-xs text-amber-950">
                  {recoveryCodes.map((code) => (
                    <div key={code} className="bg-white px-2.5 py-1 rounded border border-amber-200">{code}</div>
                  ))}
                </div>
              </div>
            )}

            {!isPasswordExpired && mfaEnabled && (
              <form onSubmit={handleDisableMfa} className="space-y-3 bg-[#EDF2ED] p-4 rounded-lg border border-[#C8D4C8]">
                <div className="flex items-center justify-between gap-2">
                  <p className="text-[11px] font-semibold text-[#0C2A3A] uppercase tracking-wider flex items-center gap-1.5">
                    <Key size={13} /> Disable Two-Factor Authentication
                  </p>
                  {remainingRecoveryCodes !== null && (
                    <span className="font-mono text-[11px] font-medium text-[#43606E] tabular-nums">
                      Backup codes: {remainingRecoveryCodes}
                    </span>
                  )}
                </div>
                <input
                  type="password"
                  value={disablePassword}
                  onChange={(e) => setDisablePassword(e.target.value)}
                  placeholder="Current password"
                  className="w-full h-9 bg-[#F7FAF7] border border-[#C8D4C8] px-3 rounded-lg text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20"
                  required
                />
                <input
                  type="text"
                  value={disableCode}
                  onChange={(e) => setDisableCode(e.target.value)}
                  placeholder="Current TOTP or recovery code"
                  className="w-full h-9 bg-[#F7FAF7] border border-[#C8D4C8] px-3 rounded-lg font-mono text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20"
                  required
                />
                <button
                  type="submit"
                  className="w-full h-9 bg-rose-600 text-white px-4 rounded-lg text-xs font-medium hover:bg-rose-700 transition-colors"
                >
                  Disable MFA
                </button>
              </form>
            )}
          </div>

          <div className="bg-[#F7FAF7] rounded-xl border border-[#C8D4C8] shadow-xs p-5 space-y-3">
            <h2 className="text-sm font-semibold text-[#0C2A3A]">Active Session Governance</h2>
            <p className="text-xs text-[#43606E] leading-relaxed">
              Immediately revoke all issued refresh token families and invalidate active JWT session claims across all browsers and devices.
            </p>
            <button
              type="button"
              onClick={logoutAll}
              className="w-full h-9 inline-flex items-center justify-center gap-2 text-xs font-medium text-rose-700 border border-rose-200 bg-rose-50/70 hover:bg-rose-100 rounded-lg transition-colors"
            >
              <LogOut size={14} />
              Revoke All Active Sessions
            </button>
          </div>
        </div>

        <div className="lg:col-span-7 bg-[#F7FAF7] rounded-xl border border-[#C8D4C8] shadow-xs p-5 sm:p-6">
          <form onSubmit={handleChangePassword} className="space-y-4">
            <div className="pb-3 border-b border-[#DCE5DC] flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-[#0C2A3A] flex items-center gap-2">
                  <Lock size={15} className="text-[#43606E]" />
                  Password Rotation
                </h2>
                <p className="text-xs text-[#43606E] mt-0.5">
                  Rotating your password revokes active refresh sessions and requires re-authentication.
                </p>
              </div>
              <ShieldCheck size={18} className="text-[#7FA0B0] shrink-0" />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="sec-current-password" className="block text-xs font-medium text-[#0C2A3A]">
                Current Password
              </label>
              <input
                id="sec-current-password"
                type="password"
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
                placeholder="Enter current password"
                className="w-full h-9 bg-[#EDF2ED] border border-[#C8D4C8] px-3 rounded-lg text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 transition-all"
                required
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="sec-new-password" className="block text-xs font-medium text-[#0C2A3A]">
                New Password
              </label>
              <input
                id="sec-new-password"
                type="password"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                placeholder="New strong password (12+ chars)"
                minLength={12}
                className="w-full h-9 bg-[#EDF2ED] border border-[#C8D4C8] px-3 rounded-lg text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 transition-all"
                required
              />
            </div>

            <div className="space-y-1.5">
              <label htmlFor="sec-confirm-password" className="block text-xs font-medium text-[#0C2A3A]">
                Confirm New Password
              </label>
              <input
                id="sec-confirm-password"
                type="password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
                placeholder="Confirm new password"
                minLength={12}
                className="w-full h-9 bg-[#EDF2ED] border border-[#C8D4C8] px-3 rounded-lg text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 transition-all"
                required
              />
            </div>

            <div className="bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg p-3.5">
              <p className="text-[11px] font-semibold uppercase tracking-wider text-[#43606E] mb-2">
                Enterprise Password Policy
              </p>
              <ul className="grid grid-cols-1 sm:grid-cols-2 gap-1.5 text-xs text-[#43606E]">
                <li className="flex items-center gap-1.5"><CheckCircle2 size={13} className="text-emerald-600 shrink-0" /> 12–128 chars</li>
                <li className="flex items-center gap-1.5"><CheckCircle2 size={13} className="text-emerald-600 shrink-0" /> Upper & lowercase</li>
                <li className="flex items-center gap-1.5"><CheckCircle2 size={13} className="text-emerald-600 shrink-0" /> Number & symbol</li>
                <li className="flex items-center gap-1.5"><CheckCircle2 size={13} className="text-emerald-600 shrink-0" /> Not in last 5 passwords</li>
              </ul>
            </div>

            <div className="pt-2 flex justify-end">
              <button
                type="submit"
                disabled={passwordLoading}
                className="w-full sm:w-auto bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-5 h-9 rounded-lg text-xs font-medium transition-colors disabled:opacity-60"
              >
                {passwordLoading ? 'Updating Password...' : 'Update Password'}
              </button>
            </div>
          </form>
        </div>
      </div>
    </div>
  );
}
