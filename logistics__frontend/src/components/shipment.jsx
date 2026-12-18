import React, { useState, useMemo, useEffect, useCallback } from 'react';
import { MapContainer, TileLayer, Marker, useMap } from 'react-leaflet';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import {
  Package, PlusCircle, Truck, Search, Clock, Edit3, User,
  Trash2, X, CheckCircle2, Navigation, Map as MapIcon, Play, AlertTriangle, Upload
} from "lucide-react";
import { api } from '../api/client';
import { useOptionalAuth } from '../context/AuthContext';
import { useStompSubscription } from '../hooks/useStompSubscription';
import ConflictBanner from './ConflictBanner';
import MasterDataImportModal from './MasterDataImportModal';
import {
  getAllowedShipmentTransitions,
  getStatusLabel,
  isTerminalStatus,
} from '../constants/statusTransitions';
import { buildMutationAlert } from '../utils/apiError';

import markerIcon from 'leaflet/dist/images/marker-icon.png';
import markerShadow from 'leaflet/dist/images/marker-shadow.png';

const DefaultIcon = L.icon({
  iconUrl: markerIcon,
  shadowUrl: markerShadow,
  iconSize: [25, 41],
  iconAnchor: [12, 41]
});
L.Marker.prototype.options.icon = DefaultIcon;

const TruckIcon = L.divIcon({
  html: `<div style="background:linear-gradient(135deg,#0C2A3A,#16445C);padding:10px;border-radius:50%;border:4px solid #E2E9E2;box-shadow:0 10px 30px rgba(12,42,58,0.45);">
          <svg xmlns="http://www.w3.org/2000/svg" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#ffffff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M14 18V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v11a1 1 0 0 0 1 1h2"/><path d="M15 18H9"/><path d="M19 18h2a1 1 0 0 0 1-1v-3.65a1 1 0 0 0-.22-.624l-2.235-2.794A1 1 0 0 0 17.063 9.5H15"/><circle cx="7" cy="18" r="2"/><circle cx="17" cy="18" r="2"/>
          </svg>
        </div>`,
  className: '',
  iconSize: [44, 44],
  iconAnchor: [22, 22]
});

const DEFAULT_INDIA_CENTER = [20.5937, 78.9629];

function isValidLatLng(pair) {
  return (
    Array.isArray(pair) &&
    pair.length === 2 &&
    Number.isFinite(pair[0]) &&
    Number.isFinite(pair[1]) &&
    Math.abs(pair[0]) <= 90 &&
    Math.abs(pair[1]) <= 180
  );
}

function coordsEqual(a, b) {
  if (!isValidLatLng(a) || !isValidLatLng(b)) return false;
  return Math.abs(a[0] - b[0]) < 1e-6 && Math.abs(a[1] - b[1]) < 1e-6;
}

function toValidCoordPair(lat, lng, fallback = null) {
  if (lat == null || lng == null || lat === '' || lng === '') return fallback;
  const numLat = Number(lat);
  const numLng = Number(lng);
  const candidate = [numLat, numLng];
  return isValidLatLng(candidate) ? candidate : fallback;
}

function getInterpolatedPoint(p1, p2, percent) {
  if (!isValidLatLng(p1) || !isValidLatLng(p2)) {
    return isValidLatLng(p1) ? p1 : DEFAULT_INDIA_CENTER;
  }
  if (coordsEqual(p1, p2)) return p1;
  const clamped = Math.max(0, Math.min(100, Number(percent) || 0)) / 100;
  const lat = p1[0] + (p2[0] - p1[0]) * clamped;
  const lng = p1[1] + (p2[1] - p1[1]) * clamped;
  return [lat, lng];
}

function MapViewHandler({ source, dest }) {
  const map = useMap();
  const sLat = isValidLatLng(source) ? source[0] : null;
  const sLng = isValidLatLng(source) ? source[1] : null;
  const dLat = isValidLatLng(dest) ? dest[0] : null;
  const dLng = isValidLatLng(dest) ? dest[1] : null;

  useEffect(() => {
    if (!map) return;
    const srcValid = sLat !== null && sLng !== null;
    const dstValid = dLat !== null && dLng !== null;
    if (srcValid && dstValid) {
      const srcPt = [sLat, sLng];
      const dstPt = [dLat, dLng];
      if (coordsEqual(srcPt, dstPt)) {
        map.setView?.(srcPt, 11);
        return;
      }
      try {
        const bounds = L.latLngBounds([srcPt, dstPt]);
        map.flyToBounds?.(bounds, { padding: [100, 100], duration: 1.5 });
      } catch {
        map.setView?.(srcPt, 7);
      }
    } else if (srcValid) {
      map.setView?.([sLat, sLng], 11);
    } else {
      map.setView?.(DEFAULT_INDIA_CENTER, 5);
    }
  }, [sLat, sLng, dLat, dLng, map]);
  return null;
}

const routeCache = new Map();
const MAX_CACHE_SIZE = 50;

