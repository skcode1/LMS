import React, { useEffect, useState } from 'react';
import { Shield, Key, LogOut, CheckCircle2 } from 'lucide-react';
import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';

export default function SecuritySettings() {
  const { user, logoutAll } = useAuth();
  const [mfaEnabled, setMfaEnabled] = useState(false);
  const [setupData, setSetupData] = useState(null);
  const [verifyCode, setVerifyCode] = useState('');
  const [recoveryCodes, setRecoveryCodes] = useState([]);
  const [disablePassword, setDisablePassword] = useState('');
  const [disableCode, setDisableCode] = useState('');
  const [statusMessage, setStatusMessage] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    let active = true;
    api.get('/api/auth/mfa/status')
      .then((res) => {
        if (active) setMfaEnabled(Boolean(res?.enabled));
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, []);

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

        {!mfaEnabled && !setupData && (
          <button
            type="button"
            onClick={handleStartSetup}
            className="bg-slate-900 text-white px-5 py-3 rounded-xl text-sm font-bold hover:bg-slate-800 transition-colors"
          >
            Enroll TOTP Authenticator
          </button>
        )}

        {setupData && !mfaEnabled && (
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

        {mfaEnabled && (
          <form onSubmit={handleDisableMfa} className="space-y-3 bg-slate-50 p-5 rounded-2xl border border-slate-200">
            <p className="text-xs font-bold text-slate-700 uppercase flex items-center gap-1.5">
              <Key size={14} /> Disable Two-Factor Authentication
            </p>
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
