import React, { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { MapPin, Package, Search, Truck } from 'lucide-react';
import { api } from '../api/client';

export default function PublicTrack() {
  const { trackingToken } = useParams();
  const navigate = useNavigate();
  const [inputToken, setInputToken] = useState(trackingToken || '');
  const [result, setResult] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    setInputToken(trackingToken || '');
    if (!trackingToken) {
      setResult(null);
      setError('');
      return;
    }
    let cancelled = false;
    (async () => {
      setLoading(true);
      setError('');
      try {
        const data = await api.get(`/api/public/tracking/${encodeURIComponent(trackingToken.trim())}`);
        if (!cancelled) {
          setResult(data);
        }
      } catch (err) {
        if (!cancelled) {
          setResult(null);
          setError(err?.message || 'Tracking token not found.');
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [trackingToken]);

  const handleLookup = (e) => {
    e.preventDefault();
    const trimmed = inputToken.trim();
    if (!trimmed) return;
    navigate(`/track/${encodeURIComponent(trimmed)}`);
  };

  return (
    <div className="min-h-screen w-full bg-[#E2E9E2] text-[#0C2A3A] py-10 px-4">
      <div className="max-w-xl mx-auto space-y-4">
        <div className="bento-panel p-6 space-y-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-[#0C2A3A] text-[#E2E9E2] flex items-center justify-center shrink-0">
              <Truck size={18} />
            </div>
            <div>
              <h1 className="text-lg font-semibold text-[#0C2A3A]">Receiver Shipment Tracking</h1>
              <p className="text-xs text-[#43606E]">
                Enter your 36-character tracking token to inspect sanitized corridor progress.
              </p>
            </div>
          </div>

          <form onSubmit={handleLookup} className="flex gap-2">
            <div className="relative flex-1">
              <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-[#43606E]" size={15} />
              <input
                type="text"
                value={inputToken}
                onChange={(e) => setInputToken(e.target.value)}
                placeholder="e.g. 550e8400-e29b-41d4-a716-446655440000"
                className="w-full h-10 pl-9 pr-4 bg-[#EDF2ED] border border-[#C8D4C8] rounded-full text-xs font-mono text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
              />
            </div>
            <button
              type="submit"
              className="px-5 h-10 rounded-full bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold transition-colors"
            >
              Track
            </button>
          </form>

          {loading && (
            <p className="text-xs text-[#43606E]">Checking tracking registry...</p>
          )}

          {error && (
            <div role="alert" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-rose-700 text-xs font-medium">
              {error}
            </div>
          )}

          {result && (
            <div className="bento-subcard p-4 space-y-3">
              <div className="flex items-center justify-between gap-2">
                <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-[#0C2A3A]">
                  <Package size={14} />
                  Status: {result.status}
                </span>
                <span className="font-mono text-xs font-semibold text-[#43606E]">
                  {result.progressPercent ?? result.progress ?? 0}%
                </span>
              </div>

              <div className="w-full h-2 rounded-full bg-[#DCE5DC] overflow-hidden">
                <div
                  className="h-full bg-[#0C2A3A] transition-all"
                  style={{ width: `${Math.min(100, Math.max(0, result.progressPercent ?? result.progress ?? 0))}%` }}
                />
              </div>

              <div className="flex items-center justify-between text-xs text-[#43606E]">
                <span className="inline-flex items-center gap-1">
                  <MapPin size={13} /> {result.originCity}
                </span>
                <span>→</span>
                <span className="inline-flex items-center gap-1">
                  <MapPin size={13} /> {result.destinationCity}
                </span>
              </div>

              {result.estimatedWindow && (
                <p className="text-xs font-mono font-semibold text-[#0C2A3A]">
                  Estimated Window: {result.estimatedWindow}
                </p>
              )}

              <div className="flex flex-wrap gap-4 text-[11px] font-mono text-[#43606E]">
                {result.dispatchedAt && (
                  <span>Dispatched: {String(result.dispatchedAt).replace('T', ' ').slice(0, 19)} UTC</span>
                )}
                {result.lastUpdatedAt && (
                  <span>Updated: {String(result.lastUpdatedAt).replace('T', ' ').slice(0, 19)} UTC</span>
                )}
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
