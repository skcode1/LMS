import React, { useEffect, useState } from 'react';
import { Shield, Key, Lock, LogOut, CheckCircle2, AlertTriangle } from 'lucide-react';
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
    <div className="max-w-3xl mx-auto p-6 md:p-10 space-y-6">
      <div className="bg-white rounded-3xl border border-slate-200 shadow-sm p-6 md:p-8 space-y-6">
        <div className="flex items-center justify-between gap-4 border-b border-slate-100 pb-5">
          <div className="flex items-center gap-3">
            <div className="w-11 h-11 rounded-2xl bg-slate-900 text-white flex items-center justify-center">
              <Shield size={22} />
            </div>
            <div>
              <h1 className="text-xl font-black text-slate-900">Account Security & MFA</h1>
              <p className="text-xs text-slate-500 font-medium">{user?.email} ({user?.role})</p>
            </div>
          </div>
          <span className={`px-3 py-1 rounded-full text-xs font-bold ${
            mfaEnabled ? 'bg-green-50 text-green-700 border border-green-200' : 'bg-amber-50 text-amber-700 border border-amber-200'
          }`}>
            {mfaEnabled ? 'MFA Enabled' : 'MFA Disabled'}
          </span>
        </div>

        {isPasswordExpired && (
          <div
            role="alert"
            className="bg-amber-50 text-amber-900 text-xs font-semibold p-4 rounded-xl border border-amber-200 flex items-start gap-2.5"
          >
            <AlertTriangle size={16} className="text-amber-600 shrink-0 mt-0.5" />
            <span>
              Your password has expired or requires mandatory rotation before accessing portal dashboards. Update your password below and re-authenticate.
            </span>
          </div>
        )}

        {error && (
          <div className="bg-red-50 text-red-700 text-xs font-semibold p-3 rounded-xl border border-red-200">
            {error}
          </div>
        )}
        {statusMessage && (
          <div className="bg-green-50 text-green-700 text-xs font-semibold p-3 rounded-xl border border-green-200 flex items-center gap-2">
            <CheckCircle2 size={16} />
            <span>{statusMessage}</span>
          </div>
        )}

        {!isPasswordExpired && !mfaEnabled && !setupData && (
          <button
            type="button"
            onClick={handleStartSetup}
            className="bg-slate-900 text-white px-5 py-3 rounded-xl text-sm font-bold hover:bg-slate-800 transition-colors"
          >
            Enroll TOTP Authenticator
          </button>
        )}

        {!isPasswordExpired && setupData && !mfaEnabled && (
          <form onSubmit={handleEnableMfa} className="space-y-4 bg-slate-50 p-5 rounded-2xl border border-slate-200">
            <div className="space-y-1">
              <p className="text-xs font-bold text-slate-700 uppercase">1. Add Secret Key to Authenticator App</p>
              <code className="block bg-white p-3 rounded-xl border border-slate-200 text-xs font-mono break-all">
                {setupData.secret}
              </code>
              <p className="text-[11px] text-slate-500 break-all">URI: {setupData.otpauthUri}</p>
            </div>
            <div className="space-y-1">
              <label className="text-xs font-bold text-slate-700 uppercase">2. Confirm 6-Digit Code</label>
              <input
                type="text"
                value={verifyCode}
                onChange={(e) => setVerifyCode(e.target.value)}
                placeholder="123456"
                className="w-full bg-white border border-slate-200 p-3 rounded-xl text-sm font-bold"
                required
              />
            </div>
            <button
              type="submit"
              className="bg-blue-600 text-white px-5 py-2.5 rounded-xl text-sm font-bold hover:bg-blue-700"
            >
              Verify & Enable MFA
            </button>
          </form>
        )}

        {recoveryCodes.length > 0 && (
          <div className="bg-amber-50 border border-amber-200 rounded-2xl p-4 space-y-2">
            <p className="text-xs font-bold text-amber-900 uppercase">One-Time Recovery Codes (shown once)</p>
            <div className="grid grid-cols-2 gap-2 font-mono text-xs text-amber-950">
              {recoveryCodes.map((code) => (
                <div key={code} className="bg-white px-3 py-1.5 rounded-lg border border-amber-200">{code}</div>
              ))}
            </div>
          </div>
        )}

        {!isPasswordExpired && mfaEnabled && (
          <form onSubmit={handleDisableMfa} className="space-y-3 bg-slate-50 p-5 rounded-2xl border border-slate-200">
            <div className="flex items-center justify-between">
              <p className="text-xs font-bold text-slate-700 uppercase flex items-center gap-1.5">
                <Key size={14} /> Disable Two-Factor Authentication
              </p>
              {remainingRecoveryCodes !== null && (
                <span className="text-[11px] font-bold text-slate-500">
                  Recovery codes remaining: {remainingRecoveryCodes}
                </span>
              )}
            </div>
            <input
              type="password"
              value={disablePassword}
              onChange={(e) => setDisablePassword(e.target.value)}
              placeholder="Current password"
              className="w-full bg-white border border-slate-200 p-3 rounded-xl text-sm"
              required
            />
            <input
              type="text"
              value={disableCode}
              onChange={(e) => setDisableCode(e.target.value)}
              placeholder="Current TOTP or recovery code"
              className="w-full bg-white border border-slate-200 p-3 rounded-xl text-sm"
              required
            />
            <button
              type="submit"
              className="bg-red-600 text-white px-4 py-2 rounded-xl text-xs font-bold hover:bg-red-700"
            >
              Disable MFA
            </button>
          </form>
        )}

        <form onSubmit={handleChangePassword} className="space-y-3 bg-slate-50 p-5 rounded-2xl border border-slate-200">
          <p className="text-xs font-bold text-slate-700 uppercase flex items-center gap-1.5">
            <Lock size={14} /> Change Password
          </p>
          <p className="text-[11px] text-slate-500">
            Use 12–128 characters with uppercase, lowercase, a digit, and a special character. Cannot match your email or your last 5 passwords.
          </p>
          <input
            type="password"
            aria-label="Current password"
            value={currentPassword}
            onChange={(e) => setCurrentPassword(e.target.value)}
            placeholder="Current password"
            className="w-full bg-white border border-slate-200 p-3 rounded-xl text-sm"
            required
          />
          <input
            type="password"
            aria-label="New password"
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            placeholder="New strong password (12+ chars)"
            minLength={12}
            className="w-full bg-white border border-slate-200 p-3 rounded-xl text-sm"
            required
          />
          <input
            type="password"
            aria-label="Confirm new password"
            value={confirmPassword}
            onChange={(e) => setConfirmPassword(e.target.value)}
            placeholder="Confirm new password"
            minLength={12}
            className="w-full bg-white border border-slate-200 p-3 rounded-xl text-sm"
            required
          />
          <button
            type="submit"
            disabled={passwordLoading}
            className="bg-slate-900 text-white px-5 py-2.5 rounded-xl text-xs font-bold hover:bg-slate-800 disabled:opacity-60"
          >
            {passwordLoading ? 'Updating Password...' : 'Update Password'}
          </button>
        </form>

        <div className="pt-4 border-t border-slate-100 flex justify-end">
          <button
            type="button"
            onClick={logoutAll}
            className="flex items-center gap-2 text-xs font-bold text-red-600 hover:text-red-700 bg-red-50 px-4 py-2.5 rounded-xl border border-red-200"
          >
            <LogOut size={14} />
            Revoke All Active Sessions
          </button>
        </div>
      </div>
    </div>
  );
}
