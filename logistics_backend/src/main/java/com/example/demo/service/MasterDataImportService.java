package com.example.demo.service;

import com.example.demo.dto.InventoryImportRowRequest;
import com.example.demo.dto.LocationUpsertRequest;
import com.example.demo.dto.MasterDataImportResponse;
import com.example.demo.dto.VehicleUpsertRequest;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Location;
import com.example.demo.entity.Vehicle;
import com.example.demo.exception.MasterDataValidationException;
import com.example.demo.exception.MasterDataValidationException.RowError;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.TenantContext;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class MasterDataImportService {

    private static final int MAX_IMPORT_ROWS = 5000;
    private static final Pattern HUB_CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9_-]{1,63}$");
    private static final Pattern VEHICLE_CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9_-]{1,49}$");
    private static final Pattern SKU_PATTERN = Pattern.compile("^[A-Z0-9-]+$");
    private static final Pattern E164_PHONE_PATTERN = Pattern.compile("^\\+[1-9]\\d{7,14}$");
    private static final Pattern REPEATED_DIGITS_PATTERN = Pattern.compile("(\\d)\\1{6,}");
    private static final Set<String> VALID_VEHICLE_CLASSES = Set.of("HEAVY_TRUCK", "MEDIUM_VAN", "EXPRESS_COURIER");
    private static final List<String> PLACEHOLDER_DIGIT_SEQUENCES = List.of(
            "0000000", "1111111", "1234567", "1234567890", "0123456789", "9876543210", "9876543"
    );

    private final LocationRepository locationRepository;
    private final VehicleRepository vehicleRepository;
    private final InventoryItemRepository inventoryItemRepository;
    private final OperationalAuditService operationalAuditService;

    @Autowired
    public MasterDataImportService(LocationRepository locationRepository,
                                   VehicleRepository vehicleRepository,
                                   InventoryItemRepository inventoryItemRepository,
                                   OperationalAuditService operationalAuditService) {
        this.locationRepository = locationRepository;
        this.vehicleRepository = vehicleRepository;
        this.inventoryItemRepository = inventoryItemRepository;
        this.operationalAuditService = operationalAuditService;
    }

    @Transactional
    public MasterDataImportResponse importLocations(List<LocationUpsertRequest> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new MasterDataValidationException(
                    "Locations import payload must contain at least one row",
                    List.of(new RowError(0, "rows", null, "At least one location row is required")));
        }
        enforceMaxRows(rows.size());

        List<RowError> errors = new ArrayList<>();
        Set<String> batchCodes = new HashSet<>();
        Set<String> batchCities = new HashSet<>();

        List<ValidatedLocation> validated = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            int rowNum = i + 1;
            LocationUpsertRequest row = rows.get(i);
            if (row == null) {
                errors.add(new RowError(rowNum, "row", null, "Row must not be null"));
                continue;
            }
            String code = trimUpper(row.getCode());
            String name = trim(row.getName());
            String city = trim(row.getCity());
            String region = trim(row.getRegion());
            String country = trimUpper(row.getCountry());
            if (country == null || country.isBlank()) {
                country = "IN";
            }

            if (code == null || !HUB_CODE_PATTERN.matcher(code).matches()) {
                errors.add(new RowError(rowNum, "code", row.getCode(),
                        "Hub code is required and must match ^[A-Z0-9][A-Z0-9_-]{1,63}$"));
            } else if (!batchCodes.add(code)) {
                errors.add(new RowError(rowNum, "code", code, "Duplicate hub code in batch"));
            }

            if (name == null) {
                errors.add(new RowError(rowNum, "name", row.getName(), "Location name is required"));
            }
            if (city == null) {
                errors.add(new RowError(rowNum, "city", row.getCity(), "City is required"));
            } else if (!batchCities.add(city.toLowerCase(Locale.ROOT))) {
                errors.add(new RowError(rowNum, "city", city, "Duplicate city in batch"));
            }
            if (region == null) {
                errors.add(new RowError(rowNum, "region", row.getRegion(), "Region/state is required"));
            }

            Double lat = row.getLatitude();
            Double lng = row.getLongitude();
            if (lat == null || !Double.isFinite(lat) || lat < -90.0 || lat > 90.0) {
                errors.add(new RowError(rowNum, "latitude", String.valueOf(lat),
                        "Latitude must be between -90.0 and 90.0"));
            }
            if (lng == null || !Double.isFinite(lng) || lng < -180.0 || lng > 180.0) {
                errors.add(new RowError(rowNum, "longitude", String.valueOf(lng),
                        "Longitude must be between -180.0 and 180.0"));
            }

            Location.HubType hubType = parseHubType(row.getHubType(), rowNum, errors);

            if (errors.stream().noneMatch(e -> e.row() == rowNum)) {
                validated.add(new ValidatedLocation(code, name, city, region, country, lat, lng, hubType));
            }
        }

        if (!errors.isEmpty()) {
            throw new MasterDataValidationException("Location import validation failed", errors);
        }

        int created = 0;
        int updated = 0;
        List<String> keys = new ArrayList<>();

        String orgId = TenantContext.resolveCurrentOrganizationId();
        for (ValidatedLocation entry : validated) {
            Optional<Location> existingOpt = locationRepository.findByCodeIgnoreCaseAndOrganizationId(entry.code(), orgId)
                    .or(() -> locationRepository.findByCityIgnoreCaseAndOrganizationId(entry.city(), orgId));
            Location entity;
            boolean isUpdate = existingOpt.isPresent();
            if (isUpdate) {
                entity = existingOpt.get();
                entity.setCode(entry.code());
                entity.setName(entry.name());
                entity.setCity(entry.city());
                entity.setState(entry.region());
                entity.setCountry(entry.country());
                entity.setLatitude(entry.latitude());
                entity.setLongitude(entry.longitude());
                entity.setHubType(entry.hubType());
                updated++;
            } else {
                entity = new Location(
                        entry.code(), entry.name(), entry.hubType(),
                        entry.city(), entry.region(), entry.latitude(), entry.longitude(), entry.country());
                entity.setOrganizationId(orgId);
                created++;
            }
            locationRepository.saveAndFlush(entity);
            keys.add(entry.code());
        }

        operationalAuditService.recordOperation(
                "LOCATION",
                "BATCH",
                "MASTER_DATA_LOCATIONS_IMPORTED",
                null,
                null,
                null,
                Map.of("createdCount", created, "updatedCount", updated, "codes", keys),
                String.format("created=%d, updated=%d", created, updated),
                String.valueOf(keys.size()),
                "Imported " + keys.size() + " locations (created=" + created + ", updated=" + updated + ")"
        );

        return new MasterDataImportResponse("LOCATIONS", keys.size(), created, updated, keys);
    }

    @Transactional
    public MasterDataImportResponse importVehicles(List<VehicleUpsertRequest> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new MasterDataValidationException(
                    "Vehicles import payload must contain at least one row",
                    List.of(new RowError(0, "rows", null, "At least one vehicle row is required")));
        }
        enforceMaxRows(rows.size());

        List<RowError> errors = new ArrayList<>();
        Set<String> batchCodes = new HashSet<>();
        Set<String> batchRegs = new HashSet<>();
        List<ValidatedVehicle> validated = new ArrayList<>();

        for (int i = 0; i < rows.size(); i++) {
            int rowNum = i + 1;
            VehicleUpsertRequest row = rows.get(i);
            if (row == null) {
                errors.add(new RowError(rowNum, "row", null, "Row must not be null"));
                continue;
            }

            String vehicleCode = trimUpper(row.getVehicleCode());
            String regNum = trimUpper(row.getRegistrationNumber());
            String driverName = trim(row.getDriverName());
            String vehicleClass = trimUpper(row.getVehicleClass());
            String homeHubCode = trimUpper(row.getHomeHubCode());
            BigDecimal capacityKg = row.getCapacityKg();
            String phone = trim(row.getPhone());

            if (vehicleCode == null || !VEHICLE_CODE_PATTERN.matcher(vehicleCode).matches()) {
                errors.add(new RowError(rowNum, "vehicleCode", row.getVehicleCode(),
                        "Vehicle code is required and must match ^[A-Z0-9][A-Z0-9_-]{1,49}$"));
            } else if (!batchCodes.add(vehicleCode)) {
                errors.add(new RowError(rowNum, "vehicleCode", vehicleCode, "Duplicate vehicle code in batch"));
            }

            if (regNum == null || regNum.length() > 64) {
                errors.add(new RowError(rowNum, "registrationNumber", row.getRegistrationNumber(),
                        "Registration number is required (max 64 chars)"));
            } else if (!batchRegs.add(regNum)) {
                errors.add(new RowError(rowNum, "registrationNumber", regNum,
                        "Duplicate registration number in batch"));
            }

            if (driverName == null) {
                errors.add(new RowError(rowNum, "driverName", row.getDriverName(), "Driver name is required"));
            }

            if (vehicleClass == null || !VALID_VEHICLE_CLASSES.contains(vehicleClass)) {
                errors.add(new RowError(rowNum, "vehicleClass", row.getVehicleClass(),
                        "vehicleClass must be one of HEAVY_TRUCK, MEDIUM_VAN, EXPRESS_COURIER"));
            }

            if (capacityKg == null || capacityKg.compareTo(BigDecimal.ZERO) <= 0) {
                errors.add(new RowError(rowNum, "capacityKg", String.valueOf(capacityKg),
                        "capacityKg must be greater than 0"));
            }

            String orgId = TenantContext.resolveCurrentOrganizationId();
            if (homeHubCode == null || !locationRepository.existsByCodeIgnoreCaseAndOrganizationId(homeHubCode, orgId)) {
                errors.add(new RowError(rowNum, "homeHubCode", row.getHomeHubCode(),
                        "homeHubCode must reference an existing Location hub code"));
            }

            if (phone != null) {
                if (!isValidE164NonPlaceholder(phone)) {
                    errors.add(new RowError(rowNum, "phone", phone,
                            "Phone must be valid E.164 format (+<country><number>) and not a placeholder sequence"));
                }
            }

            Vehicle.Status status = parseVehicleStatus(row.getStatus(), rowNum, errors);

            if (errors.stream().noneMatch(e -> e.row() == rowNum)) {
                validated.add(new ValidatedVehicle(
                        vehicleCode, regNum, driverName, vehicleClass, capacityKg, homeHubCode, phone, status));
            }
        }

        if (!errors.isEmpty()) {
            throw new MasterDataValidationException("Vehicle import validation failed", errors);
        }

        int created = 0;
        int updated = 0;
        List<String> keys = new ArrayList<>();

        String orgId = TenantContext.resolveCurrentOrganizationId();
        for (ValidatedVehicle entry : validated) {
            Optional<Vehicle> existingOpt = vehicleRepository.findByVehicleCodeIgnoreCaseAndOrganizationId(
                            entry.vehicleCode(), orgId)
                    .or(() -> vehicleRepository.findByRegistrationNumberIgnoreCaseAndOrganizationId(
                            entry.registrationNumber(), orgId));
            Vehicle entity;
            if (existingOpt.isPresent()) {
                entity = existingOpt.get();
                entity.setVehicleCode(entry.vehicleCode());
                entity.setRegistrationNumber(entry.registrationNumber());
                entity.setDriverName(entry.driverName());
                entity.setVehicleClass(entry.vehicleClass());
                entity.setCapacityKg(entry.capacityKg());
                entity.setHomeHubCode(entry.homeHubCode());
                entity.setPhone(entry.phone());
                entity.setStatus(entry.status());
                updated++;
            } else {
                entity = new Vehicle(entry.vehicleCode(), entry.driverName(), entry.phone());
                entity.setOrganizationId(orgId);
                entity.setRegistrationNumber(entry.registrationNumber());
                entity.setVehicleClass(entry.vehicleClass());
                entity.setCapacityKg(entry.capacityKg());
                entity.setHomeHubCode(entry.homeHubCode());
                entity.setStatus(entry.status());
                created++;
            }
            vehicleRepository.saveAndFlush(entity);
            keys.add(entry.vehicleCode());
        }

        operationalAuditService.recordOperation(
                "VEHICLE",
                "BATCH",
                "MASTER_DATA_VEHICLES_IMPORTED",
                null,
                null,
                null,
                Map.of("createdCount", created, "updatedCount", updated, "vehicleCodes", keys),
                String.format("created=%d, updated=%d", created, updated),
                String.valueOf(keys.size()),
                "Imported " + keys.size() + " vehicles (created=" + created + ", updated=" + updated + ")"
        );

        return new MasterDataImportResponse("VEHICLES", keys.size(), created, updated, keys);
    }

    @Transactional
    public MasterDataImportResponse importInventory(List<InventoryImportRowRequest> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new MasterDataValidationException(
                    "Inventory import payload must contain at least one row",
                    List.of(new RowError(0, "rows", null, "At least one inventory row is required")));
        }
        enforceMaxRows(rows.size());

        List<RowError> errors = new ArrayList<>();
        Set<String> batchSkuWarehouse = new HashSet<>();
        Set<String> batchSkus = new HashSet<>();
        Map<String, Location> resolvedHubs = new HashMap<>();
        List<ValidatedInventory> validated = new ArrayList<>();

        for (int i = 0; i < rows.size(); i++) {
            int rowNum = i + 1;
            InventoryImportRowRequest row = rows.get(i);
            if (row == null) {
                errors.add(new RowError(rowNum, "row", null, "Row must not be null"));
                continue;
            }

            String sku = trimUpper(row.getSku());
            String name = trim(row.getName());
            String variant = trim(row.getVariant());
            String brand = trim(row.getBrand());
            String warehouseCode = trimUpper(row.getWarehouseCode());
            String binLocation = trim(row.getLocation());
            if (binLocation == null) {
                binLocation = "Receiving Bay";
            }
            BigDecimal unitPrice = row.getUnitPrice();
            String currency = trimUpper(row.getCurrency());
            Integer qty = row.getInitialAvailableQty();
            Integer threshold = row.getReorderThreshold() != null ? row.getReorderThreshold() : 20;

            String orgId = TenantContext.resolveCurrentOrganizationId();
            if (sku == null || sku.length() > 50 || !SKU_PATTERN.matcher(sku).matches()) {
                errors.add(new RowError(rowNum, "sku", row.getSku(),
                        "SKU is required and must match ^[A-Z0-9-]+$"));
            } else {
                if (!batchSkus.add(sku) || inventoryItemRepository.existsBySkuAndOrganizationId(sku, orgId)) {
                    errors.add(new RowError(rowNum, "sku", sku, "SKU already exists or is duplicated in batch"));
                }
            }

            if (name == null) {
                errors.add(new RowError(rowNum, "name", row.getName(), "Item name is required"));
            }

            InventoryItem.Category category = parseCategory(row.getCategory(), rowNum, errors);

            Location hub = null;
            if (warehouseCode == null) {
                errors.add(new RowError(rowNum, "warehouseCode", row.getWarehouseCode(), "warehouseCode is required"));
            } else {
                hub = resolvedHubs.computeIfAbsent(warehouseCode,
                        code -> locationRepository.findByCodeIgnoreCaseAndOrganizationId(code, orgId).orElse(null));
                if (hub == null) {
                    errors.add(new RowError(rowNum, "warehouseCode", warehouseCode,
                            "warehouseCode does not match an existing Location hub"));
                }
            }

            if (sku != null && warehouseCode != null && !batchSkuWarehouse.add(sku + "::" + warehouseCode)) {
                errors.add(new RowError(rowNum, "sku", sku, "Duplicate (sku, warehouseCode) pair in batch"));
            }

            if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) < 0) {
                errors.add(new RowError(rowNum, "unitPrice", String.valueOf(unitPrice),
                        "unitPrice must be >= 0"));
            }

            if (!isValidIso4217Currency(currency)) {
                errors.add(new RowError(rowNum, "currency", row.getCurrency(),
                        "currency must be a valid 3-letter ISO-4217 code (e.g., INR, USD, EUR)"));
            }

            if (qty == null || qty < 0) {
                errors.add(new RowError(rowNum, "initialAvailableQty", String.valueOf(qty),
                        "initialAvailableQty must be >= 0"));
            }

            if (threshold < 0) {
                errors.add(new RowError(rowNum, "reorderThreshold", String.valueOf(threshold),
                        "reorderThreshold must be >= 0"));
            }

            if (errors.stream().noneMatch(e -> e.row() == rowNum) && hub != null) {
                String warehouseName = hub.getName() != null && !hub.getName().isBlank()
                        ? hub.getName()
                        : hub.getCity();
                validated.add(new ValidatedInventory(
                        sku, name, variant, brand, category, warehouseCode, warehouseName,
                        binLocation, unitPrice, currency, qty, threshold));
            }
        }

        if (!errors.isEmpty()) {
            throw new MasterDataValidationException("Inventory import validation failed", errors);
        }

        String orgId = TenantContext.resolveCurrentOrganizationId();
        List<String> keys = new ArrayList<>();
        for (ValidatedInventory entry : validated) {
            InventoryItem item = new InventoryItem(
                    entry.sku(),
                    entry.name(),
                    entry.category(),
                    entry.initialAvailableQty(),
                    entry.unitPrice(),
                    entry.warehouseName(),
                    entry.binLocation());
            item.setOrganizationId(orgId);
            item.setVariant(entry.variant());
            item.setBrand(entry.brand());
            item.setWarehouseCode(entry.warehouseCode());
            item.setCurrency(entry.currency());
            item.setReorderThreshold(entry.reorderThreshold());
            item.setReservedQuantity(0);
            item.setAvailableQuantity(entry.initialAvailableQty());
            inventoryItemRepository.saveAndFlush(item);
            keys.add(entry.sku());
        }

        operationalAuditService.recordOperation(
                "INVENTORY",
                "BATCH",
                "MASTER_DATA_INVENTORY_IMPORTED",
                null,
                null,
                null,
                Map.of("createdCount", keys.size(), "skus", keys),
                "created=" + keys.size(),
                String.valueOf(keys.size()),
                "Imported " + keys.size() + " inventory SKUs"
        );

        return new MasterDataImportResponse("INVENTORY", keys.size(), keys.size(), 0, keys);
    }

    public List<LocationUpsertRequest> parseLocationsCsv(MultipartFile file) {
        List<Map<String, String>> rows = parseCsvRows(file);
        List<RowError> parseErrors = new ArrayList<>();
        List<LocationUpsertRequest> result = new ArrayList<>();

        for (int i = 0; i < rows.size(); i++) {
            int rowNum = i + 2; // CSV header is row 1
            Map<String, String> r = rows.get(i);
            LocationUpsertRequest dto = new LocationUpsertRequest();
            dto.setCode(r.get("code"));
            dto.setName(r.get("name"));
            dto.setCity(r.get("city"));
            dto.setRegion(firstNonBlank(r.get("region"), r.get("state")));
            dto.setCountry(r.get("country"));
            dto.setHubType(r.get("hubtype"));
            dto.setLatitude(parseDoubleField(r.get("latitude"), rowNum, "latitude", parseErrors));
            dto.setLongitude(parseDoubleField(r.get("longitude"), rowNum, "longitude", parseErrors));
            result.add(dto);
        }
        if (!parseErrors.isEmpty()) {
            throw new MasterDataValidationException("CSV numeric parsing failed", parseErrors);
        }
        return result;
    }

    public List<VehicleUpsertRequest> parseVehiclesCsv(MultipartFile file) {
        List<Map<String, String>> rows = parseCsvRows(file);
        List<RowError> parseErrors = new ArrayList<>();
        List<VehicleUpsertRequest> result = new ArrayList<>();

        for (int i = 0; i < rows.size(); i++) {
            int rowNum = i + 2;
            Map<String, String> r = rows.get(i);
            VehicleUpsertRequest dto = new VehicleUpsertRequest();
            dto.setVehicleCode(firstNonBlank(r.get("vehiclecode"), r.get("code")));
            dto.setRegistrationNumber(firstNonBlank(r.get("registrationnumber"), r.get("regno")));
            dto.setDriverName(r.get("drivername"));
            dto.setVehicleClass(firstNonBlank(r.get("vehicleclass"), r.get("class")));
            dto.setHomeHubCode(firstNonBlank(r.get("homehubcode"), r.get("hubcode")));
            dto.setPhone(r.get("phone"));
            dto.setStatus(r.get("status"));
            dto.setCapacityKg(parseBigDecimalField(r.get("capacitykg"), rowNum, "capacityKg", parseErrors));
            result.add(dto);
        }
        if (!parseErrors.isEmpty()) {
            throw new MasterDataValidationException("CSV numeric parsing failed", parseErrors);
        }
        return result;
    }

    public List<InventoryImportRowRequest> parseInventoryCsv(MultipartFile file) {
        List<Map<String, String>> rows = parseCsvRows(file);
        List<RowError> parseErrors = new ArrayList<>();
        List<InventoryImportRowRequest> result = new ArrayList<>();

        for (int i = 0; i < rows.size(); i++) {
            int rowNum = i + 2;
            Map<String, String> r = rows.get(i);
            InventoryImportRowRequest dto = new InventoryImportRowRequest();
            dto.setSku(r.get("sku"));
            dto.setName(r.get("name"));
            dto.setVariant(r.get("variant"));
            dto.setBrand(r.get("brand"));
            dto.setCategory(r.get("category"));
            dto.setWarehouseCode(r.get("warehousecode"));
            dto.setLocation(firstNonBlank(r.get("location"), firstNonBlank(r.get("binlocation"), r.get("aisle"))));
            dto.setCurrency(r.get("currency"));
            dto.setUnitPrice(parseBigDecimalField(
                    firstNonBlank(r.get("unitprice"), r.get("price")), rowNum, "unitPrice", parseErrors));
            dto.setInitialAvailableQty(parseIntegerField(
                    firstNonBlank(r.get("initialavailableqty"), firstNonBlank(r.get("stock"), r.get("availablequantity"))),
                    rowNum, "initialAvailableQty", parseErrors));
            String rawThreshold = r.get("reorderthreshold");
            if (rawThreshold != null && !rawThreshold.isBlank()) {
                dto.setReorderThreshold(parseIntegerField(rawThreshold, rowNum, "reorderThreshold", parseErrors));
            }
            result.add(dto);
        }
        if (!parseErrors.isEmpty()) {
            throw new MasterDataValidationException("CSV numeric parsing failed", parseErrors);
        }
        return result;
    }

    private List<Map<String, String>> parseCsvRows(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new MasterDataValidationException(
                    "CSV file must not be empty",
                    List.of(new RowError(0, "file", null, "Uploaded CSV file is empty")));
        }
        List<Map<String, String>> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String headerLine = reader.readLine();
            if (headerLine == null || headerLine.isBlank()) {
                throw new MasterDataValidationException(
                        "CSV file must include a header row",
                        List.of(new RowError(1, "header", null, "Missing CSV header row")));
            }
            if (headerLine.startsWith("\uFEFF")) {
                headerLine = headerLine.substring(1);
            }
            List<String> headers = splitCsvLine(headerLine).stream()
                    .map(MasterDataImportService::normalizeHeader)
                    .toList();

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> values = splitCsvLine(line);
                Map<String, String> rowMap = new LinkedHashMap<>();
                for (int c = 0; c < headers.size(); c++) {
                    String value = c < values.size() ? values.get(c) : "";
                    rowMap.put(headers.get(c), value != null ? value.trim() : "");
                }
                rows.add(rowMap);
                if (rows.size() > MAX_IMPORT_ROWS) {
                    throw new MasterDataValidationException(
                            "CSV exceeds maximum allowed rows (" + MAX_IMPORT_ROWS + ")",
                            List.of(new RowError(rows.size(), "file", String.valueOf(rows.size()),
                                    "Maximum " + MAX_IMPORT_ROWS + " rows per import")));
                }
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Failed to read uploaded CSV file: " + ex.getMessage());
        }
        return rows;
    }

    private static List<String> splitCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == ',' && !inQuotes) {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        fields.add(current.toString());
        return fields;
    }

    private static String normalizeHeader(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private Double parseDoubleField(String raw, int rowNum, String field, List<RowError> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ex) {
            errors.add(new RowError(rowNum, field, raw, "Must be a valid decimal number"));
            return null;
        }
    }

    private BigDecimal parseBigDecimalField(String raw, int rowNum, String field, List<RowError> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            errors.add(new RowError(rowNum, field, raw, "Must be a valid decimal number"));
            return null;
        }
    }

    private Integer parseIntegerField(String raw, int rowNum, String field, List<RowError> errors) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            errors.add(new RowError(rowNum, field, raw, "Must be a valid integer"));
            return null;
        }
    }

    private void enforceMaxRows(int count) {
        if (count > MAX_IMPORT_ROWS) {
            throw new MasterDataValidationException(
                    "Import exceeds maximum batch size of " + MAX_IMPORT_ROWS,
                    List.of(new RowError(0, "rows", String.valueOf(count),
                            "Maximum " + MAX_IMPORT_ROWS + " rows allowed")));
        }
    }

    private static boolean isValidE164NonPlaceholder(String phone) {
        if (!E164_PHONE_PATTERN.matcher(phone).matches()) {
            return false;
        }
        String digitsOnly = phone.substring(1);
        if (REPEATED_DIGITS_PATTERN.matcher(digitsOnly).find()) {
            return false;
        }
        for (String seq : PLACEHOLDER_DIGIT_SEQUENCES) {
            if (digitsOnly.contains(seq)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidIso4217Currency(String currencyCode) {
        if (currencyCode == null || !currencyCode.matches("^[A-Z]{3}$")) {
            return false;
        }
        try {
            Currency.getInstance(currencyCode);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private Location.HubType parseHubType(String raw, int rowNum, List<RowError> errors) {
        String normalized = trimUpper(raw);
        if (normalized == null) {
            return Location.HubType.WAREHOUSE;
        }
        try {
            return Location.HubType.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            errors.add(new RowError(rowNum, "hubType", raw,
                    "hubType must be WAREHOUSE, DISTRIBUTION_CENTER, PORT, or TRANSIT_HUB"));
            return null;
        }
    }

    private Vehicle.Status parseVehicleStatus(String raw, int rowNum, List<RowError> errors) {
        String normalized = trimUpper(raw);
        if (normalized == null) {
            return Vehicle.Status.AVAILABLE;
        }
        try {
            return Vehicle.Status.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            errors.add(new RowError(rowNum, "status", raw,
                    "status must be AVAILABLE, IN_TRANSIT, MAINTENANCE, or OFFLINE"));
            return null;
        }
    }

    private InventoryItem.Category parseCategory(String raw, int rowNum, List<RowError> errors) {
        String normalized = trimUpper(raw);
        if (normalized == null) {
            errors.add(new RowError(rowNum, "category", raw, "category is required"));
            return null;
        }
        try {
            return InventoryItem.Category.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            errors.add(new RowError(rowNum, "category", raw,
                    "category must be ELECTRONICS, APPAREL, HOME_KITCHEN, BEAUTY, GROCERY, FURNITURE, or SPORTS"));
            return null;
        }
    }

    private static String trim(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String trimUpper(String s) {
        String t = trim(s);
        return t != null ? t.toUpperCase(Locale.ROOT) : null;
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return fallback;
    }

    private record ValidatedLocation(
            String code, String name, String city, String region, String country,
            double latitude, double longitude, Location.HubType hubType) {
    }

    private record ValidatedVehicle(
            String vehicleCode, String registrationNumber, String driverName, String vehicleClass,
            BigDecimal capacityKg, String homeHubCode, String phone, Vehicle.Status status) {
    }

    private record ValidatedInventory(
            String sku, String name, String variant, String brand, InventoryItem.Category category,
            String warehouseCode, String warehouseName, String binLocation, BigDecimal unitPrice,
            String currency, int initialAvailableQty, int reorderThreshold) {
    }
}
