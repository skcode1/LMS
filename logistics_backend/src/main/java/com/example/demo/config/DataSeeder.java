package com.example.demo.config;

import com.example.demo.entity.DeliveryPartner;
import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Location;
import com.example.demo.entity.User;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.DeliveryPartnerRepository;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.AppSecurityProperties;
import com.example.demo.security.PasswordPolicyValidator;
import com.example.demo.security.TenantContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicyValidator passwordPolicyValidator;
    private final Environment environment;
    private final ObjectProvider<InventoryItemRepository> inventoryRepositoryProvider;
    private final ObjectProvider<LocationRepository> locationRepositoryProvider;
    private final ObjectProvider<VehicleRepository> vehicleRepositoryProvider;
    private final ObjectProvider<DeliveryPartnerRepository> deliveryPartnerRepositoryProvider;
    private final String adminEmail;
    private final String adminPassword;
    private final String operatorEmail;
    private final String operatorPassword;
    private final boolean requirePasswordChange;

    public DataSeeder(UserRepository userRepository,
                      PasswordEncoder passwordEncoder,
                      String adminEmail,
                      String adminPassword,
                      String operatorEmail,
                      String operatorPassword) {
        this(userRepository, passwordEncoder, null, null, null, null, null, null,
                adminEmail, adminPassword, operatorEmail, operatorPassword, true);
    }

    @Autowired
    public DataSeeder(UserRepository userRepository,
                      PasswordEncoder passwordEncoder,
                      PasswordPolicyValidator passwordPolicyValidator,
                      AppSecurityProperties appSecurityProperties,
                      Environment environment,
                      ObjectProvider<InventoryItemRepository> inventoryRepositoryProvider,
                      ObjectProvider<LocationRepository> locationRepositoryProvider,
                      ObjectProvider<VehicleRepository> vehicleRepositoryProvider,
                      ObjectProvider<DeliveryPartnerRepository> deliveryPartnerRepositoryProvider) {
        this(
                userRepository,
                passwordEncoder,
                passwordPolicyValidator,
                environment,
                inventoryRepositoryProvider,
                locationRepositoryProvider,
                vehicleRepositoryProvider,
                deliveryPartnerRepositoryProvider,
                resolveSeedValue(appSecurityProperties != null ? appSecurityProperties.getSeed().getAdminEmail() : null,
                        environment, "app.seed.admin-email"),
                resolveSeedValue(appSecurityProperties != null ? appSecurityProperties.getSeed().getAdminPassword() : null,
                        environment, "app.seed.admin-password"),
                resolveSeedValue(appSecurityProperties != null ? appSecurityProperties.getSeed().getOperatorEmail() : null,
                        environment, "app.seed.operator-email"),
                resolveSeedValue(appSecurityProperties != null ? appSecurityProperties.getSeed().getOperatorPassword() : null,
                        environment, "app.seed.operator-password"),
                appSecurityProperties != null && appSecurityProperties.getSeed().isRequirePasswordChange()
        );
    }

    private DataSeeder(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       PasswordPolicyValidator passwordPolicyValidator,
                       Environment environment,
                       ObjectProvider<InventoryItemRepository> inventoryRepositoryProvider,
                       ObjectProvider<LocationRepository> locationRepositoryProvider,
                       ObjectProvider<VehicleRepository> vehicleRepositoryProvider,
                       ObjectProvider<DeliveryPartnerRepository> deliveryPartnerRepositoryProvider,
                       String adminEmail,
                       String adminPassword,
                       String operatorEmail,
                       String operatorPassword,
                       boolean requirePasswordChange) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicyValidator = passwordPolicyValidator;
        this.environment = environment;
        this.inventoryRepositoryProvider = inventoryRepositoryProvider;
        this.locationRepositoryProvider = locationRepositoryProvider;
        this.vehicleRepositoryProvider = vehicleRepositoryProvider;
        this.deliveryPartnerRepositoryProvider = deliveryPartnerRepositoryProvider;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.operatorEmail = operatorEmail;
        this.operatorPassword = operatorPassword;
        this.requirePasswordChange = requirePasswordChange;
    }

    private static String resolveSeedValue(String fromProps, Environment environment, String legacyKey) {
        if (fromProps != null && !fromProps.isBlank()) {
            return fromProps;
        }
        return environment != null ? environment.getProperty(legacyKey, "") : "";
    }

    @Override
    public void run(String... args) {
        if (userRepository.count() == 0) {
            seedUserIfConfigured(adminEmail, adminPassword, User.Role.ADMIN);
            seedUserIfConfigured(operatorEmail, operatorPassword, User.Role.OPERATOR);
        }
        if (environment != null && environment.acceptsProfiles(Profiles.of("dev"))) {
            seedDevMasterDataAndCatalog();
        }
    }

    private void seedDevMasterDataAndCatalog() {
        String orgId = TenantContext.DEFAULT_ORGANIZATION_ID;

        LocationRepository locationRepo = locationRepositoryProvider != null ? locationRepositoryProvider.getIfAvailable() : null;
        if (locationRepo != null) {
            seedHubIfMissing(locationRepo, orgId, "MUM-HUB-01", "Mumbai Central Hub",
                    Location.HubType.DISTRIBUTION_CENTER, "Mumbai", "Maharashtra", 19.0760, 72.8777);
            seedHubIfMissing(locationRepo, orgId, "DEL-HUB-01", "Delhi North Hub",
                    Location.HubType.DISTRIBUTION_CENTER, "Delhi", "Delhi", 28.6139, 77.2090);
            seedHubIfMissing(locationRepo, orgId, "BLR-HUB-01", "Bangalore Tech Hub",
                    Location.HubType.WAREHOUSE, "Bangalore", "Karnataka", 12.9716, 77.5946);
            seedHubIfMissing(locationRepo, orgId, "MAA-HUB-01", "Chennai Port Terminal",
                    Location.HubType.PORT, "Chennai", "Tamil Nadu", 13.0827, 80.2707);
        }

        VehicleRepository vehicleRepo = vehicleRepositoryProvider != null ? vehicleRepositoryProvider.getIfAvailable() : null;
        if (vehicleRepo != null && vehicleRepo.countByOrganizationId(orgId) == 0) {
            seedTruck(vehicleRepo, orgId, "TRUCK-001", "MH-01-AB-1001", "Vikram Rao",
                    "HEAVY_TRUCK", new BigDecimal("12000.00"), "MUM-HUB-01", "+919820010001");
            seedTruck(vehicleRepo, orgId, "TRUCK-002", "DL-01-CD-2002", "Neha Singh",
                    "MEDIUM_VAN", new BigDecimal("6500.00"), "DEL-HUB-01", "+919811020002");
        }

        DeliveryPartnerRepository partnerRepo = deliveryPartnerRepositoryProvider != null
                ? deliveryPartnerRepositoryProvider.getIfAvailable() : null;
        if (partnerRepo != null && partnerRepo.countByOrganizationId(orgId) == 0) {
            seedDeliveryPartner(partnerRepo, orgId, "PARTNER-BLUE", "BlueDart Express",
                    DeliveryPartner.ServiceTier.EXPRESS, "dispatch@bluedart-ops.example.com", "+919820030001");
            seedDeliveryPartner(partnerRepo, orgId, "PARTNER-DELHIVERY", "Delhivery Freight",
                    DeliveryPartner.ServiceTier.FREIGHT, "ops@delhivery-partner.example.com", "+919811040002");
        }

        InventoryItemRepository invRepo = inventoryRepositoryProvider != null ? inventoryRepositoryProvider.getIfAvailable() : null;
        if (invRepo != null && invRepo.countByOrganizationId(orgId) == 0) {
            seedCatalogItem(invRepo, orgId, "SKU-IND-101", "Industrial IoT Telemetry Gateway",
                    "VirexSense", "5G LoRaWAN", InventoryItem.Category.ELECTRONICS, 45,
                    new BigDecimal("12500.00"), "Mumbai Central Hub", "MUM-HUB-01", "Mumbai");
            seedCatalogItem(invRepo, orgId, "SKU-CLD-204", "Cryo-Insulated Pharma Transit Crate",
                    "CryoVault", "60L Medical", InventoryItem.Category.FURNITURE, 30,
                    new BigDecimal("18900.00"), "Delhi North Hub", "DEL-HUB-01", "Delhi");
            seedCatalogItem(invRepo, orgId, "SKU-PWR-309", "Modular Lithium Micro-Grid Pack",
                    "VoltGrid", "5kWh Rack", InventoryItem.Category.ELECTRONICS, 18,
                    new BigDecimal("42000.00"), "Bangalore Tech Hub", "BLR-HUB-01", "Bangalore");
            log.info("Seeded 3 editable dev demo catalog items for organization {}", orgId);
        }
    }

    private void seedHubIfMissing(LocationRepository repo, String orgId, String code, String name,
                                  Location.HubType hubType, String city, String state,
                                  double lat, double lng) {
        if (repo.existsByCodeIgnoreCaseAndOrganizationId(code, orgId)
                || repo.findByCityIgnoreCaseAndOrganizationId(city, orgId).isPresent()) {
            return;
        }
        Location loc = new Location(code, name, hubType, city, state, lat, lng, "IN");
        loc.setOrganizationId(orgId);
        repo.save(loc);
    }

    private void seedTruck(VehicleRepository repo, String orgId, String code, String regNo, String driverName,
                           String vehicleClass, BigDecimal capacityKg, String homeHubCode, String phone) {
        if (repo.findByVehicleCodeIgnoreCaseAndOrganizationId(code, orgId).isPresent()) {
            return;
        }
        Vehicle v = new Vehicle(code, driverName, phone);
        v.setOrganizationId(orgId);
        v.setRegistrationNumber(regNo);
        v.setVehicleClass(vehicleClass);
        v.setCapacityKg(capacityKg);
        v.setHomeHubCode(homeHubCode);
        v.setStatus(Vehicle.Status.AVAILABLE);
        repo.save(v);
    }

    private void seedDeliveryPartner(DeliveryPartnerRepository repo, String orgId, String code, String name,
                                     DeliveryPartner.ServiceTier tier, String email, String phone) {
        if (repo.existsByPartnerCodeAndOrganizationId(code, orgId)) {
            return;
        }
        DeliveryPartner partner = new DeliveryPartner(code, name, tier);
        partner.setOrganizationId(orgId);
        partner.setContactEmail(email);
        partner.setContactPhone(phone);
        partner.setActive(true);
        repo.save(partner);
    }

    private void seedCatalogItem(InventoryItemRepository repo, String orgId, String sku, String name,
                                 String brand, String variant, InventoryItem.Category category,
                                 int qty, BigDecimal price, String warehouse, String warehouseCode, String location) {
        if (repo.existsBySkuAndOrganizationId(sku, orgId)) {
            return;
        }
        InventoryItem item = new InventoryItem(sku, name, category, qty, price, warehouse, location);
        item.setOrganizationId(orgId);
        item.setBrand(brand);
        item.setVariant(variant);
        item.setWarehouseCode(warehouseCode);
        item.setCurrency("INR");
        item.setReorderThreshold(10);
        repo.save(item);
    }

    private void seedUserIfConfigured(String email, String rawPassword, User.Role role) {
        if (email == null || email.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            log.warn("Skipping bootstrap {} user seed because email or password is not configured", role);
            return;
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (passwordPolicyValidator != null && !passwordPolicyValidator.isCompliant(rawPassword, normalizedEmail)) {
            log.warn("Bootstrap {} password for {} does not meet PasswordPolicyValidator complexity rules; "
                    + "rotate via SEED_{}_PASSWORD or /api/auth/change-password",
                    role, normalizedEmail, role);
        }

        User user = new User(normalizedEmail, passwordEncoder.encode(rawPassword), role);
        user.setPasswordChangedAt(Instant.now());
        user.setMustChangePassword(requirePasswordChange);
        User saved = userRepository.save(user);
        if (passwordPolicyValidator != null && saved != null && saved.getId() != null) {
            passwordPolicyValidator.recordPasswordHash(saved.getId(), saved.getPassword());
        }
        log.info("Seeded default user: {} ({})", normalizedEmail, role);
    }
}
