import React, { useState } from 'react';
import { Upload, X, FileSpreadsheet, Code2, CheckCircle2, AlertCircle } from 'lucide-react';
import { api } from '../api/client';

const SAMPLE_TEMPLATES = {
  locations: `[
  {
    "code": "MAA-DC-01",
    "name": "Chennai Regional Hub",
    "city": "Chennai",
    "region": "Tamil Nadu",
    "country": "IN",
    "latitude": 13.0827,
    "longitude": 80.2707,
    "hubType": "DISTRIBUTION_CENTER"
  }
]`,
  vehicles: `[
  {
    "vehicleCode": "TRK-CHN-01",
    "registrationNumber": "TN09AB4321",
    "driverName": "Karthik Subramanian",
    "vehicleClass": "HEAVY_TRUCK",
    "capacityKg": 12000,
    "homeHubCode": "MAA-DC-01",
    "phone": "+919840123456"
  }
]`,
  inventory: `[
  {
    "sku": "SKU-ELX-1001",
    "name": "Industrial Barcode Terminal",
    "variant": "Handheld Wi-Fi",
    "brand": "Honeywell",
    "category": "ELECTRONICS",
    "warehouseCode": "MAA-DC-01",
    "location": "Aisle A-04",
    "unitPrice": 18500.00,
    "currency": "INR",
    "initialAvailableQty": 120,
    "reorderThreshold": 20
  }
]`,
};

const ENDPOINTS = {
  locations: '/api/admin/master-data/locations/import',
  vehicles: '/api/admin/master-data/vehicles/import',
  inventory: '/api/admin/master-data/inventory/import',
};

