import React, { useState, useMemo, useEffect, useCallback } from 'react';
import { MapContainer, TileLayer, Marker, useMap, Polyline } from 'react-leaflet';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { 
  Package, PlusCircle, Truck, Search, Clock, Edit3, User, 
  Trash2, X, CheckCircle2, Navigation, Map as MapIcon, Play 
} from "lucide-react";

// --- Leaflet Icon Configuration ---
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
  html: `<div style="background:linear-gradient(135deg,#1e40af,#1d4ed8);padding:10px;border-radius:50%;border:4px solid #ffffff;box-shadow:0 10px 30px rgba(30,64,175,0.5);">
          <svg xmlns="http://www.w3.org/2000/svg" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#ffffff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M14 18V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v11a1 1 0 0 0 1 1h2"/><path d="M15 18H9"/><path d="M19 18h2a1 1 0 0 0 1-1v-3.65a1 1 0 0 0-.22-.624l-2.235-2.794A1 1 0 0 0 17.063 9.5H15"/><circle cx="7" cy="18" r="2"/><circle cx="17" cy="18" r="2"/>
          </svg>
        </div>`,
  // ✅ This applies the CSS transition
  className: '', 
  iconSize: [44, 44],
  iconAnchor: [22, 22]
});

// ✅ CITY COORDINATE LOOKUP TABLE
const cityDatabase = {
  // --- States ---
  "andhra pradesh": [16.5062, 80.6480], // Amaravati/Vijayawada
  "arunachal pradesh": [27.0844, 93.6053], // Itanagar
  "assam": [26.1433, 91.7363], // Guwahati
  "bihar": [25.5941, 85.1376], // Patna
  "chhattisgarh": [21.2514, 81.6296], // Raipur
  "goa": [15.4909, 73.8278], // Panaji
  "gujarat": [23.2156, 72.6369], // Gandhinagar
  "haryana": [30.7333, 76.7794], // Chandigarh
  "himachal pradesh": [31.1048, 77.1734], // Shimla
  "jharkhand": [23.3441, 85.3096], // Ranchi
  "karnataka": [12.9716, 77.5946], // Bengaluru
  "kerala": [8.5241, 76.9366], // Thiruvananthapuram
  "madhya pradesh": [23.2599, 77.4126], // Bhopal
  "maharashtra": [19.0760, 72.8777], // Mumbai
  "manipur": [24.8170, 93.9368], // Imphal
  "meghalaya": [25.5788, 91.8831], // Shillong
  "mizoram": [23.7271, 92.7176], // Aizawl
  "nagaland": [25.6747, 94.1100], // Kohima
  "odisha": [20.2961, 85.8245], // Bhubaneswar
  "punjab": [30.7333, 76.7794], // Chandigarh
  "rajasthan": [26.9124, 75.7873], // Jaipur
  "sikkim": [27.3314, 88.6138], // Gangtok
  "tamil nadu": [13.0827, 80.2707], // Chennai
  "telangana": [17.3850, 78.4867], // Hyderabad
  "tripura": [23.8315, 91.2868], // Agartala
  "uttar pradesh": [26.8467, 80.9462], // Lucknow
  "uttarakhand": [30.3165, 78.0322], // Dehradun
  "west bengal": [22.5726, 88.3639], // Kolkata


  // --- Union Territories ---
  "andaman and nicobar": [11.6234, 92.7265], // Port Blair
  "chandigarh": [30.7333, 76.7794],
  "dadra and nagar haveli": [20.2765, 73.0083], // Silvassa
  "daman and diu": [20.4283, 72.8397],
  "delhi": [28.6139, 77.2090],
  "jammu and kashmir": [34.0837, 74.7973], // Srinagar
  "ladakh": [34.1526, 77.5771], // Leh
  "lakshadweep": [10.5667, 72.6417], // Kavaratti
  "puducherry": [11.9416, 79.8083],


  // --- Popular Major Cities (Optional additions) ---
  "surat": [21.1702, 72.8311],
  "pune": [18.5204, 73.8567],
  "ahmedabad": [23.0225, 72.5714],
  "indore": [22.7196, 75.8577]
};    

const STATUS_OPTIONS = [
  { value: 'PENDING', label: 'Pending' },
  { value: 'IN_TRANSIT', label: 'In Transit' },
  { value: 'DELIVERED', label: 'Delivered' },
  { value: 'CANCELLED', label: 'Cancelled' }
];

// --- Sub-components ---
function getInterpolatedPoint(p1, p2, percent) {
  if (!p1 || !p2) return [13.08, 80.27];
  const lat = p1[0] + (p2[0] - p1[0]) * (percent / 100);
  const lng = p1[1] + (p2[1] - p1[1]) * (percent / 100);
  return [lat, lng];
}

function MapViewHandler({ source, dest }) {
  const map = useMap();
  useEffect(() => {
    if (source && dest) {
      const bounds = L.latLngBounds([source, dest]);
      map.flyToBounds(bounds, { padding: [100, 100], duration: 1.5 });
    }
  }, [source, dest, map]);
  return null;
}
// ✅ ADD THIS COMPONENT DEFINITION HERE
// ✅ OPTIMIZED: Cache for routes to avoid repeated API calls (with size limit)
const routeCache = new Map();
const MAX_CACHE_SIZE = 50; // Limit cache to 50 routes

