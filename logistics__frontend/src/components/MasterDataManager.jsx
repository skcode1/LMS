import React, { useCallback, useEffect, useState } from 'react';
import {
  MapPin,
  Truck,
  PlusCircle,
  Upload,
  CheckCircle2,
  AlertCircle,
  RefreshCw,
  Briefcase,
  Trash2,
} from 'lucide-react';
import { api } from '../api/client';
import { useOptionalAuth } from '../context/AuthContext';

const HUB_TYPES = ['WAREHOUSE', 'DISTRIBUTION_CENTER', 'PORT', 'TRANSIT_HUB'];
const VEHICLE_CLASSES = ['HEAVY_TRUCK', 'MEDIUM_VAN', 'EXPRESS_COURIER'];
const VEHICLE_STATUSES = ['AVAILABLE', 'IN_TRANSIT', 'MAINTENANCE', 'OFFLINE'];
const SERVICE_TIERS = ['EXPRESS', 'STANDARD', 'FREIGHT'];

const BULK_TEMPLATES = {
  locations: `[
  {
    "code": "MUM-HUB-01",
    "name": "Mumbai Central Hub",
    "city": "Mumbai",
    "region": "Maharashtra",
    "country": "IN",
    "latitude": 19.076,
    "longitude": 72.8777,
    "hubType": "DISTRIBUTION_CENTER"
  }
]`,
  vehicles: `[
  {
    "vehicleCode": "TRUCK-001",
    "registrationNumber": "MH-01-AB-1234",
    "driverName": "Arjun Mehta",
    "vehicleClass": "HEAVY_TRUCK",
    "capacityKg": 12000,
    "homeHubCode": "MUM-HUB-01",
    "phone": "+919820011223",
    "status": "AVAILABLE"
  }
]`,
  partners: `[
  {
    "partnerCode": "PARTNER-DTDC",
    "name": "DTDC Express Cargo",
    "serviceTier": "EXPRESS",
    "contactEmail": "ops@dtdc-partner.example.com",
    "contactPhone": "+919820040001"
  }
]`,
};

function extractApiError(err, fallback) {
  const data = err?.response?.data || err?.data;
  if (Array.isArray(data?.rowErrors) && data.rowErrors.length > 0) {
    return data.rowErrors.map((r) => `Row ${r.row} (${r.field}): ${r.message}`).join(' | ');
  }
  if (data?.validationErrors && typeof data.validationErrors === 'object') {
    return Object.values(data.validationErrors).join(', ');
  }
  if (data?.errors && typeof data.errors === 'object') {
    return Array.isArray(data.errors) ? data.errors.join(', ') : Object.values(data.errors).join(', ');
  }
  return data?.message || err?.message || fallback;
}