function haversineDistanceKm(p1, p2) {
  if (!p1 || !p2) return 0;
  const [lat1, lon1] = p1;
  const [lat2, lon2] = p2;
  if (lat1 === lat2 && lon1 === lon2) return 0;
  const R = 6371;
  const dLat = (lat2 - lat1) * Math.PI / 180;
  const dLon = (lon2 - lon1) * Math.PI / 180;
  const a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(lat1 * Math.PI / 180) * Math.cos(lat2 * Math.PI / 180) *
    Math.sin(dLon / 2) * Math.sin(dLon / 2);
  return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function getPolylineStyle(isFallback) {
  return isFallback
    ? { color: '#d97706', weight: 5, opacity: 0.85, dashArray: '8, 8' }
    : { color: '#1e40af', weight: 6, opacity: 0.8 };
}

function RoutingEngine({ source, dest, onRouteUpdate, onRouteLoading, onRouteLoaded }) {
  const map = useMap();
  const sourceLat = source?.[0];
  const sourceLng = source?.[1];
  const destLat = dest?.[0];
  const destLng = dest?.[1];

  useEffect(() => {
    if (!map || !isValidLatLng([sourceLat, sourceLng]) || !isValidLatLng([destLat, destLng])) return;

    let cancelled = false;
    const srcPoint = [sourceLat, sourceLng];
    const dstPoint = [destLat, destLng];

    const applyRoute = (entry) => {
      if (map._cachedRoute) map.removeLayer(map._cachedRoute);
      if (map._backupRoute) map.removeLayer(map._backupRoute);
      if (Array.isArray(entry.coordinates) && entry.coordinates.length >= 2) {
        map._cachedRoute = L.polyline(entry.coordinates, getPolylineStyle(entry.fallback)).addTo(map);
      }
      if (onRouteUpdate) onRouteUpdate(entry);
    };

    if (coordsEqual(srcPoint, dstPoint)) {
      applyRoute({
        coordinates: [{ lat: sourceLat, lng: sourceLng }],
        distanceKm: 0,
        durationMinutes: 0,
        fallback: false,
        routingSource: 'LOCAL_HUB',
        warning: null,
        timestamp: Date.now(),
      });
      if (onRouteLoaded) onRouteLoaded();
      return () => {
        if (map._cachedRoute) map.removeLayer(map._cachedRoute);
        if (map._backupRoute) map.removeLayer(map._backupRoute);
      };
    }

    const cacheKey = `${sourceLat},${sourceLng}-${destLat},${destLng}`;

    if (routeCache.has(cacheKey)) {
      applyRoute(routeCache.get(cacheKey));
      if (onRouteLoaded) onRouteLoaded();
      return () => {
        if (map._cachedRoute) map.removeLayer(map._cachedRoute);
      };
    }

    const backupRoute = L.polyline([srcPoint, dstPoint], {
      color: '#94a3b8', weight: 2, opacity: 0.4, dashArray: '5, 5'
    }).addTo(map);
    map._backupRoute = backupRoute;

    const fetchRoute = async () => {
      if (onRouteLoading) onRouteLoading(true);
      try {
        const res = await api.get('/api/routes', {
          params: {
            sourceLng, sourceLat,
            destLng, destLat
          }
        });
        if (cancelled) return;
        const coordinates = (res.coordinates || []).map(c => ({ lat: c[1], lng: c[0] }));
        const entry = {
          coordinates: coordinates.length > 0 ? coordinates : [
            { lat: sourceLat, lng: sourceLng },
            { lat: destLat, lng: destLng }
          ],
          distanceKm: Number(res.distanceKm) || 0,
          durationMinutes: Number(res.durationMinutes) || 0,
          fallback: Boolean(res.fallback),
          routingSource: res.routingSource || (res.fallback ? 'HAVERSINE_FALLBACK' : 'OSRM'),
          warning: res.warning || null,
          timestamp: Date.now()
        };
        if (routeCache.size >= MAX_CACHE_SIZE) {
          const oldestKey = routeCache.keys().next().value;
          routeCache.delete(oldestKey);
        }
        routeCache.set(cacheKey, entry);
        applyRoute(entry);
      } catch (error) {
        if (cancelled) return;
        console.error('Route fetch failed, using straight line fallback:', error);
        const estDistanceKm = Math.round(haversineDistanceKm(srcPoint, dstPoint) * 1.3 * 100) / 100;
        const estDurationMinutes = estDistanceKm > 0 ? Math.max(1, Math.round((estDistanceKm / 50) * 60)) : 0;
        applyRoute({
          coordinates: [
            { lat: sourceLat, lng: sourceLng },
            { lat: destLat, lng: destLng }
          ],
          distanceKm: estDistanceKm,
          durationMinutes: estDurationMinutes,
          fallback: true,
          routingSource: 'CLIENT_FALLBACK',
          warning: 'Live road routing service unavailable; using estimated straight-line route.'
        });
      } finally {
        if (!cancelled && onRouteLoaded) onRouteLoaded();
      }
    };
    fetchRoute();

    return () => {
      cancelled = true;
      if (map && map._cachedRoute) map.removeLayer(map._cachedRoute);
      if (map && map._backupRoute) map.removeLayer(map._backupRoute);
    };
  }, [map, sourceLat, sourceLng, destLat, destLng, onRouteUpdate, onRouteLoading, onRouteLoaded]);

  return null;
}

export default function Shipments() {
  const { user } = useOptionalAuth();
  const isCustomer = user?.role === 'CUSTOMER';
  const canImportMasterData = user?.role === 'ADMIN' || user?.role === 'OPERATOR';
  const [shipments, setShipments] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [partners, setPartners] = useState([]);
  const [pendingOrders, setPendingOrders] = useState([]);
  const [vehiclesLoaded, setVehiclesLoaded] = useState(false);
  const [isImportModalOpen, setIsImportModalOpen] = useState(false);
  const [selectedShipment, setSelectedShipment] = useState(null);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState("");
  const [showForm, setShowForm] = useState(false);
  const [isMapVisible, setIsMapVisible] = useState(true);
  const [validationErrors, setValidationErrors] = useState([]);
  const [formLoading, setFormLoading] = useState(false);
  const [updatingStatus, setUpdatingStatus] = useState({});
  const [routeLoading, setRouteLoading] = useState(false);
  const [currentRoute, setCurrentRoute] = useState(null);
  const [routeMeta, setRouteMeta] = useState(null);
  const [editingShipment, setEditingShipment] = useState(null);
  const [editForm, setEditForm] = useState({});
  const [mutationAlert, setMutationAlert] = useState(null);
  const [locations, setLocations] = useState({});
  const [locationsLoading, setLocationsLoading] = useState(true);

  const [statusFilter, setStatusFilter] = useState('ALL');
  const [newShipment, setNewShipment] = useState(() => {
    const params = typeof window !== 'undefined' ? new URLSearchParams(window.location.search) : null;
    const preOrderId = params?.get('orderId') || '';
    const preOrderRef = params?.get('orderRef') || '';
    const preOrigin = params?.get('origin') || '';
    const preDest = params?.get('destination') || '';
    return {
      shipmentCode: preOrderRef ? `SHP-${preOrderRef}` : '',
      origin: preOrigin,
      destination: preDest,
      driverId: '',
      deliveryPartnerId: '',
      orderId: preOrderId,
      status: 'PENDING',
      progress: 0,
    };
  });

  useEffect(() => {
    if (typeof window === 'undefined') return;
    const params = new URLSearchParams(window.location.search);
    if (params.get('orderId') && !isCustomer) {
      setShowForm(true);
    }
  }, [isCustomer]);

  const loadLocations = useCallback(async () => {
    try {
      setLocationsLoading(true);
      const data = await api.get('/api/locations');
      const map = {};
      (data || []).forEach(l => { map[l.city.toLowerCase()] = l; });
      setLocations(map);
    } catch (e) {
      console.error('Failed to load locations', e);
    } finally {
      setLocationsLoading(false);
    }
  }, []);

  const loadVehicles = useCallback(async () => {
    try {
      const data = await api.get('/api/vehicles');
      setVehicles(Array.isArray(data) ? data : []);
    } catch {
      setVehicles([]);
    } finally {
      setVehiclesLoaded(true);
    }
  }, []);

  const loadPartnersAndPendingOrders = useCallback(async () => {
    try {
      const [partnerData, orderData] = await Promise.all([
        api.get('/api/delivery-partners?activeOnly=true').catch(() => []),
        api.get('/api/orders?status=PENDING&page=0&size=50').catch(() => ({ content: [] })),
      ]);
      setPartners(Array.isArray(partnerData) ? partnerData : []);
      setPendingOrders(Array.isArray(orderData?.content) ? orderData.content : []);
    } catch {
      setPartners([]);
      setPendingOrders([]);
    }
  }, []);

  useEffect(() => {
    if (isCustomer) {
      setLocationsLoading(false);
      setVehiclesLoaded(true);
      return;
    }
    loadLocations();
    loadVehicles();
    loadPartnersAndPendingOrders();
  }, [isCustomer, loadLocations, loadVehicles, loadPartnersAndPendingOrders]);

  const loadShipments = useCallback(async (autoSelectNewest = false) => {
    try {
      setLoading(true);
      const params = new URLSearchParams();
      if (searchTerm) params.set('keyword', searchTerm);
      const res = await api.get(`/api/shipments?${params.toString()}&page=0&size=100`);
      const data = res.content || [];
      const formatted = data.map(s => {
        const srcCoords = toValidCoordPair(s.sourceLat, s.sourceLng, DEFAULT_INDIA_CENTER);
        const dstCoords = toValidCoordPair(s.destLat, s.destLng, srcCoords);
        return {
          ...s,
          sourceCoords: srcCoords,
          destCoords: dstCoords,
          driver: s.driverName ? s.driverName : 'Unassigned'
        };
      });
      setShipments(formatted);
      if (formatted.length > 0) {
        if (autoSelectNewest) {
          setSelectedShipment(formatted[formatted.length - 1]);
        } else {
          setSelectedShipment((prev) => {
            if (!prev) return formatted[0];
            return formatted.find((item) => item.id === prev.id) || formatted[0];
          });
        }
      }
    } catch (err) {
      setMutationAlert(buildMutationAlert(err, 'Failed to load shipments.'));
    }
    finally { setLoading(false); }
  }, [searchTerm]);

  useEffect(() => { loadShipments(); }, [loadShipments]);

  const orgId = (user?.organizationId || 'DEFAULT').toUpperCase();
  const handleShipmentStream = useCallback(() => {
    loadShipments();
  }, [loadShipments]);
  useStompSubscription(`/topic/org/${orgId}/shipments`, handleShipmentStream, {
    enabled: Boolean(user && !isCustomer),
  });
  useStompSubscription('/user/queue/orders', handleShipmentStream, {
    enabled: Boolean(user && isCustomer),
  });

  const getCoords = useCallback((city) => {
    if (!city || !locations[city.toLowerCase()]) return null;
    const l = locations[city.toLowerCase()];
    return toValidCoordPair(l?.latitude, l?.longitude, null);
  }, [locations]);

  const { selectedSourceCoords, selectedDestCoords, selectedSameCity } = useMemo(() => {
    if (!selectedShipment) {
      return {
        selectedSourceCoords: DEFAULT_INDIA_CENTER,
        selectedDestCoords: DEFAULT_INDIA_CENTER,
        selectedSameCity: true,
      };
    }
    const citySrc = getCoords(selectedShipment.origin);
    const cityDst = getCoords(selectedShipment.destination);
    const resolvedSrc =
      toValidCoordPair(selectedShipment.sourceLat, selectedShipment.sourceLng, null) ||
      citySrc ||
      (isValidLatLng(selectedShipment.sourceCoords) ? selectedShipment.sourceCoords : null) ||
      DEFAULT_INDIA_CENTER;
    const resolvedDst =
      toValidCoordPair(selectedShipment.destLat, selectedShipment.destLng, null) ||
      cityDst ||
      (isValidLatLng(selectedShipment.destCoords) ? selectedShipment.destCoords : null) ||
      resolvedSrc;
    return {
      selectedSourceCoords: resolvedSrc,
      selectedDestCoords: resolvedDst,
      selectedSameCity: coordsEqual(resolvedSrc, resolvedDst),
    };
  }, [selectedShipment, getCoords]);

  const handleEdit = (s) => {
    setMutationAlert(null);
    setEditingShipment(s.id);
    setEditForm({ ...s });
  };

  const cancelEdit = () => {
    setEditingShipment(null);
    setEditForm({});
  };

  const saveEdit = async () => {
    if (!editingShipment || updatingStatus[editingShipment]) return;
    setUpdatingStatus((prev) => ({ ...prev, [editingShipment]: true }));
    try {
      setMutationAlert(null);
      const oCoords = getCoords(editForm.origin);
      const dCoords = getCoords(editForm.destination);
      const payload = {
        ...editForm,
        sourceLat: oCoords ? oCoords[0] : editForm.sourceLat,
        sourceLng: oCoords ? oCoords[1] : editForm.sourceLng,
        destLat: dCoords ? dCoords[0] : editForm.destLat,
        destLng: dCoords ? dCoords[1] : editForm.destLng,
        ...(editForm.version !== undefined && editForm.version !== null
          ? { version: editForm.version }
          : {}),
      };
      await api.put(`/api/shipments/${editingShipment}`, payload);
      setEditingShipment(null);
      await loadShipments();
    } catch (err) {
      setMutationAlert(buildMutationAlert(err, 'Failed to save shipment changes.'));
    } finally {
      setUpdatingStatus((prev) => ({ ...prev, [editingShipment]: false }));
    }
  };

  const handleCreate = async (e) => {
    e.preventDefault();
    setFormLoading(true);
    setValidationErrors([]);
    const oCoords = getCoords(newShipment.origin);
    const dCoords = getCoords(newShipment.destination);
    const payload = {
      shipmentCode: newShipment.shipmentCode,
      origin: newShipment.origin,
      destination: newShipment.destination,
      vehicleCode: newShipment.driverId ? newShipment.driverId.trim() : null,
      ...(newShipment.deliveryPartnerId ? { deliveryPartnerId: Number(newShipment.deliveryPartnerId) } : {}),
      ...(newShipment.orderId ? { orderId: Number(newShipment.orderId) } : {}),
      sourceLat: oCoords ? oCoords[0] : DEFAULT_INDIA_CENTER[0],
      sourceLng: oCoords ? oCoords[1] : DEFAULT_INDIA_CENTER[1],
      destLat: dCoords ? dCoords[0] : (oCoords ? oCoords[0] : DEFAULT_INDIA_CENTER[0]),
      destLng: dCoords ? dCoords[1] : (oCoords ? oCoords[1] : DEFAULT_INDIA_CENTER[1])
    };
    try {
      await api.post('/api/shipments', payload);
      setShowForm(false);
      setNewShipment({ shipmentCode: '', origin: '', destination: '', driverId: '', deliveryPartnerId: '', orderId: '', status: 'PENDING', progress: 0 });
      await Promise.all([loadShipments(true), loadPartnersAndPendingOrders()]);
    } catch (err) {
      const respData = err.response?.data || err.data || {};
      const rawErrors = respData.errors || respData.validationErrors;
      const extraErrors = Array.isArray(rawErrors)
        ? rawErrors
        : rawErrors && typeof rawErrors === 'object'
          ? Object.values(rawErrors).filter(Boolean)
          : [];
      const mainMsg = respData.message || err.message || 'Validation Failed';
      const combined = [mainMsg, ...extraErrors.filter((m) => m && m !== mainMsg)];
      setValidationErrors(combined.length > 0 ? combined : ['Validation Failed']);
    }
    finally { setFormLoading(false); }
  };

  const handleDelete = async (shipment, e) => {
    e?.stopPropagation?.();
    if (!shipment?.id) return;
    if (window.confirm('Are you sure you want to delete this shipment?')) {
      try {
        setMutationAlert(null);
        await api.del(`/api/shipments/${shipment.id}`, {
          params:
            shipment.version !== undefined && shipment.version !== null
              ? { version: shipment.version }
              : undefined,
        });
        await loadShipments();
        if (selectedShipment?.id === shipment.id) {
          setSelectedShipment(null);
        }
      } catch (err) {
        setMutationAlert(buildMutationAlert(err, 'Failed to delete shipment.'));
      }
    }
  };

  const updateStatus = async (shipment, status) => {
    const id = shipment.id;
    setUpdatingStatus(prev => ({ ...prev, [id]: true }));
    try {
      setMutationAlert(null);
      await api.patch(`/api/shipments/${id}/status`, null, {
        params: {
          status,
          ...(shipment.version !== undefined && shipment.version !== null
            ? { version: shipment.version }
            : {}),
        },
      });
      await loadShipments();
    } catch (err) {
      setMutationAlert(buildMutationAlert(err, 'Failed to update shipment status.'));
    } finally {
      setUpdatingStatus(prev => ({ ...prev, [id]: false }));
    }
  };

  const completePod = async (shipment) => {
    const id = shipment.id;
    setUpdatingStatus(prev => ({ ...prev, [id]: true }));
    try {
      setMutationAlert(null);
      const res = await api.post(`/api/shipments/${id}/pod`, null, {
        params: shipment.version !== undefined && shipment.version !== null ? { version: shipment.version } : {},
      });
      await loadShipments();
      if (res?.id) {
        setSelectedShipment((prev) => (prev?.id === res.id ? { ...prev, ...res } : prev));
      }
    } catch (err) {
      setMutationAlert(buildMutationAlert(err, 'Failed to complete POD.'));
    } finally {
      setUpdatingStatus(prev => ({ ...prev, [id]: false }));
    }
  };

  const completeRto = async (shipment) => {
    const id = shipment.id;
    setUpdatingStatus(prev => ({ ...prev, [id]: true }));
    try {
      setMutationAlert(null);
      const res = await api.post(`/api/shipments/${id}/rto/complete`, null, {
        params: shipment.version !== undefined && shipment.version !== null ? { version: shipment.version } : {},
      });
      await loadShipments();
      if (res?.id) {
        setSelectedShipment((prev) => (prev?.id === res.id ? { ...prev, ...res } : prev));
      }
    } catch (err) {
      setMutationAlert(buildMutationAlert(err, 'Failed to complete RTO.'));
    } finally {
      setUpdatingStatus(prev => ({ ...prev, [id]: false }));
    }
  };

  const filteredShipments = useMemo(() => shipments.filter(s => {
    const matchesSearch =
      s.shipmentCode?.toLowerCase().includes(searchTerm.toLowerCase()) ||
      s.origin?.toLowerCase().includes(searchTerm.toLowerCase()) ||
      s.driver?.toLowerCase().includes(searchTerm.toLowerCase());
    const matchesStatus = statusFilter === 'ALL' || s.status === statusFilter;
    return matchesSearch && matchesStatus;
  }), [searchTerm, statusFilter, shipments]);

  function getPositionAlongRoute(routeCoords, progress, fallbackSrc, fallbackDst) {
    if (!routeCoords || routeCoords.length < 2) {
      return getInterpolatedPoint(fallbackSrc, fallbackDst, progress);
    }
    let totalRouteDistance = 0;
    for (let i = 1; i < routeCoords.length; i++) {
      const p1 = routeCoords[i - 1], p2 = routeCoords[i];
      totalRouteDistance += Math.sqrt(Math.pow(p2.lat - p1.lat, 2) + Math.pow(p2.lng - p1.lng, 2));
    }
    if (!Number.isFinite(totalRouteDistance) || totalRouteDistance <= 1e-9) {
      return getInterpolatedPoint(fallbackSrc, fallbackDst, progress);
    }
    const clampedProgress = Math.max(0, Math.min(100, Number(progress) || 0));
    const targetDistance = totalRouteDistance * (clampedProgress / 100);
    let accumulatedDistance = 0;
    for (let i = 1; i < routeCoords.length; i++) {
      const p1 = routeCoords[i - 1], p2 = routeCoords[i];
      const segmentDistance = Math.sqrt(Math.pow(p2.lat - p1.lat, 2) + Math.pow(p2.lng - p1.lng, 2));
      if (!Number.isFinite(segmentDistance) || segmentDistance <= 1e-9) {
        continue;
      }
      if (accumulatedDistance + segmentDistance >= targetDistance) {
        const remainingDistance = targetDistance - accumulatedDistance;
        const ratio = Math.max(0, Math.min(1, remainingDistance / segmentDistance));
        const pos = [p1.lat + (p2.lat - p1.lat) * ratio, p1.lng + (p2.lng - p1.lng) * ratio];
        return isValidLatLng(pos) ? pos : getInterpolatedPoint(fallbackSrc, fallbackDst, progress);
      }
      accumulatedDistance += segmentDistance;
    }
    const lastPoint = routeCoords[routeCoords.length - 1];
    const lastPos = [lastPoint.lat, lastPoint.lng];
    return isValidLatLng(lastPos) ? lastPos : getInterpolatedPoint(fallbackSrc, fallbackDst, progress);
  }

  const handleRouteUpdate = useCallback((routeData) => {
    setCurrentRoute(routeData?.coordinates || null);
    setRouteMeta({
      distanceKm: routeData?.distanceKm ?? 0,
      durationMinutes: routeData?.durationMinutes ?? 0,
      fallback: Boolean(routeData?.fallback),
      routingSource: routeData?.routingSource || 'OSRM',
      warning: routeData?.warning || null,
    });
  }, []);

  const handleRouteLoaded = useCallback(() => {
    setRouteLoading(false);
  }, []);

  const currentPos = useMemo(() => {
    if (!selectedShipment) return DEFAULT_INDIA_CENTER;
    return getPositionAlongRoute(
      currentRoute,
      selectedShipment.progress,
      selectedSourceCoords,
      selectedDestCoords
    );
  }, [selectedShipment, currentRoute, selectedSourceCoords, selectedDestCoords]);

  const totalDistance = useMemo(() => {
    if (!selectedShipment) return 0;
    if (routeMeta?.distanceKm > 0) {
      return routeMeta.distanceKm;
    }
    return haversineDistanceKm(selectedSourceCoords, selectedDestCoords);
  }, [selectedShipment, routeMeta, selectedSourceCoords, selectedDestCoords]);

  const remainingKm = useMemo(() => {
    if (!selectedShipment) return 0;
    return totalDistance * (1 - selectedShipment.progress / 100);
  }, [totalDistance, selectedShipment?.progress]);

  const defaultAverageSpeedKmh = Number(import.meta.env.VITE_DEFAULT_SPEED_KMH) || 55;
  const etaInfo = useMemo(() => {
    if (!selectedShipment || selectedShipment.status === 'DELIVERED') {
      return { eta: 'Arrived', deliveryDate: null, dayLabel: null, etaFull: 'Delivered', durationMinutes: 0 };
    }
    const prog = Number(selectedShipment.progress) || 0;
    if (remainingKm <= 0 || prog >= 100) {
      return { eta: 'Arriving Now', deliveryDate: null, dayLabel: 'Now', etaFull: 'Arriving Now', durationMinutes: 0 };
    }
    const routeMinutes = routeMeta?.durationMinutes > 0
      ? routeMeta.durationMinutes * (1 - prog / 100)
      : (remainingKm / defaultAverageSpeedKmh) * 60;
    const etaDate = new Date(Date.now() + routeMinutes * 60 * 1000);
    const formattedDay = etaDate.toLocaleDateString('en-US', { weekday: 'short', month: 'short', day: 'numeric' });
    const formattedTime = etaDate.toLocaleTimeString('en-US', { hour: '2-digit', minute: '2-digit', hour12: true });
    const today = new Date();
    const tomorrow = new Date(); tomorrow.setDate(today.getDate() + 1);
    let relativeDay = formattedDay;
    if (etaDate.toDateString() === today.toDateString()) relativeDay = 'Today';
    else if (etaDate.toDateString() === tomorrow.toDateString()) relativeDay = 'Tomorrow';
    return {
      eta: formattedTime, deliveryDate: formattedDay, dayLabel: relativeDay,
      etaFull: `${formattedDay} at ${formattedTime}`, etaDate: etaDate,
      durationMinutes: Math.round(routeMinutes)
    };
  }, [selectedShipment?.id, selectedShipment?.status, selectedShipment?.progress, remainingKm, routeMeta]);

  if (loading) {
    return (
      <div className="w-full space-y-3">
        <div className="bento-panel p-4 sm:p-5 py-10 text-center text-xs font-semibold uppercase tracking-wider text-[#43606E]">
          Syncing fleet telemetry...
        </div>
      </div>
    );
  }

  return (
    <div className="w-full space-y-3">
      <ConflictBanner
        alert={mutationAlert}
        onReload={() => {
          setEditingShipment(null);
          setEditForm({});
          setMutationAlert(null);
          loadShipments();
        }}
        onDismiss={() => setMutationAlert(null)}
      />

      <div className="bento-panel p-4 sm:p-5 flex flex-col lg:flex-row justify-between lg:items-center gap-4">
        <div className="flex items-center gap-3.5">
          <div className="w-11 h-11 bg-[#0C2A3A] rounded-2xl text-[#E2E9E2] flex items-center justify-center shrink-0 shadow-sm">
            <MapIcon size={19} />
          </div>
          <div>
            <h1 className="text-xl font-semibold tracking-tight text-[#0C2A3A]">Active Dispatches</h1>
            <p className="text-xs text-[#43606E] mt-0.5">
              Live road routing, fleet dispatch progress, and delivery status control
            </p>
          </div>
        </div>

        <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-2.5 w-full lg:w-auto">
          <div className="relative flex-1 lg:w-72">
            <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-[#43606E]" size={15} />
            <input
              type="text"
              placeholder="Search code, city, or driver..."
              value={searchTerm}
              className="w-full h-9 pl-9 pr-4 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A] focus:ring-2 focus:ring-[#0C2A3A]/20 placeholder:text-[#43606E]"
              onChange={(e) => setSearchTerm(e.target.value)}
            />
          </div>
          {!isCustomer && (
            <button
              type="button"
              onClick={() => setShowForm(!showForm)}
              className="inline-flex items-center justify-center gap-1.5 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-4 h-9 rounded-lg text-xs font-semibold transition-colors shrink-0 shadow-xs"
            >
              <PlusCircle size={15} />
              <span>{showForm ? "Close Form" : "New Dispatch"}</span>
            </button>
          )}
        </div>
      </div>

      {vehiclesLoaded && vehicles.length === 0 && canImportMasterData && (
        <div className="harbour-glass text-[#F7FAF7] border border-[#164258] p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 shadow-sm">
          <div>
            <p className="text-sm font-semibold">No Fleet Vehicles Registered</p>
            <p className="text-xs text-[#B8C7C0] mt-0.5">
              Onboard hubs and fleet vehicles via CSV or JSON before creating dispatches.
            </p>
          </div>
          <button
            type="button"
            onClick={() => setIsImportModalOpen(true)}
            className="inline-flex items-center justify-center gap-1.5 bg-[#E2E9E2] hover:bg-white text-[#0C2A3A] text-xs font-semibold px-4 h-9 rounded-lg transition-colors shrink-0"
          >
            <Upload size={14} />
            <span>Import Master Data CSV/JSON</span>
          </button>
        </div>
      )}

      <MasterDataImportModal
        isOpen={isImportModalOpen}
        onClose={() => setIsImportModalOpen(false)}
        onImported={async () => {
          await Promise.all([loadLocations(), loadVehicles(), loadShipments()]);
        }}
        defaultDomain="vehicles"
        userRole={user?.role}
      />

      {showForm && (
        <form onSubmit={handleCreate} className="bento-panel p-4 sm:p-5 grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-3">
          <div className="space-y-1">
            <label className="text-xs font-medium text-[#0C2A3A]">Shipment ID *</label>
            <input className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl font-mono text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]" placeholder="e.g. SHP-900" value={newShipment.shipmentCode} onChange={e => setNewShipment({...newShipment, shipmentCode: e.target.value})} required />
          </div>
          <div className="space-y-1">
            <label htmlFor="shipment-origin-input" className="text-xs font-medium text-[#0C2A3A]">Origin City *</label>
            <input id="shipment-origin-input" list="shipment-hub-cities" className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]" placeholder="e.g. Mumbai" value={newShipment.origin} onChange={e => setNewShipment({...newShipment, origin: e.target.value})} required />
          </div>
          <div className="space-y-1">
            <label htmlFor="shipment-destination-input" className="text-xs font-medium text-[#0C2A3A]">Destination City *</label>
            <input id="shipment-destination-input" list="shipment-hub-cities" className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]" placeholder="e.g. Delhi" value={newShipment.destination} onChange={e => setNewShipment({...newShipment, destination: e.target.value})} required />
          </div>
          <datalist id="shipment-hub-cities">
            {Object.values(locations).map((loc) => (
              <option key={loc.code || loc.city} value={loc.city}>
                {loc.code ? `${loc.city} (${loc.code})` : loc.city}
              </option>
            ))}
          </datalist>
          <div className="space-y-1">
            <label htmlFor="shipment-vehicle-select" className="text-xs font-medium text-[#0C2A3A] flex items-center gap-1">
              <User size={12} /> Vehicle Code
            </label>
            <select
              id="shipment-vehicle-select"
              aria-label="Vehicle Code"
              className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl font-mono text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
              value={newShipment.driverId}
              onChange={e => setNewShipment({...newShipment, driverId: e.target.value})}
            >
              <option value="">Unassigned / Assign Later</option>
              {vehicles.map((v) => (
                <option key={v.vehicleCode} value={v.vehicleCode}>
                  {v.vehicleCode}{v.driverName ? ` — ${v.driverName}` : ''}{v.status ? ` (${v.status})` : ''}
                </option>
              ))}
            </select>
            {vehiclesLoaded && vehicles.length === 0 && (
              <a
                href="/master-data"
                className="inline-block text-[11px] font-medium text-[#0C2A3A] underline hover:text-[#16445C] pt-0.5"
              >
                Register trucks in Hubs &amp; Fleet →
              </a>
            )}
          </div>
          {partners.length > 0 && (
            <div className="space-y-1">
              <label htmlFor="shipment-partner-select" className="text-xs font-medium text-[#0C2A3A]">Delivery Partner</label>
              <select
                id="shipment-partner-select"
                className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl text-sm text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                value={newShipment.deliveryPartnerId}
                onChange={e => setNewShipment({ ...newShipment, deliveryPartnerId: e.target.value })}
              >
                <option value="">In-House Fleet</option>
                {partners.map((p) => (
                  <option key={p.id} value={p.id}>{p.name} ({p.serviceTier})</option>
                ))}
              </select>
            </div>
          )}
          {pendingOrders.length > 0 && (
            <div className="space-y-1">
              <label htmlFor="shipment-order-select" className="text-xs font-medium text-[#0C2A3A]">Link Pending Order</label>
              <select
                id="shipment-order-select"
                className="w-full h-9 px-3.5 bg-[#EDF2ED] border border-[#C8D4C8] rounded-xl font-mono text-xs text-[#0C2A3A] outline-none focus:bg-white focus:border-[#0C2A3A]"
                value={newShipment.orderId}
                onChange={e => {
                  const chosen = pendingOrders.find((o) => String(o.id) === e.target.value);
                  setNewShipment({
                    ...newShipment,
                    orderId: e.target.value,
                    destination: chosen?.destinationCity || chosen?.location || newShipment.destination,
                  });
                }}
              >
                <option value="">Standalone Dispatch</option>
                {pendingOrders.map((o) => (
                  <option key={o.id} value={o.id}>
                    {o.orderReference} — {o.customer} ({o.destinationCity || o.location})
                  </option>
                ))}
              </select>
            </div>
          )}
          {validationErrors.length > 0 && (
            <div className="col-span-full bg-rose-50 p-3 rounded-2xl border border-rose-200">
              {validationErrors.map((err, i) => (
                <p key={i} className="text-rose-700 text-xs font-medium">{err}</p>
              ))}
            </div>
          )}
          <div className="col-span-full flex justify-end pt-1">
            <button
              type="submit"
              disabled={formLoading}
              className="bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-5 h-9 rounded-lg text-xs font-semibold transition-colors disabled:opacity-60"
            >
              {formLoading ? "Deploying to Fleet..." : "Confirm & Deploy Dispatch"}
            </button>
          </div>
        </form>
      )}

      {isMapVisible && selectedShipment && (
        <div className="grid grid-cols-1 xl:grid-cols-3 gap-3">
          <div className="xl:col-span-2 bento-panel h-[500px] relative overflow-hidden">
            <button
              type="button"
              onClick={() => setIsMapVisible(false)}
              aria-label="Hide route map"
              className="absolute top-4 right-4 z-[1001] bg-[#0C2A3A] text-[#F7FAF7] w-9 h-9 rounded-lg inline-flex items-center justify-center hover:bg-[#16445C] transition-colors shadow-sm"
            >
              <X size={16} />
            </button>

            <div
              className="absolute top-16 right-4 z-[1001] flex flex-col gap-1.5"
              role="group"
              aria-label="Map status filters"
            >
              {[
                { id: 'ALL', label: 'All' },
                { id: 'IN_TRANSIT', label: 'In Transit' },
                { id: 'PENDING', label: 'Delayed' },
                { id: 'DELIVERED', label: 'Delivered' },
              ].map((pill) => (
                <button
                  key={pill.id}
                  type="button"
                  onClick={() => setStatusFilter(pill.id)}
                  className={`px-3 py-1 rounded-lg text-[11px] font-semibold transition-all shadow-sm border ${
                    statusFilter === pill.id
                      ? 'bg-[#0C2A3A] text-[#E2E9E2] border-[#0C2A3A]'
                      : 'bg-[#F7FAF7]/90 backdrop-blur-xl text-[#43606E] border-[#C8D4C8] hover:text-[#0C2A3A]'
                  }`}
                >
                  {pill.label}
                </button>
              ))}
            </div>

            {routeMeta?.fallback && (
              <div
                role="status"
                aria-label="Estimated route warning"
                className="absolute top-4 left-4 right-16 z-[1001] bg-amber-50/95 backdrop-blur-xl border border-amber-300 text-amber-900 px-4 py-2.5 rounded-2xl shadow-sm flex items-start gap-2.5"
              >
                <AlertTriangle size={16} className="text-amber-600 shrink-0 mt-0.5" />
                <div className="text-xs leading-snug">
                  <p className="font-semibold uppercase tracking-wide text-amber-800">
                    Estimated route — live road routing unavailable
                  </p>
                  {routeMeta.warning && (
                    <p className="font-medium text-amber-700 mt-0.5">{routeMeta.warning}</p>
                  )}
                </div>
              </div>
            )}
            <MapContainer
              center={selectedSourceCoords}
              zoom={selectedSameCity ? 11 : 7}
              style={{ height: '100%', width: '100%' }}
              zoomControl={false}
            >
              <TileLayer url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png" />
              {isValidLatLng(selectedSourceCoords) && <Marker position={selectedSourceCoords} />}
              {!selectedSameCity && isValidLatLng(selectedDestCoords) && <Marker position={selectedDestCoords} />}
              {selectedShipment.progress > 0 && selectedShipment.progress < 100 && isValidLatLng(currentPos) && (
                <Marker position={currentPos} icon={TruckIcon} />
              )}
              <RoutingEngine
                source={selectedSourceCoords}
                dest={selectedDestCoords}
                onRouteUpdate={handleRouteUpdate}
                onRouteLoading={setRouteLoading}
                onRouteLoaded={handleRouteLoaded}
              />
              <MapViewHandler source={selectedSourceCoords} dest={selectedDestCoords} />
            </MapContainer>
            <div className="absolute bottom-4 left-4 right-4 bg-[#F7FAF7]/90 backdrop-blur-2xl p-4 rounded-2xl border border-[#C8D4C8] shadow-[0_12px_30px_rgba(12,42,58,0.14)] z-[1000] flex flex-wrap justify-between items-center gap-4">
              <div>
                <p className="text-[10px] font-semibold text-[#43606E] uppercase tracking-wider">
                  {routeLoading ? 'Calculating Route...' : routeMeta?.fallback ? 'Estimated Signal' : 'Telemetry Signal'}
                </p>
                <div className="flex items-center gap-2 mt-0.5">
                  <h4 className="font-mono text-base font-bold text-[#0C2A3A]">{selectedShipment?.shipmentCode}</h4>
                  {routeLoading && (
                    <div className="w-3.5 h-3.5 border-2 border-[#0C2A3A] border-t-transparent rounded-full animate-spin" />
                  )}
                </div>
              </div>

              <span className="px-3 py-1 bg-[#0C2A3A] text-[#E2E9E2] rounded-md text-xs font-mono font-semibold tabular-nums">
                {selectedShipment?.status === 'DELIVERED' ? 'Arrived' : `${selectedShipment?.progress}% Complete`}
              </span>

              <div>
                <p className={`text-base font-bold tabular-nums leading-none ${routeMeta?.fallback ? 'text-amber-700' : 'text-[#0C2A3A]'}`}>
                  {remainingKm.toFixed(2)}{' '}
                  <span className="text-[10px] text-[#43606E] uppercase font-semibold">
                    KM Left{routeMeta?.fallback ? ' (Est.)' : ''}
                  </span>
                </p>
                <p className="font-mono text-[11px] text-[#43606E] mt-0.5 tabular-nums">
                  Route: {totalDistance.toFixed(2)} KM Total{routeMeta?.fallback ? ' (Est.)' : ''}
                </p>
              </div>

              {etaInfo.eta && (
                <div>
                  <p className={`text-[10px] font-semibold uppercase tracking-wider ${routeMeta?.fallback ? 'text-amber-700' : 'text-emerald-700'}`}>
                    {routeMeta?.fallback ? 'ETA (Est.)' : 'ETA'}
                  </p>
                  <p className={`text-xs font-semibold tabular-nums ${routeMeta?.fallback ? 'text-amber-800' : 'text-emerald-800'}`}>
                    {etaInfo.etaFull}
                    {etaInfo.durationMinutes > 0 && (
                      <span className="block font-mono text-[10px] opacity-80">
                        ~{etaInfo.durationMinutes} min{routeMeta?.fallback ? ' (Est.)' : ''}
                      </span>
                    )}
                  </p>
                </div>
              )}

              <div>
                <p className="text-[11px] font-semibold text-[#43606E] uppercase">{selectedShipment?.origin} → {selectedShipment?.destination}</p>
                {selectedShipment?.driverName && (
                  <p className="text-xs text-[#43606E] flex items-center gap-1.5 mt-0.5"><User size={12} className="text-[#43606E]" /> {selectedShipment.driverName}</p>
                )}
              </div>
            </div>
          </div>

          <div className="bento-panel p-4 sm:p-5 flex flex-col overflow-y-auto h-[500px]">
            <h3 className="text-sm font-semibold text-[#0C2A3A] pb-3 border-b border-[#DCE5DC] flex items-center gap-2">
              <Clock size={16} className="text-[#43606E]" /> Complete Order History
            </h3>
            <div className="pt-4 space-y-5 relative before:absolute before:left-3 before:top-5 before:bottom-6 before:w-px before:bg-[#C8D4C8]">
              <div className="flex gap-4 relative pl-9">
                <div className="absolute left-0 w-6 h-6 rounded-full flex items-center justify-center z-10 bg-emerald-600 text-white"><CheckCircle2 size={13}/></div>
                <div>
                  <p className="font-medium text-sm text-[#0C2A3A]">Order Created</p>
                  <p className="font-mono text-[11px] text-[#43606E] mt-0.5">00:00</p>
                </div>
              </div>
              <div className="flex gap-4 relative pl-9">
                <div className={`absolute left-0 w-6 h-6 rounded-full flex items-center justify-center z-10 ${selectedShipment.driverName ? 'bg-[#0C2A3A] text-[#F7FAF7]' : 'bg-amber-500 text-white'}`}><User size={13}/></div>
                <div>
                  <p className="font-medium text-sm text-[#0C2A3A]">{selectedShipment.driverName ? `Vehicle Assigned: ${selectedShipment.driverName}` : 'Awaiting Vehicle Assignment'}</p>
                  <p className="font-mono text-[11px] text-[#43606E] mt-0.5">{selectedShipment.driverName ? '00:15' : 'Pending'}</p>
                </div>
              </div>
              <div className="flex gap-4 relative pl-9">
                <div className={`absolute left-0 w-6 h-6 rounded-full flex items-center justify-center z-10 ${selectedShipment.progress > 0 ? 'bg-[#0C2A3A] text-[#F7FAF7]' : 'bg-[#EDF2ED] border border-[#C8D4C8] text-[#43606E]'}`}><Navigation size={13}/></div>
                <div>
                  <p className={`font-medium text-sm ${selectedShipment.progress > 0 ? 'text-[#0C2A3A]' : 'text-[#43606E]'}`}>Dispatched — {selectedShipment.origin} → {selectedShipment.destination}</p>
                  <p className="font-mono text-[11px] text-[#43606E] mt-0.5">{selectedShipment.progress > 0 ? '02:30' : 'Pending'}</p>
                </div>
              </div>
              <div className="flex gap-4 relative pl-9">
                <div className={`absolute left-0 w-6 h-6 rounded-full flex items-center justify-center z-10 ${selectedShipment.progress >= 50 ? 'bg-[#16445C] text-[#F7FAF7]' : 'bg-[#EDF2ED] border border-[#C8D4C8] text-[#43606E]'}`}><Truck size={13}/></div>
                <div>
                  <p className={`font-medium text-sm ${selectedShipment.progress >= 50 ? 'text-[#0C2A3A]' : 'text-[#43606E]'}`}>In Transit — {Math.round(selectedShipment.progress)}% Complete</p>
                  <p className="font-mono text-[11px] text-[#43606E] mt-0.5">{selectedShipment.progress >= 50 ? '04:45' : 'Pending'}</p>
                </div>
              </div>
              <div className="flex gap-4 relative pl-9">
                <div className={`absolute left-0 w-6 h-6 rounded-full flex items-center justify-center z-10 ${selectedShipment.status === 'DELIVERED' ? 'bg-emerald-600 text-white' : selectedShipment.status === 'CANCELLED' ? 'bg-rose-600 text-white' : 'bg-amber-500 text-white'}`}>{selectedShipment.status === 'DELIVERED' ? <CheckCircle2 size={13}/> : selectedShipment.status === 'CANCELLED' ? <X size={13}/> : <Play size={13}/>}</div>
                <div>
                  <p className="font-medium text-sm text-[#0C2A3A]">{selectedShipment.status.replace('_', ' ').toUpperCase()}</p>
                  <p className="font-mono text-[11px] text-[#43606E] mt-0.5">LIVE</p>
                </div>
              </div>
              <div className="flex gap-4 relative pl-9">
                <div className={`absolute left-0 w-6 h-6 rounded-full flex items-center justify-center z-10 ${selectedShipment.status === 'DELIVERED' ? 'bg-emerald-600 text-white' : 'bg-[#EDF2ED] border border-[#C8D4C8] text-[#43606E]'}`}><Package size={13}/></div>
                <div>
                  <p className={`font-medium text-sm ${selectedShipment.status === 'DELIVERED' ? 'text-[#0C2A3A]' : 'text-[#43606E]'}`}>Delivery Confirmed & Signed</p>
                  <p className="font-mono text-[11px] text-[#43606E] mt-0.5">{selectedShipment.status === 'DELIVERED' ? '06:20' : 'Pending'}</p>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}

      {!isMapVisible && (
        <div className="flex justify-center">
          <button type="button" onClick={() => setIsMapVisible(true)} className="inline-flex items-center gap-2 bg-[#0C2A3A] text-[#F7FAF7] px-5 h-9 rounded-lg text-xs font-semibold hover:bg-[#16445C] transition-colors">
            <MapIcon size={15} /> Restore Visual Tracking Interface
          </button>
        </div>
      )}

      <div className="bg-[#F7FAF7] border border-[#C8D4C8] rounded-2xl overflow-hidden shadow-[0_1px_4px_rgba(12,42,58,0.04)]">
        {filteredShipments.length > 0 ? (
          <>
            <div className="hidden xl:grid xl:grid-cols-12 divide-x divide-[#C8D4C8] bg-[#EDF2ED] text-[#43606E] text-[11px] font-semibold uppercase tracking-wider border-b border-[#C8D4C8]">
              <div className="xl:col-span-2 min-w-0 px-4 py-3">Fleet Code</div>
              <div className="xl:col-span-3 min-w-0 px-4 py-3">Vehicle &amp; Carrier</div>
              <div className="xl:col-span-3 min-w-0 px-4 py-3">Load Progress &amp; Route</div>
              <div className="xl:col-span-4 min-w-0 px-4 py-3 text-right">Status &amp; Commands</div>
            </div>

            <div className="divide-y divide-[#C8D4C8]">
              {filteredShipments.map((s) => {
                const isSelected = selectedShipment?.id === s.id;
                const isEditing = editingShipment === s.id;
                const monogram = (s.vehicleCode || s.deliveryPartnerName || '?').substring(0, 1).toUpperCase();
                const assignmentMeta = [s.vehicleCode, s.deliveryPartnerCode].filter(Boolean).join(' · ');

                return (
                  <div
                    key={s.id}
                    data-testid={`shipment-grid-row-${s.id}`}
                    onClick={() => {
                      if (!isEditing) {
                        setSelectedShipment(s);
                        setIsMapVisible(true);
                      }
                    }}
                    className={`grid grid-cols-1 xl:grid-cols-12 divide-y xl:divide-y-0 xl:divide-x divide-[#C8D4C8] border-l-2 cursor-pointer transition-colors ${
                      isSelected
                        ? 'border-l-[#0C2A3A] bg-[#EDF2ED]/75'
                        : 'border-l-transparent hover:bg-[#EDF2ED]/50'
                    } ${isEditing ? 'bg-amber-50/40' : ''}`}
                  >
                    {/* Box 1 — Fleet & Order Reference */}
                    <div className="xl:col-span-2 p-4 flex flex-col justify-center gap-1 min-w-0 overflow-hidden">
                      {isEditing ? (
                        <input
                          value={editForm.shipmentCode}
                          onChange={(e) => setEditForm({ ...editForm, shipmentCode: e.target.value })}
                          onClick={(e) => e.stopPropagation()}
                          className="w-full h-8 px-2.5 border border-amber-300 rounded-lg bg-white font-mono text-sm font-semibold text-[#0C2A3A] outline-none focus:border-[#0C2A3A]"
                          autoFocus
                        />
                      ) : (
                        <>
                          <span className="font-mono text-sm font-semibold text-[#0C2A3A] whitespace-nowrap truncate">
                            {s.shipmentCode}
                          </span>
                          <div className="flex items-center gap-2 text-xs font-mono text-[#0C2A3A]/65 whitespace-nowrap min-w-0">
                            <span className="truncate">{s.orderReference || 'Standalone Dispatch'}</span>
                            {s.version !== undefined && s.version !== null && (
                              <span className="px-1.5 py-0.2 rounded bg-[#EDF2ED] border border-[#C8D4C8] text-[10px] tabular-nums shrink-0">
                                v{s.version}
                              </span>
                            )}
                          </div>
                        </>
                      )}
                    </div>

                    {/* Box 2 — Carrier & Assigned Vehicle */}
                    <div className="xl:col-span-3 p-4 flex items-center gap-3 min-w-0 overflow-hidden">
                      {isEditing ? (
                        <input
                          type="text"
                          value={editForm.vehicleCode || ''}
                          onChange={(e) => setEditForm({ ...editForm, vehicleCode: e.target.value })}
                          onClick={(e) => e.stopPropagation()}
                          placeholder="Vehicle ID"
                          className="w-full h-8 px-2.5 border border-amber-300 rounded-lg bg-white font-mono text-xs text-[#0C2A3A] outline-none"
                        />
                      ) : (
                        <>
                          <div className="w-8 h-8 rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] flex items-center justify-center text-[#0C2A3A] font-semibold text-xs shrink-0">
                            {monogram}
                          </div>
                          <div className="min-w-0 flex-1">
                            <p className="text-sm font-semibold text-[#0C2A3A] truncate">
                              {s.deliveryPartnerName || s.driverName || 'Unassigned'}
                            </p>
                            <p className="text-xs font-mono text-[#0C2A3A]/65 truncate">
                              {assignmentMeta || 'Awaiting fleet assignment'}
                            </p>
                          </div>
                        </>
                      )}
                    </div>

                    {/* Box 3 — Load Progress & Route Vector */}
                    <div className="xl:col-span-3 p-4 flex flex-col justify-center gap-2 min-w-0 overflow-hidden">
                      {isEditing ? (
                        <div className="space-y-2" onClick={(e) => e.stopPropagation()}>
                          <div className="flex items-center gap-1.5">
                            <input
                              value={editForm.origin}
                              onChange={(e) => setEditForm({ ...editForm, origin: e.target.value })}
                              placeholder="Origin"
                              className="w-full h-7 px-2 border border-amber-300 rounded-lg bg-white text-xs font-medium text-[#0C2A3A]"
                            />
                            <Navigation size={11} className="text-[#0C2A3A] rotate-90 shrink-0" />
                            <input
                              value={editForm.destination}
                              onChange={(e) => setEditForm({ ...editForm, destination: e.target.value })}
                              placeholder="Destination"
                              className="w-full h-7 px-2 border border-amber-300 rounded-lg bg-white text-xs font-medium text-[#0C2A3A]"
                            />
                          </div>
                          <div className="flex items-center gap-2">
                            <input
                              type="range"
                              min="0"
                              max="100"
                              step="25"
                              value={editForm.progress}
                              onChange={(e) => setEditForm({ ...editForm, progress: parseInt(e.target.value, 10) })}
                              className="w-full h-1.5 bg-[#C8D4C8] rounded-sm appearance-none cursor-pointer accent-[#0C2A3A]"
                            />
                            <span className="font-mono text-xs font-semibold text-[#0C2A3A] tabular-nums">
                              {editForm.progress}%
                            </span>
                          </div>
                        </div>
                      ) : (
                        <>
                          <div className="text-xs font-medium text-[#0C2A3A] truncate">
                            {s.origin} → {s.destination}
                          </div>
                          <div className="flex items-center gap-2.5">
                            <div className="h-1.5 flex-1 bg-[#E2E9E2] rounded-sm overflow-hidden">
                              <div
                                className="h-full bg-[#0C2A3A] transition-all duration-500"
                                style={{ width: `${s.progress ?? 0}%` }}
                              />
                            </div>
                            <span className="font-mono text-xs font-semibold text-[#0C2A3A] tabular-nums shrink-0">
                              {s.progress ?? 0}%
                            </span>
                          </div>
                        </>
                      )}
                    </div>

                    {/* Box 4 — Status Control & Command Actions */}
                    <div className="xl:col-span-4 min-w-0 p-4 flex flex-wrap sm:flex-nowrap items-center justify-start xl:justify-end gap-2">
                      <div className="flex flex-wrap sm:flex-nowrap items-center justify-start xl:justify-end gap-2 min-w-0" onClick={(e) => e.stopPropagation()}>
                        {isCustomer ? (
                          <span className="inline-flex items-center px-2.5 py-1 rounded-lg text-[11px] font-mono uppercase bg-[#EDF2ED] border border-[#C8D4C8] text-[#0C2A3A] whitespace-nowrap">
                            {s.status}
                          </span>
                        ) : (
                          <div className="relative">
                            <select
                              aria-label={`Status for ${s.shipmentCode}`}
                              value={isEditing ? editForm.status : s.status}
                              onChange={(e) => {
                                if (isEditing) {
                                  setEditForm({ ...editForm, status: e.target.value });
                                } else {
                                  updateStatus(s, e.target.value);
                                }
                              }}
                              disabled={updatingStatus[s.id] || isTerminalStatus(s.status)}
                              className="h-8 bg-[#EDF2ED] border border-[#C8D4C8] rounded-lg px-2.5 text-xs font-medium text-[#0C2A3A] min-w-[116px] max-w-[136px] focus:bg-white focus:border-[#0C2A3A] outline-none cursor-pointer disabled:opacity-60 disabled:cursor-not-allowed"
                            >
                              {getAllowedShipmentTransitions(s.status).map((value) => (
                                <option key={value} value={value}>
                                  {getStatusLabel(value)}
                                </option>
                              ))}
                            </select>
                            {updatingStatus[s.id] && (
                              <div className="absolute inset-0 flex items-center justify-center bg-[#F7FAF7]/80 rounded-lg">
                                <div className="w-3.5 h-3.5 border-2 border-[#0C2A3A] border-t-transparent rounded-full animate-spin" />
                              </div>
                            )}
                          </div>
                        )}

                        {isEditing ? (
                          <>
                            <button
                              type="button"
                              onClick={saveEdit}
                              className="w-8 h-8 inline-flex items-center justify-center rounded-lg bg-[#0C2A3A] text-[#F7FAF7] hover:bg-[#16445C] transition-colors"
                              title="Save Changes"
                            >
                              <CheckCircle2 size={15} />
                            </button>
                            <button
                              type="button"
                              onClick={cancelEdit}
                              className="w-8 h-8 inline-flex items-center justify-center rounded-lg bg-[#EDF2ED] border border-[#C8D4C8] text-[#43606E] hover:bg-[#E2E9E2] transition-colors"
                              title="Cancel"
                            >
                              <X size={15} />
                            </button>
                          </>
                        ) : !isCustomer ? (
                          <>
                            <button
                              type="button"
                              onClick={(e) => {
                                e.stopPropagation();
                                handleEdit(s);
                              }}
                              className="w-8 h-8 inline-flex items-center justify-center rounded-lg border border-[#C8D4C8] bg-[#F7FAF7] text-[#43606E] hover:text-[#0C2A3A] hover:border-[#0C2A3A] transition-colors"
                              title="Edit Shipment"
                              aria-label={`Edit ${s.shipmentCode}`}
                            >
                              <Edit3 size={14} />
                            </button>
                            <button
                              type="button"
                              onClick={(e) => {
                                e.stopPropagation();
                                handleDelete(s, e);
                              }}
                              className="w-8 h-8 inline-flex items-center justify-center rounded-lg border border-[#C8D4C8] bg-[#F7FAF7] text-[#43606E] hover:text-rose-600 hover:border-rose-200 hover:bg-rose-50 transition-colors"
                              title="Delete Shipment"
                              aria-label={`Delete ${s.shipmentCode}`}
                            >
                              <Trash2 size={14} />
                            </button>
                            {(s.status === 'IN_TRANSIT' || s.status === 'OUT_FOR_DELIVERY' || s.status === 'DELAYED') && (
                              <button
                                type="button"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  completePod(s);
                                }}
                                className="h-8 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-3 rounded-lg text-xs font-semibold whitespace-nowrap shrink-0 inline-flex items-center gap-1 transition-colors"
                                title="Complete POD"
                              >
                                <CheckCircle2 size={13} />
                                Mark Delivered
                              </button>
                            )}
                            {s.status === 'RTO_REQUESTED' && (
                              <button
                                type="button"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  completeRto(s);
                                }}
                                className="h-8 bg-[#0C2A3A] hover:bg-[#16445C] text-[#F7FAF7] px-3 rounded-lg text-xs font-semibold whitespace-nowrap shrink-0 inline-flex items-center gap-1 transition-colors"
                                title="Complete RTO"
                              >
                                <Truck size={13} className="-rotate-90" />
                                Complete RTO
                              </button>
                            )}
                          </>
                        ) : null}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </>
        ) : (
          <div className="px-6 py-16 text-center enterprise-grid-bg bg-[#EDF2ED]/70">
            <div className="w-11 h-11 rounded-2xl bg-[#0C2A3A] flex items-center justify-center text-[#E2E9E2] mx-auto mb-3 shadow-xs">
              <Truck size={20} />
            </div>
            <p className="text-sm font-semibold text-[#0C2A3A] uppercase tracking-wide">No fleet units detected</p>
            <p className="text-xs text-[#43606E] mt-1">Create a new dispatch above to initiate live route tracking.</p>
          </div>
        )}
      </div>
    </div>
  );
}