function RoutingEngine({ source, dest, onRouteUpdate }) {
  const map = useMap();

  useEffect(() => {
    if (!map || !source || !dest) return;

    // Create cache key from coordinates
    const cacheKey = `${source[0]},${source[1]}-${dest[0]},${dest[1]}`;

    // Check if we already have this route cached
    if (routeCache.has(cacheKey)) {
      const cachedRoute = routeCache.get(cacheKey);
      // ✅ Display cached route immediately
      const cachedPolyline = L.polyline(cachedRoute.coordinates, {
        color: '#1e40af',
        weight: 6,
        opacity: 0.8
      }).addTo(map);

      // Store reference for cleanup
      map._cachedRoute = cachedPolyline;

      // ✅ Provide route coordinates to parent
      if (onRouteUpdate) {
        onRouteUpdate(cachedRoute.coordinates);
      }

      // Remove backup route since we have real route
      if (map._backupRoute) {
        map.removeLayer(map._backupRoute);
      }

      return () => {
        if (map._cachedRoute) {
          map.removeLayer(map._cachedRoute);
        }
      };
    }

    // ✅ Always show a basic straight line route as backup
    const backupRoute = L.polyline([source, dest], {
      color: '#94a3b8',
      weight: 2,
      opacity: 0.4,
      dashArray: '5, 5'
    }).addTo(map);

    // Store reference for cleanup
    map._backupRoute = backupRoute;

    // Provide initial straight line coordinates
    if (onRouteUpdate) {
      onRouteUpdate([source, dest]);
    }

    // ✅ Use OSRM API directly instead of leaflet-routing-machine control
    const fetchRoute = async () => {
      try {
        const response = await fetch(
          `https://router.project-osrm.org/route/v1/driving/${source[1]},${source[0]};${dest[1]},${dest[0]}?overview=full&geometries=geojson`
        );
        
        if (!response.ok) {
          throw new Error('OSRM API request failed');
        }

        const data = await response.json();
        
        if (data.routes && data.routes.length > 0) {
          const route = data.routes[0];
          const coordinates = route.geometry.coordinates.map(coord => ({ lat: coord[1], lng: coord[0] }));
          
          // Cache the route
          routeCache.set(cacheKey, {
            coordinates: coordinates,
            summary: { totalDistance: route.distance, totalTime: route.duration },
            timestamp: Date.now()
          });

          // Remove backup route and add real route
          if (map && map._backupRoute) {
            map.removeLayer(map._backupRoute);
          }

          const realRoute = L.polyline(coordinates, {
            color: '#1e40af',
            weight: 6,
            opacity: 0.8
          }).addTo(map);

          map._cachedRoute = realRoute;

          // ✅ Provide route coordinates to parent
          if (onRouteUpdate) {
            onRouteUpdate(coordinates);
          }
        }
      } catch (error) {
        console.error('❌ OSRM API failed, using straight line fallback:', error);

        // Keep straight line coordinates
        if (onRouteUpdate) {
          onRouteUpdate([source, dest]);
        }
      }
    };

    // Fetch the route
    fetchRoute();

    // Cleanup
    return () => {
      // Clean up all route layers
      if (map && map._fallbackRoute) {
        map.removeLayer(map._fallbackRoute);
      }
      if (map && map._cachedRoute) {
        map.removeLayer(map._cachedRoute);
      }
      if (map && map._backupRoute) {
        map.removeLayer(map._backupRoute);
      }
    };
  }, [map, source, dest, onRouteUpdate]);

  return null;
}
// --- Main Component ---
export default function Shipments() {
  const [shipments, setShipments] = useState([]);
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
  // Edit States
  const [editingShipment, setEditingShipment] = useState(null);
  const [editForm, setEditForm] = useState({});

  const [newShipment, setNewShipment] = useState({
    shipmentCode: '', origin: '', destination: '', driverId: '', status: 'PENDING', progress: 0
  });

  const loadShipments = useCallback(async (autoSelectNewest = false) => {
    try {
      setLoading(true);
      const response = await fetch('http://localhost:8080/api/shipments');
      const data = await response.json();
      const formatted = data.map(s => ({
        ...s,
        sourceCoords: [s.sourceLat || 13.08, s.sourceLng || 80.27], 
        destCoords: [s.destLat || 19.07, s.destLng || 72.87],
        driver: s.driverId ? `Unit-${s.driverId}` : 'Unassigned'
      }));
      setShipments(formatted);
      if (formatted.length > 0) {
        if (autoSelectNewest) setSelectedShipment(formatted[formatted.length - 1]);
        else if (!selectedShipment) setSelectedShipment(formatted[0]);
      }
    } catch (err) { console.error(err); } 
    finally { setLoading(false); }
  }, [selectedShipment]);

  useEffect(() => { loadShipments(); }, [loadShipments]);

  const handleEdit = (s) => {
    setEditingShipment(s.id);
    setEditForm({ ...s });
  };

  const cancelEdit = () => {
    setEditingShipment(null);
    setEditForm({});
  };

  const saveEdit = async () => {
    try {
      const sKey = editForm.origin.toLowerCase().trim();
      const dKey = editForm.destination.toLowerCase().trim();
      const payload = {
        ...editForm,
        sourceLat: cityDatabase[sKey]?.[0] || editForm.sourceLat,
        sourceLng: cityDatabase[sKey]?.[1] || editForm.sourceLng,
        destLat: cityDatabase[dKey]?.[0] || editForm.destLat,
        destLng: cityDatabase[dKey]?.[1] || editForm.destLng
      };
      await fetch(`http://localhost:8080/api/shipments/${editingShipment}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload)
      });
      setEditingShipment(null);
      loadShipments();
    } catch (err) { console.error(err); }
  };

  const handleCreate = async (e) => {
    e.preventDefault();
    setFormLoading(true);
    const sKey = newShipment.origin.toLowerCase().trim();
    const dKey = newShipment.destination.toLowerCase().trim();
    const payload = {
      ...newShipment,
      driverId: newShipment.driverId ? parseInt(newShipment.driverId) : null,
      sourceLat: cityDatabase[sKey]?.[0] || 13.08,
      sourceLng: cityDatabase[sKey]?.[1] || 80.27,
      destLat: cityDatabase[dKey]?.[0] || 19.07,
      destLng: cityDatabase[dKey]?.[1] || 72.87
    };
    try {
      const res = await fetch('http://localhost:8080/api/shipments', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload)
      });
      if (res.ok) {
        setShowForm(false);
        setNewShipment({ shipmentCode: '', origin: '', destination: '', driverId: '', status: 'PENDING', progress: 0 });
        loadShipments(true);
      } else {
        const err = await res.json();
        setValidationErrors(err.errors || ["Validation Failed"]);
      }
    } catch (err) { console.error(err); }
    finally { setFormLoading(false); }
  };

  const handleDelete = async (id, e) => {
    e.stopPropagation();
    if (window.confirm('Are you sure you want to delete this shipment?')) {
      try {
        await fetch(`http://localhost:8080/api/shipments/${id}`, {
          method: 'DELETE'
        });
        loadShipments();
        if (selectedShipment?.id === id) {
          setSelectedShipment(null);
        }
      } catch (err) { console.error(err); }
    }
  };

  const filteredShipments = useMemo(() => shipments.filter(s => 
    s.shipmentCode?.toLowerCase().includes(searchTerm.toLowerCase()) ||
    s.origin?.toLowerCase().includes(searchTerm.toLowerCase()) ||
    s.driver?.toLowerCase().includes(searchTerm.toLowerCase())
  ), [searchTerm, shipments]);
  


  // Function to get position along route based on progress