export default function MasterDataManager({ compact = false }) {
  const { user } = useOptionalAuth();
  const isAdmin = user?.role === 'ADMIN';
  const canManageMasterData = isAdmin || user?.role === 'OPERATOR';

  const [activeTab, setActiveTab] = useState('locations');
  const [locations, setLocations] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [partners, setPartners] = useState([]);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [banner, setBanner] = useState(null);

  const [hubForm, setHubForm] = useState({
    city: '',
    code: '',
    name: '',
    region: '',
    country: 'IN',
    hubType: 'DISTRIBUTION_CENTER',
    latitude: '',
    longitude: '',
  });

  const [truckForm, setTruckForm] = useState({
    vehicleCode: '',
    registrationNumber: '',
    driverName: '',
    vehicleClass: 'HEAVY_TRUCK',
    capacityKg: '12000',
    homeHubCode: '',
    phone: '',
    status: 'AVAILABLE',
  });

  const [partnerForm, setPartnerForm] = useState({
    partnerCode: '',
    name: '',
    serviceTier: 'EXPRESS',
    contactEmail: '',
    contactPhone: '',
  });

  const [showBulkImport, setShowBulkImport] = useState(false);
  const [bulkMode, setBulkMode] = useState('json');
  const [bulkJson, setBulkJson] = useState(BULK_TEMPLATES.locations);
  const [bulkCsvFile, setBulkCsvFile] = useState(null);

  const loadMasterData = useCallback(async () => {
    setLoading(true);
    try {
      const [locRes, vehRes, partnerRes] = await Promise.all([
        api.get('/api/locations'),
        api.get('/api/vehicles'),
        api.get('/api/delivery-partners').catch(() => []),
      ]);
      const locList = Array.isArray(locRes) ? locRes : [];
      const vehList = Array.isArray(vehRes) ? vehRes : [];
      const partnerList = Array.isArray(partnerRes) ? partnerRes : [];
      setLocations(locList);
      setVehicles(vehList);
      setPartners(partnerList);
      if (locList.length > 0) {
        setTruckForm((prev) =>
          prev.homeHubCode ? prev : { ...prev, homeHubCode: locList[0].code || '' }
        );
      }
    } catch (err) {
      setBanner({
        type: 'error',
        message: extractApiError(err, 'Failed to load hub locations and fleet vehicles.'),
      });
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadMasterData();
  }, [loadMasterData]);

  const handleTabSwitch = (nextTab) => {
    setActiveTab(nextTab);
    if (BULK_TEMPLATES[nextTab]) {
      setBulkJson(BULK_TEMPLATES[nextTab]);
    }
    setBulkCsvFile(null);
    setBanner(null);
  };

  const handleCreatePartner = async (e) => {
    e.preventDefault();
    setSubmitting(true);
    setBanner(null);
    try {
      const code = partnerForm.partnerCode.trim().toUpperCase();
      await api.post('/api/delivery-partners', {
        partnerCode: code,
        name: partnerForm.name.trim(),
        serviceTier: partnerForm.serviceTier,
        contactEmail: partnerForm.contactEmail.trim() || null,
        contactPhone: partnerForm.contactPhone.trim() || null,
        active: true,
      });
      setBanner({
        type: 'success',
        message: `Delivery partner ${code} (${partnerForm.name.trim()}) registered.`,
      });
      setPartnerForm({
        partnerCode: '',
        name: '',
        serviceTier: 'EXPRESS',
        contactEmail: '',
        contactPhone: '',
      });
      await loadMasterData();
    } catch (err) {
      setBanner({
        type: 'error',
        message: extractApiError(err, 'Failed to register delivery partner.'),
      });
    } finally {
      setSubmitting(false);
    }
  };

  const handleDeletePartner = async (partner) => {
    if (!window.confirm(`Remove delivery partner ${partner.partnerCode}?`)) return;
    setSubmitting(true);
    setBanner(null);
    try {
      await api.del(`/api/delivery-partners/${partner.id}`, {
        params: partner.version !== undefined && partner.version !== null ? { version: partner.version } : undefined,
      });
      setBanner({
        type: 'success',
        message: `Delivery partner ${partner.partnerCode} removed.`,
      });
      await loadMasterData();
    } catch (err) {
      setBanner({
        type: 'error',
        message: extractApiError(err, 'Failed to remove delivery partner.'),
      });
    } finally {
      setSubmitting(false);
    }
  };

  const handleDeleteLocation = async (loc) => {
    if (!loc?.id) return;
    if (!window.confirm(`Remove hub location ${loc.code || loc.city}?`)) return;
    setSubmitting(true);
    setBanner(null);
    try {
      await api.del(`/api/locations/${loc.id}`, {
        params: loc.version !== undefined && loc.version !== null ? { version: loc.version } : undefined,
      });
      setBanner({ type: 'success', message: `Hub ${loc.code || loc.city} removed.` });
      await loadMasterData();
    } catch (err) {
      setBanner({
        type: 'error',
        message: extractApiError(err, 'Failed to remove hub location.'),
      });
    } finally {
      setSubmitting(false);
    }
  };

  const handleDeleteVehicle = async (vehicle) => {
    if (!vehicle?.id) return;
    if (!window.confirm(`Remove fleet truck ${vehicle.vehicleCode}?`)) return;
    setSubmitting(true);
    setBanner(null);
    try {
      await api.del(`/api/vehicles/${vehicle.id}`, {
        params: vehicle.version !== undefined && vehicle.version !== null ? { version: vehicle.version } : undefined,
      });
      setBanner({ type: 'success', message: `Vehicle ${vehicle.vehicleCode} removed.` });
      await loadMasterData();
    } catch (err) {
      setBanner({
        type: 'error',
        message: extractApiError(err, 'Failed to remove fleet vehicle.'),
      });
    } finally {
      setSubmitting(false);
    }
  };

  const handleCreateHub = async (e) => {
    e.preventDefault();
    setSubmitting(true);
    setBanner(null);
    try {
      const normalizedCode = hubForm.code.trim().toUpperCase();
      const normalizedCity = hubForm.city.trim();
      const payload = [
        {
          code: normalizedCode,
          name: hubForm.name.trim() || `${normalizedCity} Hub`,
          city: normalizedCity,
          region: hubForm.region.trim(),
          country: (hubForm.country || 'IN').trim().toUpperCase(),
          hubType: hubForm.hubType,
          latitude: Number(hubForm.latitude),
          longitude: Number(hubForm.longitude),
        },
      ];
      const res = await api.post('/api/admin/master-data/locations/import', payload);
      setBanner({
        type: 'success',
        message: `Hub ${normalizedCode} (${normalizedCity}) saved (created: ${res?.createdCount ?? 1}, updated: ${res?.updatedCount ?? 0}).`,
      });
      setHubForm({
        city: '',
        code: '',
        name: '',
        region: '',
        country: 'IN',
        hubType: 'DISTRIBUTION_CENTER',
        latitude: '',
        longitude: '',
      });
      await loadMasterData();
    } catch (err) {
      setBanner({
        type: 'error',
        message: extractApiError(err, 'Unable to register hub location.'),
      });
    } finally {
      setSubmitting(false);
    }
  };

  const handleCreateTruck = async (e) => {
    e.preventDefault();
    setSubmitting(true);
    setBanner(null);
    try {
      const normalizedCode = truckForm.vehicleCode.trim().toUpperCase();
      const payload = [
        {
          vehicleCode: normalizedCode,
          registrationNumber: truckForm.registrationNumber.trim().toUpperCase(),
          driverName: truckForm.driverName.trim(),
          vehicleClass: truckForm.vehicleClass,
          capacityKg: Number(truckForm.capacityKg),
          homeHubCode: truckForm.homeHubCode.trim().toUpperCase(),
          phone: truckForm.phone.trim() || null,
          status: truckForm.status,
        },
      ];
      const res = await api.post('/api/admin/master-data/vehicles/import', payload);
      setBanner({
        type: 'success',
        message: `Vehicle ${normalizedCode} saved (created: ${res?.createdCount ?? 1}, updated: ${res?.updatedCount ?? 0}).`,
      });
      setTruckForm((prev) => ({
        ...prev,
        vehicleCode: '',
        registrationNumber: '',
        driverName: '',
        phone: '',
        status: 'AVAILABLE',
      }));
      await loadMasterData();
    } catch (err) {
      setBanner({
        type: 'error',
        message: extractApiError(err, 'Unable to register fleet truck.'),
      });
    } finally {
      setSubmitting(false);
    }
  };

  const handleBulkImport = async (e) => {
    e.preventDefault();
    setSubmitting(true);
    setBanner(null);
    try {
      const endpoint =
        activeTab === 'locations'
          ? '/api/admin/master-data/locations/import'
          : activeTab === 'vehicles'
            ? '/api/admin/master-data/vehicles/import'
            : '/api/delivery-partners/import';

      let res;
      if (bulkMode === 'csv') {
        if (!bulkCsvFile) {
          throw new Error('Select a CSV file before uploading.');
        }
        const formData = new FormData();
        formData.append('file', bulkCsvFile);
        res = await api.post(endpoint, formData);
      } else {
        let parsed;
        try {
          parsed = JSON.parse(bulkJson);
        } catch {
          throw new Error('Invalid JSON syntax. Provide a JSON array of records.');
        }
        if (!Array.isArray(parsed) || parsed.length === 0) {
          throw new Error('JSON payload must be a non-empty array.');
        }
        res = await api.post(endpoint, parsed);
      }

      setBanner({
        type: 'success',
        message: `Imported ${res?.processedCount ?? 0} ${activeTab === 'partners' ? 'partners' : activeTab === 'locations' ? 'locations' : 'vehicles'} record(s) (created: ${res?.createdCount ?? 0}, updated: ${res?.updatedCount ?? 0}).`,
      });
      setShowBulkImport(false);
      await loadMasterData();
    } catch (err) {
      setBanner({
        type: 'error',
        message: extractApiError(err, 'Bulk master-data import failed.'),
      });
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="w-full space-y-3">
      <div className="bento-panel p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-center gap-3.5">
          <div className="w-11 h-11 rounded-2xl bg-[#0C2A3A] text-[#E2E9E2] flex items-center justify-center shrink-0 shadow-sm">
            {activeTab === 'locations' ? <MapPin size={19} /> : <Truck size={19} />}
          </div>
          <div>
            <h2 className={compact ? 'text-base font-semibold text-[#0C2A3A]' : 'text-xl font-semibold tracking-tight text-[#0C2A3A]'}>
              Hubs &amp; Fleet Master Data
            </h2>
            <p className="text-xs text-[#43606E] mt-0.5">
              Onboard organization warehouses, hubs, and fleet trucks for operator dispatch
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="flex bg-[#EDF2ED] border border-[#C8D4C8] p-1 rounded-lg">
            <button
              type="button"
              onClick={() => handleTabSwitch('locations')}
              className={`px-3.5 h-8 rounded-md text-xs font-semibold inline-flex items-center gap-1.5 transition-colors ${
                activeTab === 'locations'
                  ? 'bg-[#0C2A3A] text-[#F7FAF7]'
                  : 'text-[#43606E] hover:text-[#0C2A3A]'
              }`}
            >
              <MapPin size={13} />
              Hub Locations ({locations.length})
            </button>
            <button
              type="button"
              onClick={() => handleTabSwitch('vehicles')}
              className={`px-3.5 h-8 rounded-md text-xs font-semibold inline-flex items-center gap-1.5 transition-colors ${
                activeTab === 'vehicles'
                  ? 'bg-[#0C2A3A] text-[#F7FAF7]'
                  : 'text-[#43606E] hover:text-[#0C2A3A]'
              }`}
            >
              <Truck size={13} />
              Fleet Trucks ({vehicles.length})
            </button>
            <button
              type="button"
              onClick={() => handleTabSwitch('partners')}
              className={`px-3.5 h-8 rounded-md text-xs font-semibold inline-flex items-center gap-1.5 transition-colors ${
                activeTab === 'partners'
                  ? 'bg-[#0C2A3A] text-[#F7FAF7]'
                  : 'text-[#43606E] hover:text-[#0C2A3A]'
              }`}
            >
              <Briefcase size={13} />
              Delivery Partners ({partners.length})
            </button>
          </div>

          <button
            type="button"
            onClick={() => setShowBulkImport((prev) => !prev)}
            className="h-9 px-3.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] hover:bg-[#E2E9E2] text-[#0C2A3A] text-xs font-semibold inline-flex items-center gap-1.5 transition-colors"
          >
            <Upload size={13} />
            {showBulkImport ? 'Hide Bulk Import' : 'Bulk JSON/CSV'}
          </button>

          <button
            type="button"
            onClick={loadMasterData}
            disabled={loading}
            aria-label="Refresh master data"
            className="h-9 w-9 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] hover:bg-[#E2E9E2] text-[#0C2A3A] inline-flex items-center justify-center transition-colors disabled:opacity-50"
          >
            <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
          </button>
        </div>
      </div>

      {banner && (
        <div
          role={banner.type === 'error' ? 'alert' : 'status'}
          className={`p-3.5 rounded-xl border text-xs font-medium flex items-start gap-2.5 ${
            banner.type === 'error'
              ? 'bg-rose-50 border-rose-200 text-rose-800'
              : 'bg-emerald-50 border-emerald-200 text-emerald-800'
          }`}
        >
          {banner.type === 'error' ? (
            <AlertCircle size={15} className="text-rose-600 shrink-0 mt-0.5" />
          ) : (
            <CheckCircle2 size={15} className="text-emerald-600 shrink-0 mt-0.5" />
          )}
          <span>{banner.message}</span>
        </div>
      )}

      {showBulkImport && isAdmin && (
        <form onSubmit={handleBulkImport} className="bento-panel p-4 sm:p-5 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2 pb-2 border-b border-[#DCE5DC]">
              <h3 className="text-sm font-semibold text-[#0C2A3A]">
                Bulk Import —
                {activeTab === 'locations'
                  ? 'Hub Locations'
                  : activeTab === 'vehicles'
                    ? 'Fleet Trucks'
                    : 'Delivery Partners'}
              </h3>
            <div className="flex bg-[#EDF2ED] border border-[#C8D4C8] p-0.5 rounded-lg">
              <button
                type="button"
                onClick={() => setBulkMode('json')}
                className={`px-3 py-1 rounded-md text-xs font-semibold ${
                  bulkMode === 'json' ? 'bg-[#0C2A3A] text-[#F7FAF7]' : 'text-[#43606E]'
                }`}
              >
                JSON Array
              </button>
              <button
                type="button"
                onClick={() => setBulkMode('csv')}
                className={`px-3 py-1 rounded-md text-xs font-semibold ${
                  bulkMode === 'csv' ? 'bg-[#0C2A3A] text-[#F7FAF7]' : 'text-[#43606E]'
                }`}
              >
                CSV Upload
              </button>
            </div>
          </div>

          {bulkMode === 'json' ? (
            <textarea
              rows={7}
              value={bulkJson}
              onChange={(e) => setBulkJson(e.target.value)}
              className="w-full p-3 rounded-xl border border-[#C8D4C8] bg-[#EDF2ED] font-mono text-xs text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
            />
          ) : (
            <input
              type="file"
              accept=".csv,text/csv"
              onChange={(e) => setBulkCsvFile(e.target.files?.[0] || null)}
              className="block w-full text-xs text-[#43606E] file:mr-3 file:py-1.5 file:px-3.5 file:rounded-lg file:border file:border-[#C8D4C8] file:text-xs file:font-medium file:bg-[#F7FAF7] file:text-[#0C2A3A] hover:file:bg-[#E2E9E2]"
            />
          )}

          <div className="flex justify-end">
            <button
              type="submit"
              disabled={submitting}
              className="h-9 px-4 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold inline-flex items-center gap-1.5 transition-colors disabled:opacity-60"
            >
              <Upload size={13} />
              {submitting ? 'Importing...' : `Import ${activeTab === 'locations' ? 'Locations' : 'Vehicles'}`}
            </button>
          </div>
        </form>
      )}

      {activeTab === 'locations' ? (
        <div className="space-y-3">
          {isAdmin && (
            <form onSubmit={handleCreateHub} className="bento-panel p-4 sm:p-5 space-y-3">
              <div className="flex items-center justify-between pb-2 border-b border-[#DCE5DC]">
                <h3 className="text-sm font-semibold text-[#0C2A3A]">Add Hub Location</h3>
                <span className="font-mono text-[11px] text-[#43606E]">
                  POST /api/admin/master-data/locations/import
                </span>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
                <div className="space-y-1">
                  <label htmlFor="hub-city" className="text-xs font-medium text-[#0C2A3A]">City *</label>
                  <input
                    id="hub-city"
                    type="text"
                    required
                    placeholder="e.g. Mumbai"
                    value={hubForm.city}
                    onChange={(e) => setHubForm({ ...hubForm, city: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="hub-code" className="text-xs font-medium text-[#0C2A3A]">Hub Code *</label>
                  <input
                    id="hub-code"
                    type="text"
                    required
                    placeholder="e.g. MUM-HUB-01"
                    value={hubForm.code}
                    onChange={(e) => setHubForm({ ...hubForm, code: e.target.value.toUpperCase() })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="hub-name" className="text-xs font-medium text-[#0C2A3A]">Facility Name *</label>
                  <input
                    id="hub-name"
                    type="text"
                    placeholder="e.g. Mumbai Central Hub"
                    value={hubForm.name}
                    onChange={(e) => setHubForm({ ...hubForm, name: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="hub-region" className="text-xs font-medium text-[#0C2A3A]">Region / State *</label>
                  <input
                    id="hub-region"
                    type="text"
                    required
                    placeholder="e.g. Maharashtra"
                    value={hubForm.region}
                    onChange={(e) => setHubForm({ ...hubForm, region: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="hub-country" className="text-xs font-medium text-[#0C2A3A]">Country</label>
                  <input
                    id="hub-country"
                    type="text"
                    placeholder="IN"
                    value={hubForm.country}
                    onChange={(e) => setHubForm({ ...hubForm, country: e.target.value.toUpperCase() })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="hub-type" className="text-xs font-medium text-[#0C2A3A]">Hub Type</label>
                  <select
                    id="hub-type"
                    value={hubForm.hubType}
                    onChange={(e) => setHubForm({ ...hubForm, hubType: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-xs font-semibold text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  >
                    {HUB_TYPES.map((t) => (
                      <option key={t} value={t}>{t}</option>
                    ))}
                  </select>
                </div>
                <div className="space-y-1">
                  <label htmlFor="hub-lat" className="text-xs font-medium text-[#0C2A3A]">Latitude *</label>
                  <input
                    id="hub-lat"
                    type="number"
                    step="any"
                    min="-90"
                    max="90"
                    required
                    placeholder="19.0760"
                    value={hubForm.latitude}
                    onChange={(e) => setHubForm({ ...hubForm, latitude: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="hub-lng" className="text-xs font-medium text-[#0C2A3A]">Longitude *</label>
                  <input
                    id="hub-lng"
                    type="number"
                    step="any"
                    min="-180"
                    max="180"
                    required
                    placeholder="72.8777"
                    value={hubForm.longitude}
                    onChange={(e) => setHubForm({ ...hubForm, longitude: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
              </div>

              <div className="flex justify-end pt-1">
                <button
                  type="submit"
                  disabled={submitting}
                  className="h-9 px-4 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold inline-flex items-center gap-1.5 transition-colors disabled:opacity-60"
                >
                  <PlusCircle size={14} />
                  {submitting ? 'Saving Hub...' : 'Add Hub Location'}
                </button>
              </div>
            </form>
          )}

          <div className="bento-panel overflow-hidden">
            <div className="px-5 py-3.5 border-b border-[#C8D4C8] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0C2A3A]">Active Hub Directory</h3>
              <span className="px-2 py-0.5 rounded-md text-[11px] font-mono bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
                {locations.length} Hubs
              </span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left">
                <thead className="bg-[#EDF2ED] border-b border-[#C8D4C8] text-[#43606E] text-[11px] font-semibold uppercase tracking-wider">
                  <tr>
                    <th className="px-5 py-3">Hub Code</th>
                    <th className="px-5 py-3">Facility Name</th>
                    <th className="px-5 py-3">City / Region</th>
                    <th className="px-5 py-3">Type</th>
                    <th className="px-5 py-3">Coordinates</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#DCE5DC]">
                  {locations.map((loc) => (
                    <tr key={loc.code || loc.city} className="hover:bg-[#EDF2ED]/70">
                      <td className="px-5 py-3 font-mono text-xs font-semibold text-[#0C2A3A]">
                        {loc.code || '—'}
                      </td>
                      <td className="px-5 py-3 text-sm font-medium text-[#0C2A3A]">
                        {loc.name || loc.city}
                      </td>
                      <td className="px-5 py-3 text-xs text-[#43606E]">
                        {loc.city}{loc.state ? `, ${loc.state}` : ''}{loc.country ? ` (${loc.country})` : ''}
                      </td>
                      <td className="px-5 py-3">
                        <span className="px-2 py-0.5 rounded-md text-[10px] font-mono uppercase bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
                          {loc.hubType || 'WAREHOUSE'}
                        </span>
                      </td>
                      <td className="px-5 py-3 font-mono text-xs text-[#43606E] tabular-nums">
                        {loc.latitude}, {loc.longitude}
                      </td>
                      <td className="px-5 py-3 text-right">
                        {isAdmin && loc.id && (
                          <button
                            type="button"
                            onClick={() => handleDeleteLocation(loc)}
                            className="p-1.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-rose-700 hover:border-rose-200 hover:bg-rose-50 transition-colors"
                            aria-label={`Remove ${loc.code || loc.city}`}
                          >
                            <Trash2 size={14} />
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                  {locations.length === 0 && (
                    <tr>
                      <td colSpan={6} className="px-6 py-10 text-center text-xs text-[#43606E]">
                        No hubs registered for this organization yet. Add your first hub above.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      ) : activeTab === 'vehicles' ? (
        <div className="space-y-3">
          {isAdmin && (
            <form onSubmit={handleCreateTruck} className="bento-panel p-4 sm:p-5 space-y-3">
              <div className="flex items-center justify-between pb-2 border-b border-[#DCE5DC]">
                <h3 className="text-sm font-semibold text-[#0C2A3A]">Register Fleet Truck</h3>
                <span className="font-mono text-[11px] text-[#43606E]">
                  POST /api/admin/master-data/vehicles/import
                </span>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
                <div className="space-y-1">
                  <label htmlFor="veh-code" className="text-xs font-medium text-[#0C2A3A]">Vehicle Code *</label>
                  <input
                    id="veh-code"
                    type="text"
                    required
                    placeholder="e.g. TRUCK-001"
                    value={truckForm.vehicleCode}
                    onChange={(e) => setTruckForm({ ...truckForm, vehicleCode: e.target.value.toUpperCase() })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="veh-reg" className="text-xs font-medium text-[#0C2A3A]">Registration No. *</label>
                  <input
                    id="veh-reg"
                    type="text"
                    required
                    placeholder="e.g. MH-01-AB-1234"
                    value={truckForm.registrationNumber}
                    onChange={(e) => setTruckForm({ ...truckForm, registrationNumber: e.target.value.toUpperCase() })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="veh-driver" className="text-xs font-medium text-[#0C2A3A]">Driver Name *</label>
                  <input
                    id="veh-driver"
                    type="text"
                    required
                    placeholder="e.g. Arjun Mehta"
                    value={truckForm.driverName}
                    onChange={(e) => setTruckForm({ ...truckForm, driverName: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="veh-hub" className="text-xs font-medium text-[#0C2A3A]">Home Hub Code *</label>
                  {locations.length > 0 ? (
                    <select
                      id="veh-hub"
                      required
                      value={truckForm.homeHubCode}
                      onChange={(e) => setTruckForm({ ...truckForm, homeHubCode: e.target.value })}
                      className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-xs font-semibold text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                    >
                      <option value="">Select Hub...</option>
                      {locations.map((loc) => (
                        <option key={loc.code} value={loc.code}>
                          {loc.code} — {loc.city}
                        </option>
                      ))}
                    </select>
                  ) : (
                    <input
                      id="veh-hub"
                      type="text"
                      required
                      placeholder="Add a Hub first (e.g. MUM-HUB-01)"
                      value={truckForm.homeHubCode}
                      onChange={(e) => setTruckForm({ ...truckForm, homeHubCode: e.target.value.toUpperCase() })}
                      className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                    />
                  )}
                </div>
                <div className="space-y-1">
                  <label htmlFor="veh-class" className="text-xs font-medium text-[#0C2A3A]">Vehicle Class *</label>
                  <select
                    id="veh-class"
                    value={truckForm.vehicleClass}
                    onChange={(e) => setTruckForm({ ...truckForm, vehicleClass: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-xs font-semibold text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  >
                    {VEHICLE_CLASSES.map((vc) => (
                      <option key={vc} value={vc}>{vc}</option>
                    ))}
                  </select>
                </div>
                <div className="space-y-1">
                  <label htmlFor="veh-cap" className="text-xs font-medium text-[#0C2A3A]">Capacity (kg) *</label>
                  <input
                    id="veh-cap"
                    type="number"
                    min="1"
                    required
                    value={truckForm.capacityKg}
                    onChange={(e) => setTruckForm({ ...truckForm, capacityKg: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="veh-phone" className="text-xs font-medium text-[#0C2A3A]">Phone (E.164 optional)</label>
                  <input
                    id="veh-phone"
                    type="text"
                    placeholder="+919820011223"
                    value={truckForm.phone}
                    onChange={(e) => setTruckForm({ ...truckForm, phone: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="veh-status" className="text-xs font-medium text-[#0C2A3A]">Status</label>
                  <select
                    id="veh-status"
                    value={truckForm.status}
                    onChange={(e) => setTruckForm({ ...truckForm, status: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-xs font-semibold text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  >
                    {VEHICLE_STATUSES.map((st) => (
                      <option key={st} value={st}>{st}</option>
                    ))}
                  </select>
                </div>
              </div>

              <div className="flex justify-end pt-1">
                <button
                  type="submit"
                  disabled={submitting}
                  className="h-9 px-4 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold inline-flex items-center gap-1.5 transition-colors disabled:opacity-60"
                >
                  <PlusCircle size={14} />
                  {submitting ? 'Registering Truck...' : 'Register Truck'}
                </button>
              </div>
            </form>
          )}

          <div className="bento-panel overflow-hidden">
            <div className="px-5 py-3.5 border-b border-[#C8D4C8] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0C2A3A]">Registered Fleet Ledger</h3>
              <span className="px-2 py-0.5 rounded-md text-[11px] font-mono bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
                {vehicles.length} Vehicles
              </span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left">
                <thead className="bg-[#EDF2ED] border-b border-[#C8D4C8] text-[#43606E] text-[11px] font-semibold uppercase tracking-wider">
                  <tr>
                    <th className="px-5 py-3">Vehicle Code</th>
                    <th className="px-5 py-3">Registration</th>
                    <th className="px-5 py-3">Driver</th>
                    <th className="px-5 py-3">Class / Capacity</th>
                    <th className="px-5 py-3">Home Hub</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#DCE5DC]">
                  {vehicles.map((v) => (
                    <tr key={v.id || v.vehicleCode} className="hover:bg-[#EDF2ED]/70">
                      <td className="px-5 py-3 font-mono text-xs font-semibold text-[#0C2A3A]">
                        {v.vehicleCode}
                      </td>
                      <td className="px-5 py-3 font-mono text-xs text-[#43606E]">
                        {v.registrationNumber || '—'}
                      </td>
                      <td className="px-5 py-3 text-sm font-medium text-[#0C2A3A]">
                        {v.driverName}
                        {v.phone && (
                          <span className="block font-mono text-[11px] text-[#43606E]">{v.phone}</span>
                        )}
                      </td>
                      <td className="px-5 py-3 font-mono text-xs text-[#43606E]">
                        {v.vehicleClass || 'HEAVY_TRUCK'}
                        {v.capacityKg ? ` · ${v.capacityKg} kg` : ''}
                      </td>
                      <td className="px-5 py-3 font-mono text-xs text-[#0C2A3A]">
                        {v.homeHubCode || '—'}
                      </td>
                      <td className="px-5 py-3">
                        <span className="px-2 py-0.5 rounded-md text-[10px] font-mono uppercase bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
                          {v.status || 'AVAILABLE'}
                        </span>
                      </td>
                      <td className="px-5 py-3 text-right">
                        {canManageMasterData && v.id && (
                          <button
                            type="button"
                            onClick={() => handleDeleteVehicle(v)}
                            className="p-1.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-rose-700 hover:border-rose-200 hover:bg-rose-50 transition-colors"
                            aria-label={`Remove ${v.vehicleCode}`}
                          >
                            <Trash2 size={14} />
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                  {vehicles.length === 0 && (
                    <tr>
                      <td colSpan={7} className="px-6 py-10 text-center text-xs text-[#43606E]">
                        No trucks registered for this organization yet. Add a hub first, then register your fleet above.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      ) : (
        <div className="space-y-3">
          {canManageMasterData && (
            <form onSubmit={handleCreatePartner} className="bento-panel p-4 sm:p-5 space-y-3">
              <div className="flex items-center justify-between pb-2 border-b border-[#DCE5DC]">
                <h3 className="text-sm font-semibold text-[#0C2A3A]">Register Delivery Partner</h3>
                <span className="font-mono text-[11px] text-[#43606E]">
                  POST /api/delivery-partners
                </span>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-3">
                <div className="space-y-1">
                  <label htmlFor="partner-code" className="text-xs font-medium text-[#0C2A3A]">Partner Code *</label>
                  <input
                    id="partner-code"
                    type="text"
                    required
                    placeholder="e.g. PARTNER-BLUE"
                    value={partnerForm.partnerCode}
                    onChange={(e) => setPartnerForm({ ...partnerForm, partnerCode: e.target.value.toUpperCase() })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="partner-name" className="text-xs font-medium text-[#0C2A3A]">Partner Name *</label>
                  <input
                    id="partner-name"
                    type="text"
                    required
                    placeholder="e.g. BlueDart Express"
                    value={partnerForm.name}
                    onChange={(e) => setPartnerForm({ ...partnerForm, name: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="partner-tier" className="text-xs font-medium text-[#0C2A3A]">Service Tier *</label>
                  <select
                    id="partner-tier"
                    value={partnerForm.serviceTier}
                    onChange={(e) => setPartnerForm({ ...partnerForm, serviceTier: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-xs font-semibold text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  >
                    {SERVICE_TIERS.map((t) => (
                      <option key={t} value={t}>{t}</option>
                    ))}
                  </select>
                </div>
                <div className="space-y-1">
                  <label htmlFor="partner-email" className="text-xs font-medium text-[#0C2A3A]">Contact Email</label>
                  <input
                    id="partner-email"
                    type="email"
                    placeholder="ops@carrier.com"
                    value={partnerForm.contactEmail}
                    onChange={(e) => setPartnerForm({ ...partnerForm, contactEmail: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
                <div className="space-y-1">
                  <label htmlFor="partner-phone" className="text-xs font-medium text-[#0C2A3A]">Contact Phone</label>
                  <input
                    id="partner-phone"
                    type="text"
                    placeholder="+919820030001"
                    value={partnerForm.contactPhone}
                    onChange={(e) => setPartnerForm({ ...partnerForm, contactPhone: e.target.value })}
                    className="w-full h-9 px-3 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg font-mono text-sm text-[#0C2A3A] focus:bg-white focus:border-[#0C2A3A] outline-none"
                  />
                </div>
              </div>

              <div className="flex justify-end pt-1">
                <button
                  type="submit"
                  disabled={submitting}
                  className="h-9 px-4 rounded-lg bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] text-xs font-semibold inline-flex items-center gap-1.5 transition-colors disabled:opacity-60"
                >
                  <PlusCircle size={14} />
                  {submitting ? 'Saving Partner...' : 'Register Partner'}
                </button>
              </div>
            </form>
          )}

          <div className="bento-panel overflow-hidden">
            <div className="px-5 py-3.5 border-b border-[#C8D4C8] flex items-center justify-between">
              <h3 className="text-sm font-semibold text-[#0C2A3A]">Delivery Partner Directory</h3>
              <span className="px-2 py-0.5 rounded-md text-[11px] font-mono bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
                {partners.length} Partners
              </span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left">
                <thead className="bg-[#EDF2ED] border-b border-[#C8D4C8] text-[#43606E] text-[11px] font-semibold uppercase tracking-wider">
                  <tr>
                    <th className="px-5 py-3">Partner Code</th>
                    <th className="px-5 py-3">Carrier / Name</th>
                    <th className="px-5 py-3">Service Tier</th>
                    <th className="px-5 py-3">Contact</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#DCE5DC]">
                  {partners.map((p) => (
                    <tr key={p.id || p.partnerCode} className="hover:bg-[#EDF2ED]/70">
                      <td className="px-5 py-3 font-mono text-xs font-semibold text-[#0C2A3A]">
                        {p.partnerCode}
                      </td>
                      <td className="px-5 py-3 text-sm font-medium text-[#0C2A3A]">
                        {p.name}
                      </td>
                      <td className="px-5 py-3">
                        <span className="px-2 py-0.5 rounded-md text-[10px] font-mono uppercase bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A]">
                          {p.serviceTier || 'STANDARD'}
                        </span>
                      </td>
                      <td className="px-5 py-3 text-xs text-[#43606E]">
                        {p.contactEmail || p.contactPhone || '—'}
                      </td>
                      <td className="px-5 py-3 text-right">
                        {canManageMasterData && (
                          <button
                            type="button"
                            onClick={() => handleDeletePartner(p)}
                            className="p-1.5 rounded-lg border border-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] hover:text-rose-700 hover:border-rose-200 hover:bg-rose-50 transition-colors"
                            aria-label={`Remove ${p.partnerCode}`}
                          >
                            <Trash2 size={14} />
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                  {partners.length === 0 && (
                    <tr>
                      <td colSpan={5} className="px-6 py-10 text-center text-xs text-[#43606E]">
                        No delivery partners registered yet. Add a carrier partner above.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