export default function MasterDataImportModal({
  isOpen,
  onClose,
  onImported,
  defaultDomain = 'inventory',
  userRole = 'OPERATOR',
}) {
  const isAdmin = userRole === 'ADMIN';
  const [domain, setDomain] = useState(
    defaultDomain === 'locations' && !isAdmin ? 'inventory' : defaultDomain
  );
  const [mode, setMode] = useState('csv');
  const [csvFile, setCsvFile] = useState(null);
  const [jsonText, setJsonText] = useState(
    SAMPLE_TEMPLATES[defaultDomain === 'locations' && !isAdmin ? 'inventory' : defaultDomain]
  );
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState(null);
  const [result, setResult] = useState(null);

  if (!isOpen) return null;

  const handleDomainChange = (nextDomain) => {
    setDomain(nextDomain);
    setJsonText(SAMPLE_TEMPLATES[nextDomain]);
    setCsvFile(null);
    setErrorMessage(null);
    setResult(null);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setErrorMessage(null);
    setResult(null);
    setSubmitting(true);

    try {
      const endpoint = ENDPOINTS[domain];
      let res;
      if (mode === 'csv') {
        if (!csvFile) {
          throw new Error('Select a CSV file to upload.');
        }
        const formData = new FormData();
        formData.append('file', csvFile);
        res = await api.post(endpoint, formData);
      } else {
        let parsed;
        try {
          parsed = JSON.parse(jsonText);
        } catch {
          throw new Error('Invalid JSON syntax. Provide a JSON array of records.');
        }
        if (!Array.isArray(parsed) || parsed.length === 0) {
          throw new Error('JSON payload must be a non-empty array of records.');
        }
        res = await api.post(endpoint, parsed);
      }

      setResult(res);
      if (onImported) {
        await onImported(res);
      }
    } catch (err) {
      setErrorMessage(err?.message || 'Master-data import failed.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0C2A3A]/50 backdrop-blur-xs p-4">
      <div className="bg-[#F7FAF7] w-full max-w-2xl rounded-3xl border border-[#C8D4C8] shadow-2xl overflow-hidden">
        <div className="px-6 py-4 bg-[#0C2A3A] text-[#F7FAF7] flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <Upload size={18} className="text-[#E2E9E2]" />
            <div>
              <h2 className="text-base font-semibold">Import Master Data</h2>
              <p className="text-xs text-[#B8C7C0]">
                Idempotent CSV/JSON onboarding with row-level schema validation and audit logging
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-full text-[#B8C7C0] hover:text-white hover:bg-[#143D52] transition-colors"
          >
            <X size={18} />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-6 space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-[#43606E] mb-1.5">
                Dataset
              </label>
              <div className="flex gap-1.5 bg-[#E2E9E2] p-1 rounded-full">
                {isAdmin && (
                  <button
                    type="button"
                    onClick={() => handleDomainChange('locations')}
                    className={`flex-1 py-1.5 px-2.5 rounded-full text-xs font-medium transition-colors ${
                      domain === 'locations'
                        ? 'bg-[#0C2A3A] text-[#E2E9E2] shadow-xs'
                        : 'text-[#43606E] hover:text-[#0C2A3A]'
                    }`}
                  >
                    Locations
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => handleDomainChange('vehicles')}
                  className={`flex-1 py-1.5 px-2.5 rounded-full text-xs font-medium transition-colors ${
                    domain === 'vehicles'
                      ? 'bg-[#0C2A3A] text-[#E2E9E2] shadow-xs'
                      : 'text-[#43606E] hover:text-[#0C2A3A]'
                  }`}
                >
                  Vehicles
                </button>
                <button
                  type="button"
                  onClick={() => handleDomainChange('inventory')}
                  className={`flex-1 py-1.5 px-2.5 rounded-full text-xs font-medium transition-colors ${
                    domain === 'inventory'
                      ? 'bg-[#0C2A3A] text-[#E2E9E2] shadow-xs'
                      : 'text-[#43606E] hover:text-[#0C2A3A]'
                  }`}
                >
                  Inventory
                </button>
              </div>
            </div>

            <div>
              <label className="block text-xs font-semibold uppercase tracking-wider text-[#43606E] mb-1.5">
                Format
              </label>
              <div className="flex gap-1.5 bg-[#E2E9E2] p-1 rounded-full">
                <button
                  type="button"
                  onClick={() => {
                    setMode('csv');
                    setErrorMessage(null);
                  }}
                  className={`flex-1 py-1.5 px-2.5 rounded-full text-xs font-medium inline-flex items-center justify-center gap-1.5 transition-colors ${
                    mode === 'csv'
                      ? 'bg-[#0C2A3A] text-[#E2E9E2] shadow-xs'
                      : 'text-[#43606E] hover:text-[#0C2A3A]'
                  }`}
                >
                  <FileSpreadsheet size={13} />
                  CSV Upload
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setMode('json');
                    setErrorMessage(null);
                  }}
                  className={`flex-1 py-1.5 px-2.5 rounded-full text-xs font-medium inline-flex items-center justify-center gap-1.5 transition-colors ${
                    mode === 'json'
                      ? 'bg-[#0C2A3A] text-[#E2E9E2] shadow-xs'
                      : 'text-[#43606E] hover:text-[#0C2A3A]'
                  }`}
                >
                  <Code2 size={13} />
                  JSON Batch
                </button>
              </div>
            </div>
          </div>

          {mode === 'csv' ? (
            <div className="border-2 border-dashed border-[#B7C7B7] rounded-2xl p-5 bg-[#EDF2ED] text-center space-y-2">
              <FileSpreadsheet size={24} className="mx-auto text-[#43606E]" />
              <p className="text-xs font-medium text-[#0C2A3A]">
                Select a UTF-8 CSV file for <span className="font-mono font-semibold">{domain}</span>
              </p>
              <input
                type="file"
                accept=".csv,text/csv"
                onChange={(e) => setCsvFile(e.target.files?.[0] || null)}
                className="block w-full text-xs text-[#43606E] file:mr-3 file:py-1.5 file:px-3.5 file:rounded-full file:border file:border-[#C8D4C8] file:text-xs file:font-medium file:bg-[#F7FAF7] file:text-[#0C2A3A] hover:file:bg-[#E2E9E2]"
              />
            </div>
          ) : (
            <div>
              <label className="block text-xs font-medium text-[#0C2A3A] mb-1">
                JSON Payload Array
              </label>
              <textarea
                rows={10}
                value={jsonText}
                onChange={(e) => setJsonText(e.target.value)}
                className="w-full p-3 rounded-2xl border border-[#C8D4C8] bg-[#EDF2ED] font-mono text-xs text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 outline-none"
              />
            </div>
          )}

          {errorMessage && (
            <div className="flex items-start gap-2.5 p-3 rounded-2xl bg-rose-50 border border-rose-200 text-rose-800 text-xs">
              <AlertCircle size={15} className="shrink-0 mt-0.5 text-rose-600" />
              <div className="break-words">{errorMessage}</div>
            </div>
          )}

          {result && (
            <div className="flex items-start gap-2.5 p-3 rounded-2xl bg-emerald-50 border border-emerald-200 text-emerald-800 text-xs">
              <CheckCircle2 size={15} className="shrink-0 mt-0.5 text-emerald-600" />
              <div>
                Imported <span className="font-semibold tabular-nums">{result.processedCount}</span> {result.entityType.toLowerCase()} record(s)
                {' '}(created: <span className="tabular-nums">{result.createdCount}</span>, updated: <span className="tabular-nums">{result.updatedCount}</span>).
              </div>
            </div>
          )}

          <div className="flex justify-end gap-2.5 pt-2 border-t border-[#DCE5DC]">
            <button
              type="button"
              onClick={onClose}
              className="px-4 h-9 rounded-full border border-[#C8D4C8] text-xs font-medium text-[#43606E] hover:bg-[#EDF2ED] transition-colors"
            >
              Close
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-5 h-9 rounded-full bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold inline-flex items-center gap-1.5 transition-colors disabled:opacity-60"
            >
              <Upload size={13} />
              {submitting ? 'Importing...' : 'Run Import'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