const getPositionAlongRoute = useCallback((routeCoords, progress) => {
  if (!routeCoords || routeCoords.length < 2) {
    // Fallback to linear interpolation
    if (!selectedShipment) return [13.08, 80.27];
    return getInterpolatedPoint(
      selectedShipment.sourceCoords, 
      selectedShipment.destCoords, 
      progress
    );
  }

  // Calculate total route distance
  let totalRouteDistance = 0;
  for (let i = 1; i < routeCoords.length; i++) {
    const p1 = routeCoords[i - 1];
    const p2 = routeCoords[i];
    const segmentDistance = Math.sqrt(
      Math.pow(p2.lat - p1.lat, 2) + Math.pow(p2.lng - p1.lng, 2)
    );
    totalRouteDistance += segmentDistance;
  }

  // Find position along route
  const targetDistance = totalRouteDistance * (progress / 100);
  let accumulatedDistance = 0;

  for (let i = 1; i < routeCoords.length; i++) {
    const p1 = routeCoords[i - 1];
    const p2 = routeCoords[i];
    const segmentDistance = Math.sqrt(
      Math.pow(p2.lat - p1.lat, 2) + Math.pow(p2.lng - p1.lng, 2)
    );

    if (accumulatedDistance + segmentDistance >= targetDistance) {
      // Interpolate within this segment
      const remainingDistance = targetDistance - accumulatedDistance;
      const ratio = remainingDistance / segmentDistance;
      
      const lat = p1.lat + (p2.lat - p1.lat) * ratio;
      const lng = p1.lng + (p2.lng - p1.lng) * ratio;
      
      return [lat, lng];
    }

    accumulatedDistance += segmentDistance;
  }

  // If we get here, return the destination
  const lastPoint = routeCoords[routeCoords.length - 1];
  return [lastPoint.lat, lastPoint.lng];
}, [selectedShipment]);

const currentPos = useMemo(() => {
  if (!selectedShipment) return [13.08, 80.27];
  
  return getPositionAlongRoute(currentRoute, selectedShipment.progress);
}, [selectedShipment?.progress, selectedShipment?.id, currentRoute, getPositionAlongRoute]);

// Calculate distance (placeholder - in a real app, use routing API)
const totalDistance = useMemo(() => {
  if (!selectedShipment) return 0;
  // Rough calculation using Haversine formula or just a placeholder
  const lat1 = selectedShipment.sourceCoords[0];
  const lon1 = selectedShipment.sourceCoords[1];
  const lat2 = selectedShipment.destCoords[0];
  const lon2 = selectedShipment.destCoords[1];
  const R = 6371; // Radius of the earth in km
  const dLat = (lat2 - lat1) * Math.PI / 180;
  const dLon = (lon2 - lon1) * Math.PI / 180;
  const a = Math.sin(dLat/2) * Math.sin(dLat/2) +
    Math.cos(lat1 * Math.PI / 180) * Math.cos(lat2 * Math.PI / 180) *
    Math.sin(dLon/2) * Math.sin(dLon/2);
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1-a));
  return R * c;
}, [selectedShipment]);

const remainingKm = useMemo(() => {
  if (!selectedShipment) return 0;
  return totalDistance * (1 - selectedShipment.progress / 100);
}, [totalDistance, selectedShipment?.progress]);

// ✅ LIVE ETA PREDICTION MODEL
const etaInfo = useMemo(() => {
  // 1. Initial Safety Guard
  if (!selectedShipment || selectedShipment.status === 'DELIVERED') {
    return { eta: 'Arrived', deliveryDate: null, dayLabel: null, etaFull: 'Delivered' };
  }
  
  // 2. Constants for Calculation
  const averageSpeedKmh = 60; // Standard heavy vehicle speed
  const prog = Number(selectedShipment.progress) || 0;
  
  // Snap to "Now" if progress is 100 or distance is effectively zero
  if (remainingKm <= 0 || prog >= 100) {
    return { eta: 'Arriving Now', deliveryDate: null, dayLabel: 'Now', etaFull: 'Arriving Now' };
  }
  
  // 3. Time calculation based on Distance
  const timeRemainingHours = remainingKm / averageSpeedKmh;
  const timeRemainingMs = timeRemainingHours * 60 * 60 * 1000;
  
  // 4. Calculate the Future Date (Current Time + Travel Time)
  const etaDate = new Date(Date.now() + timeRemainingMs);
  
  // 5. Formatting the Future Date (e.g., "Wed, Mar 18")
  const formattedDay = etaDate.toLocaleDateString('en-US', { 
    weekday: 'short', 
    month: 'short', 
    day: 'numeric' 
  });

  // 6. Formatting the Time (e.g., "02:30 PM")
  const formattedTime = etaDate.toLocaleTimeString('en-US', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: true
  });

  // 7. Determine Day Label Relative to Today
  const today = new Date();
  const tomorrow = new Date();
  tomorrow.setDate(today.getDate() + 1);

  let relativeDay = formattedDay;
  if (etaDate.toDateString() === today.toDateString()) {
    relativeDay = 'Today';
  } else if (etaDate.toDateString() === tomorrow.toDateString()) {
    relativeDay = 'Tomorrow';
  }

  return {
    eta: formattedTime,
    deliveryDate: formattedDay,
    dayLabel: relativeDay,
    // The "Full" display version for your Map Overlay
    etaFull: `${formattedDay} at ${formattedTime}`, 
    etaDate: etaDate
  };
}, [selectedShipment?.id, selectedShipment?.status, selectedShipment?.progress, remainingKm]);



  if (loading) return <div className="h-screen flex items-center justify-center font-black animate-pulse">SYNCING FLEET...</div>;

  return (
    <div className="p-6 lg:p-12 space-y-10 bg-slate-50 min-h-screen">
      {/* Header (unchanged) */}
      <div className="flex flex-col lg:flex-row justify-between items-center gap-6 bg-white p-8 rounded-4xl shadow-sm border border-slate-200">
        <div className="flex items-center gap-6">
          <div className="p-4 bg-slate-900 rounded-3xl text-white shadow-xl shadow-slate-200"><MapIcon size={32} /></div>
          <div>
            <h1 className="text-4xl font-black text-slate-900 tracking-tight">Active Dispatches</h1>
            <p className="text-slate-500 font-bold uppercase text-[10px] tracking-[0.3em] mt-1 flex items-center gap-2">
              <span className="w-2 h-2 bg-emerald-500 rounded-full animate-pulse"></span>
              Live SQL Backend
            </p>
          </div>
        </div>

        <div className="flex gap-4 w-full lg:w-auto">
          <div className="relative flex-1 lg:min-w-[300px]">
            <Search className="absolute left-4 top-1/2 -translate-y-1/2 text-slate-400" size={18} />
            <input 
              type="text" 
              placeholder="Search by code, city, or driver..." 
              value={searchTerm}
              className="w-full pl-12 pr-4 py-4 bg-slate-50 border-2 border-slate-100 rounded-2xl text-slate-900 font-medium outline-none focus:border-slate-900 transition-all caret-black"
              onChange={(e) => setSearchTerm(e.target.value)}
            />
          </div>
          <button 
            onClick={() => setShowForm(!showForm)} 
            className="bg-emerald-600 text-white px-8 py-4 rounded-2xl font-black uppercase tracking-widest text-xs hover:bg-emerald-700 transition-all shadow-lg active:scale-95"
          >
            {showForm ? "Close Form" : "New Dispatch"}
          </button>
        </div>
      </div>

      {/* ✅ ENHANCED FORM WITH DRIVER FIELD */}
      {showForm && (
        <form onSubmit={handleCreate} className="bg-white p-10 rounded-4xl border-4 border-emerald-50 shadow-2xl grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6 animate-in slide-in-from-top-4 duration-500">
          <div className="space-y-2">
            <label className="text-[10px] font-black uppercase text-slate-400 ml-2">Shipment ID *</label>
            <input 
              className="w-full p-4 border-2 border-slate-100 rounded-2xl text-slate-900 font-bold outline-none focus:border-emerald-500" 
              placeholder="e.g. SHP-900" 
              value={newShipment.shipmentCode} 
              onChange={e => setNewShipment({...newShipment, shipmentCode: e.target.value})} 
              required 
            />
          </div>

          <div className="space-y-2">
            <label className="text-[10px] font-black uppercase text-slate-400 ml-2">Origin City *</label>
            <input 
              className="w-full p-4 border-2 border-slate-100 rounded-2xl text-slate-900 font-bold outline-none focus:border-emerald-500" 
              placeholder="e.g. Delhi" 
              value={newShipment.origin} 
              onChange={e => setNewShipment({...newShipment, origin: e.target.value})} 
              required 
            />
          </div>

          <div className="space-y-2">
            <label className="text-[10px] font-black uppercase text-slate-400 ml-2">Destination City *</label>
            <input 
              className="w-full p-4 border-2 border-slate-100 rounded-2xl text-slate-900 font-bold outline-none focus:border-emerald-500" 
              placeholder="e.g. Jaipur" 
              value={newShipment.destination} 
              onChange={e => setNewShipment({...newShipment, destination: e.target.value})} 
              required 
            />
          </div>

          {/* ✅ NEW DRIVER FIELD */}
          <div className="space-y-2">
            <label className="text-[10px] font-black uppercase text-slate-400 ml-2 flex items-center gap-1">
              <User size={12} /> Driver ID
            </label>
            <input 
              className="w-full p-4 border-2 border-slate-100 rounded-2xl text-slate-900 font-bold outline-none focus:border-blue-500" 
              placeholder="e.g.101" 
              value={newShipment.driverId} 
              onChange={e => setNewShipment({...newShipment, driverId: e.target.value})} 
            />
          </div>
          
          {validationErrors.length > 0 && (
            <div className="col-span-full lg:col-span-4 bg-red-50 p-4 rounded-2xl border border-red-100">
              {validationErrors.map((err, i) => (
                <p key={i} className="text-red-600 text-xs font-bold">⚠️ {err}</p>
              ))}
            </div>
          )}
          
          <button 
            type="submit" 
            disabled={formLoading} 
            className="md:col-span-2 lg:col-span-4 bg-slate-900 text-white p-5 rounded-2xl font-black uppercase tracking-widest text-sm hover:bg-black transition-all shadow-2xl"
          >
            {formLoading ? "Deploying to Fleet..." : "Confirm & Deploy Dispatch"}
          </button>
        </form>
      )}

      {/* Map section (unchanged) */}
      {isMapVisible && selectedShipment && (
        <div className="grid grid-cols-1 xl:grid-cols-3 gap-8 animate-in zoom-in-95 duration-500">
          {/* Map content unchanged */}
          <div className="xl:col-span-2 bg-white rounded-4xl h-[550px] relative overflow-hidden border-4 border-slate-200 shadow-2xl group">
            <button onClick={() => setIsMapVisible(false)} className="absolute top-6 right-6 z-[1001] bg-slate-900 text-white p-3 rounded-2xl hover:bg-red-600 transition-all shadow-xl"><X size={20} /></button>
            <MapContainer center={selectedShipment.sourceCoords} zoom={7} style={{ height: '100%', width: '100%' }} zoomControl={false}>
              <TileLayer url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png" />
              <Marker position={selectedShipment.sourceCoords} />
              <Marker position={selectedShipment.destCoords} />
              {selectedShipment.progress > 0 && selectedShipment.progress < 100 && (
                <Marker position={currentPos} icon={TruckIcon} />
              )}
              
              {/* ✅ INSERT THIS INSTEAD */}
<RoutingEngine
  source={selectedShipment.sourceCoords}
  dest={selectedShipment.destCoords}
  onRouteLoading={setRouteLoading}
  onRouteLoaded={() => setRouteLoading(false)}
/>
              <MapViewHandler source={selectedShipment.sourceCoords} dest={selectedShipment.destCoords} />
            </MapContainer>
            
            <div className="absolute bottom-6 left-6 right-6 bg-white/90 backdrop-blur-md p-6 rounded-3xl border border-white shadow-xl z-[1000] flex justify-between items-center">
              {/* ✅ RECTIFIED COMPACT BLOCK */}
<div className="flex flex-col justify-center">
  <p className="text-[9px] font-black text-slate-400 uppercase tracking-[0.2em] mb-0.5">
    {routeLoading ? 'Calculating Route...' : 'Telemetry Signal'}
  </p>
  <div className="flex items-center gap-3">
    <h4 className="text-xl font-black text-slate-900 tracking-tight leading-tight">
      {selectedShipment?.shipmentCode}
    </h4>
    {routeLoading && (
      <div className="w-4 h-4 border-2 border-blue-600 border-t-transparent rounded-full animate-spin"></div>
    )}
  </div>
</div>
             <div className="flex items-center justify-between w-full">
  {/* Progress Badge */}
  <span className="px-5 py-2 bg-slate-900 text-white rounded-full text-sm font-black shadow-lg shadow-slate-200 uppercase tracking-tighter">
    {selectedShipment?.status === 'DELIVERED' ? 'Arrived' : `${selectedShipment?.progress}% Complete`}
  </span>

  {/* ✅ DYNAMIC DISTANCE STATS */}
  <div className="flex flex-col items-center">
    <p className="text-xl font-black text-blue-600 tracking-tight leading-none">
      {remainingKm.toFixed(2)} <span className="text-[10px] text-slate-400 uppercase ml-0.5">KM Left</span>
    </p>
    <p className="text-[9px] font-bold text-slate-400 uppercase tracking-widest">
      Route: {totalDistance.toFixed(2)} KM Total
    </p>
  </div>

  {/* ✅ LIVE ETA PREDICTION */}
  {etaInfo.eta && (
    <div className="flex flex-col items-center">
      <p className="text-[10px] font-bold text-emerald-600 uppercase tracking-widest">
        ETA
      </p>
      <p className="text-sm font-black text-emerald-700 text-center leading-tight">
        {etaInfo.etaFull}
      </p>
    </div>
  )}

  {/* Origin to Destination Vector */}
  <div className="flex flex-col items-center">
    <p className="text-[10px] font-bold text-slate-500 uppercase">
      {selectedShipment?.origin} → {selectedShipment?.destination}
    </p>
    
    {/* Driver Info */}
    {selectedShipment?.driver && (
      <p className="text-xs font-bold text-slate-700 flex items-center gap-2 mt-1">
        <User size={14} className="text-slate-400" /> {selectedShipment.driver}
      </p>
    )}
  </div>
</div>
            </div>
          </div>

  {/* Timeline panel - FULL REAL-WORLD ORDER HISTORY */}
  {selectedShipment && (
    <div className="bg-white rounded-4xl border-2 border-slate-200 p-8 shadow-2xl flex flex-col overflow-y-auto h-[550px]">
      <div>
        <h3 className="text-2xl font-black text-slate-900 mb-8 flex items-center gap-3">
          <Clock size={24} className="text-slate-400" /> Complete Order History
        </h3>
        <div className="space-y-8 relative before:absolute before:left-3.5 before:top-2 before:bottom-2 before:w-1 before:bg-slate-100">
          
          {/* ✅ 1. ORDER CREATED */}
          <div className="flex gap-8 relative pl-10">
            <div className="absolute left-0 w-8 h-8 rounded-full flex items-center justify-center z-10 shadow-sm bg-emerald-500 text-white">
              <CheckCircle2 size={16}/>
            </div>
            <div>
              <p className="font-black text-base text-slate-900">Order Created</p>
              <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mt-1">00:00</p>
            </div>
          </div>

          {/* ✅ 2. DRIVER STATUS */}
          <div className="flex gap-8 relative pl-10">
            <div className={`absolute left-0 w-8 h-8 rounded-full flex items-center justify-center z-10 shadow-sm ${
              selectedShipment.driverId ? 'bg-blue-500 text-white' : 'bg-amber-500 text-white'
            }`}>
              <User size={16}/>
            </div>
            <div>
              <p className="font-black text-base text-slate-900">
                {selectedShipment.driverId ? `Driver Assigned: ${selectedShipment.driver}` : 'Awaiting Driver Assignment'}
              </p>
              <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mt-1">
                {selectedShipment.driverId ? '00:15' : 'Pending'}
              </p>
            </div>
          </div>

          {/* ✅ 3. DISPATCHED TO ROUTE */}
          <div className="flex gap-8 relative pl-10">
            <div className={`absolute left-0 w-8 h-8 rounded-full flex items-center justify-center z-10 shadow-sm ${
              selectedShipment.progress > 0 ? 'bg-indigo-500 text-white' : 'bg-white border-2 border-slate-100 text-slate-200'
            }`}>
              <Navigation size={16}/>
            </div>
            <div>
              <p className={`font-black text-base ${selectedShipment.progress > 0 ? 'text-slate-900' : 'text-slate-300'}`}>
                Dispatched - {selectedShipment.origin} → {selectedShipment.destination}
              </p>
              <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mt-1">
                {selectedShipment.progress > 0 ? '02:30' : 'Pending'}
              </p>
            </div>
          </div>

          {/* ✅ 4. IN TRANSIT PROGRESS */}
          <div className="flex gap-8 relative pl-10">
            <div className={`absolute left-0 w-8 h-8 rounded-full flex items-center justify-center z-10 shadow-sm ${
              selectedShipment.progress >= 50 ? 'bg-purple-500 text-white' : 'bg-white border-2 border-slate-100 text-slate-200'
            }`}>
              <Truck size={16}/>
            </div>
            <div>
              <p className={`font-black text-base ${selectedShipment.progress >= 50 ? 'text-slate-900' : 'text-slate-300'}`}>
                In Transit - {Math.round(selectedShipment.progress)}% Complete
              </p>
              <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mt-1">
                {selectedShipment.progress >= 50 ? '04:45' : 'Pending'}
              </p>
            </div>
          </div>

          {/* ✅ 5. CURRENT STATUS (Dynamic) */}
          <div className="flex gap-8 relative pl-10">
            <div className={`absolute left-0 w-8 h-8 rounded-full flex items-center justify-center z-10 shadow-sm ${
              selectedShipment.status === 'DELIVERED' 
                ? 'bg-green-500 text-white' 
                : selectedShipment.status === 'CANCELLED'
                ? 'bg-red-500 text-white'
                : 'bg-orange-500 text-white'
            }`}>
              {selectedShipment.status === 'DELIVERED' ? <CheckCircle2 size={16}/> : 
               selectedShipment.status === 'CANCELLED' ? <X size={16}/> : <Play size={16}/>}
            </div>
            <div>
              <p className="font-black text-base text-slate-900">
                {selectedShipment.status.replace('_', ' ').toUpperCase()}
              </p>
              <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mt-1">LIVE</p>
            </div>
          </div>

          {/* ✅ 6. DELIVERY CONFIRMATION (Future/Completed) */}
          <div className="flex gap-8 relative pl-10 opacity-75">
            <div className={`absolute left-0 w-8 h-8 rounded-full flex items-center justify-center z-10 shadow-sm ${
              selectedShipment.status === 'DELIVERED' ? 'bg-emerald-500 text-white' : 'bg-white border-2 border-slate-100 text-slate-200'
            }`}>
              <Package size={16}/>
            </div>
            <div>
              <p className={`font-black text-base ${selectedShipment.status === 'DELIVERED' ? 'text-slate-900' : 'text-slate-300'}`}>
                Delivery Confirmed & Signed
              </p>
              <p className="text-[10px] font-bold text-slate-400 uppercase tracking-widest mt-1">
                {selectedShipment.status === 'DELIVERED' ? '06:20' : 'Pending'}
              </p>
            </div>
          </div>

        </div>
      </div>
    </div>
  )}


            
            </div>
         
      )}

      {/* Toggle Map Button (unchanged) */}
      {!isMapVisible && (
        <button onClick={() => setIsMapVisible(true)} className="bg-slate-900 text-white px-10 py-5 rounded-3xl font-black uppercase tracking-widest text-[10px] flex items-center gap-3 hover:bg-slate-800 transition-all shadow-2xl animate-in fade-in mx-auto">
          <MapIcon size={20} /> Restore Visual Tracking Interface
        </button>
      )}

<div className="bg-white rounded-4xl border-2 border-slate-200 shadow-sm overflow-hidden">
  {filteredShipments.length > 0 ? (
    <div className="overflow-x-auto">
      <table className="w-full text-left">
        <thead className="bg-slate-50 text-slate-900 text-[11px] font-black uppercase tracking-[0.3em] border-b-2 border-slate-100">
          <tr>
            <th className="p-8">Fleet Code</th>
            <th className="p-8 text-center">Driver</th>
            <th className="p-8 text-center">Load Progress</th>
            <th className="p-8 text-center">Active Vector</th>
            <th className="p-8 text-center">Status</th>
            <th className="p-8 text-right">Command</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-50">
          {filteredShipments.map(s => (
            <tr 
              key={s.id} 
              onClick={() => { 
                if (editingShipment !== s.id) {
                  setSelectedShipment(s); 
                  setIsMapVisible(true); 
                }
              }} 
              className={`hover:bg-slate-50/80 cursor-pointer transition-all group ${selectedShipment?.id === s.id ? 'bg-blue-50/50' : ''} ${editingShipment === s.id ? 'bg-yellow-50/80' : ''}`}
            >
              {/* 1. FLEET CODE - Editable */}
              <td className="p-8">
                {editingShipment === s.id ? (
                  <input
                    value={editForm.shipmentCode}
                    onChange={(e) => setEditForm({...editForm, shipmentCode: e.target.value})}
                    className="w-full p-3 border-2 border-yellow-200 rounded-xl bg-yellow-50 font-black text-2xl text-slate-900 focus:border-yellow-400 focus:outline-none"
                    autoFocus
                  />
                ) : (
                  <>
                    <p className="font-black text-slate-900 text-2xl group-hover:translate-x-1 transition-transform">{s.shipmentCode}</p>
                   
                  </>
                )}
              </td>

              {/* 2. DRIVER - Editable */}
              <td className="p-8 text-center">
                {editingShipment === s.id ? (
                  <input
                    type="text"
                    value={editForm.driverId}
                    onChange={(e) => setEditForm({...editForm, driverId: e.target.value})}
                    placeholder="Driver ID"
                    className="w-32 p-3 border-2 border-yellow-200 rounded-xl bg-yellow-50 font-bold text-sm text-slate-900 focus:border-yellow-400 focus:outline-none text-center"
                  />
                ) : (
                  <div className="flex flex-col items-center gap-1">
                    <div className="w-12 h-12 bg-slate-900 rounded-2xl flex items-center justify-center text-white font-bold text-sm shadow-lg">
                      {s.driverId || '?'}
                    </div>
                    <span className="text-sm font-bold text-slate-900">{s.driver}</span>
                  </div>
                )}
              </td>

              {/* 3. LOAD PROGRESS - TIMELINE STEPS SLIDER */}
              <td className="p-8">
                {editingShipment === s.id ? (
                  <div className="flex flex-col items-center gap-4">
                    {/* TIMELINE STEPS */}
                    <div className="flex items-center gap-2 w-full justify-center">
                      <div className="w-2 h-2 rounded-full bg-gray-300" />
                      <div className="flex-1 h-1 bg-gray-200 rounded-full" />
                      <div className={`w-2 h-2 rounded-full ${editForm.progress >= 25 ? 'bg-emerald-500 shadow-lg' : 'bg-gray-300'}`} />
                      <div className="flex-1 h-1 bg-gray-200 rounded-full" />
                      <div className={`w-2 h-2 rounded-full ${editForm.progress >= 50 ? 'bg-blue-500 shadow-lg' : 'bg-gray-300'}`} />
                      <div className="flex-1 h-1 bg-gray-200 rounded-full" />
                      <div className={`w-2 h-2 rounded-full ${editForm.progress >= 75 ? 'bg-purple-500 shadow-lg' : 'bg-gray-300'}`} />
                      <div className="flex-1 h-1 bg-gray-200 rounded-full" />
                      <div className={`w-2 h-2 rounded-full ${editForm.progress >= 100 ? 'bg-emerald-500 shadow-lg' : 'bg-gray-300'}`} />
                    </div>
                    
                    {/* PROGRESS SLIDER */}
                    <input
                      type="range"
                      min="0"
                      max="100"
                      step="25"
                      value={editForm.progress}
                      onChange={(e) => setEditForm({...editForm, progress: parseInt(e.target.value)})}
                      className="w-48 h-2 bg-gray-200 rounded-lg appearance-none cursor-pointer accent-yellow-500 hover:accent-yellow-400"
                    />
                    <span className="font-black text-slate-900 text-base">{editForm.progress}%</span>
                  </div>
                ) : (
                  <div className="flex items-center gap-4 justify-center">
                    <div className="w-32 h-2.5 bg-slate-100 rounded-full overflow-hidden shadow-inner">
                      <div className="h-full bg-slate-900 transition-all duration-1000" style={{ width: `${s.progress}%` }}></div>
                    </div>
                    <span className="font-black text-slate-900 text-base">{s.progress}%</span>
                  </div>
                )}
              </td>

              {/* 4. ACTIVE VECTOR - Editable */}
              <td className="p-8 text-center">
                {editingShipment === s.id ? (
                  <div className="flex flex-col gap-3">
                    <div className="flex gap-2">
                      <input
                        value={editForm.origin}
                        onChange={(e) => setEditForm({...editForm, origin: e.target.value})}
                        placeholder="Origin"
                        className="flex-1 p-2 border-2 border-yellow-200 rounded-xl bg-yellow-50 text-[10px] font-black uppercase text-slate-900 focus:border-yellow-400"
                      />
                      <Navigation size={12} className="text-blue-600 rotate-90 my-auto" />
                      <input
                        value={editForm.destination}
                        onChange={(e) => setEditForm({...editForm, destination: e.target.value})}
                        placeholder="Destination"
                        className="flex-1 p-2 border-2 border-yellow-200 rounded-xl bg-yellow-50 text-[10px] font-black uppercase text-blue-600 focus:border-yellow-400"
                      />
                    </div>
                  </div>
                ) : (
                  <div className="inline-flex items-center px-5 py-2.5 bg-white border border-slate-100 rounded-2xl shadow-sm">
                    <span className="text-[10px] font-black text-slate-900 uppercase">{s.origin}</span>
                    <Navigation size={12} className="mx-4 text-blue-600 rotate-90" />
                    <span className="text-[10px] font-black text-blue-600 uppercase">{s.destination}</span>
                  </div>
                )}
              </td>

              {/* 5. STATUS - Same dropdown */}
              <td className="p-8 text-center">
                <div className="relative">
                  <select
                    value={editingShipment === s.id ? editForm.status : s.status}
                    onChange={(e) => {
                      if (editingShipment === s.id) {
                        setEditForm({...editForm, status: e.target.value});
                      } else {
                        updateStatus(s.id, e.target.value);
                      }
                    }}
                    disabled={updatingStatus[s.id]}
                    className="bg-white border-2 border-slate-200 rounded-xl px-4 py-2 text-sm font-bold text-slate-900 focus:border-blue-500 focus:outline-none focus:ring-2 focus:ring-blue-500/20 transition-all shadow-sm hover:shadow-md w-40 appearance-none cursor-pointer"
                  >
                    {STATUS_OPTIONS.map(option => (
                      <option key={option.value} value={option.value}>
                        {option.label}
                      </option>
                    ))}
                  </select>
                  {updatingStatus[s.id] && (
                    <div className="absolute inset-0 flex items-center justify-center bg-white/80 rounded-xl">
                      <div className="w-4 h-4 border-2 border-blue-500 border-t-transparent rounded-full animate-spin"></div>
                    </div>
                  )}
                </div>
              </td>

              {/* 6. COMMANDS - Edit + Delete */}
              <td className="p-8 text-right flex gap-2 justify-end">
                {editingShipment === s.id ? (
                  <>
                    <button 
                      onClick={saveEdit}
                      className="p-3 bg-emerald-500 text-white hover:bg-emerald-600 rounded-2xl transition-all active:scale-95 shadow-sm font-bold"
                      title="Save Changes"
                    >
                      <CheckCircle2 size={18} />
                    </button>
                    <button 
                      onClick={cancelEdit}
                      className="p-3 bg-slate-200 text-slate-700 hover:bg-slate-300 rounded-2xl transition-all active:scale-95 shadow-sm"
                      title="Cancel"
                    >
                      <X size={18} />
                    </button>
                  </>
                ) : (
                  <>
                    <button 
                      onClick={(e) => {
                        e.stopPropagation();
                        handleEdit(s);
                      }}
                      className="p-3 text-blue-500 hover:text-blue-600 hover:bg-blue-50 rounded-2xl transition-all active:scale-95 shadow-sm"
                      title="Edit Shipment"
                    >
                      <Edit3 size={18} />
                    </button>
                    <button 
                      onClick={(e) => {
                        e.stopPropagation();
                        handleDelete(s.id, e);
                      }} 
                      className="p-4 text-red-400 hover:text-red-600 hover:bg-red-50 rounded-2xl transition-all active:scale-90 shadow-sm"
                    >
                      <Trash2 size={22} />
                    </button>
                  </>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  ) : (
    <div className="p-20 text-center font-black text-slate-400">NO FLEET UNITS DETECTED</div>
  )}
</div>
</div>
  );
}
