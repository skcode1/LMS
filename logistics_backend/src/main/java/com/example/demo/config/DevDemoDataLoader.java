package com.example.demo.config;

import com.example.demo.entity.InventoryItem;
import com.example.demo.entity.Location;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.InventoryItemRepository;
import com.example.demo.repository.LocationRepository;
import com.example.demo.repository.VehicleRepository;
import java.math.BigDecimal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@Order(20)
@Profile("dev")
@ConditionalOnProperty(prefix = "app.seed", name = "load-demo-data", havingValue = "true")
public class DevDemoDataLoader implements ApplicationRunner {

    private final LocationRepository locationRepository;
    private final VehicleRepository vehicleRepository;
    private final InventoryItemRepository inventoryItemRepository;

    public DevDemoDataLoader(LocationRepository locationRepository,
                             VehicleRepository vehicleRepository,
                             InventoryItemRepository inventoryItemRepository) {
        this.locationRepository = locationRepository;
        this.vehicleRepository = vehicleRepository;
        this.inventoryItemRepository = inventoryItemRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (locationRepository.count() == 0) {
            seedLocation("DEV-BLR-DC", "DEV_FIXTURE Bengaluru Hub", Location.HubType.DISTRIBUTION_CENTER,
                    "Bengaluru", "Karnataka", 12.9716, 77.5946);
            seedLocation("DEV-BOM-DC", "DEV_FIXTURE Mumbai Hub", Location.HubType.DISTRIBUTION_CENTER,
                    "Mumbai", "Maharashtra", 19.0760, 72.8777);
            seedLocation("DEV-DEL-DC", "DEV_FIXTURE Delhi Hub", Location.HubType.DISTRIBUTION_CENTER,
                    "Delhi", "Delhi", 28.6139, 77.2090);
            seedLocation("DEV-MAA-DC", "DEV_FIXTURE Chennai Hub", Location.HubType.DISTRIBUTION_CENTER,
                    "Chennai", "Tamil Nadu", 13.0827, 80.2707);
            log.info("Loaded DEV_FIXTURE locations for local development");
        }
        if (vehicleRepository.count() == 0) {
            seedVehicle("DEV-TRUCK-001", "DEV-KA01-0001", "DEV_FIXTURE Driver 1", "HEAVY_TRUCK",
                    new BigDecimal("12000.00"), "DEV-BLR-DC");
            seedVehicle("DEV-TRUCK-002", "DEV-TN01-0002", "DEV_FIXTURE Driver 2", "MEDIUM_VAN",
                    new BigDecimal("4500.00"), "DEV-MAA-DC");
            log.info("Loaded DEV_FIXTURE vehicles for local development");
        }
        if (inventoryItemRepository.count() == 0) {
            seedInventory("DEV-SKU-001", "DEV_FIXTURE Pallet Scanner", "Standard", "VirexDev",
                    InventoryItem.Category.ELECTRONICS, 250, new BigDecimal("1299.00"),
                    "DEV_FIXTURE Chennai Hub", "DEV-MAA-DC", "Aisle A-01");
            seedInventory("DEV-SKU-002", "DEV_FIXTURE Cold-Chain Crate", "40L", "VirexDev",
                    InventoryItem.Category.HOME_KITCHEN, 90, new BigDecimal("899.00"),
                    "DEV_FIXTURE Bengaluru Hub", "DEV-BLR-DC", "Aisle B-04");
            log.info("Loaded DEV_FIXTURE inventory items for local development");
        }
    }

    private void seedLocation(String code, String name, Location.HubType hubType,
                              String city, String state, double lat, double lng) {
        Location loc = new Location(code, name, hubType, city, state, lat, lng, "IN");
        locationRepository.save(loc);
    }

    private void seedVehicle(String code, String registrationNumber, String driverName,
                             String vehicleClass, BigDecimal capacityKg, String homeHubCode) {
        Vehicle v = new Vehicle(code, driverName, null);
        v.setRegistrationNumber(registrationNumber);
        v.setVehicleClass(vehicleClass);
        v.setCapacityKg(capacityKg);
        v.setHomeHubCode(homeHubCode);
        vehicleRepository.save(v);
    }

    private void seedInventory(String sku, String name, String variant, String brand,
                               InventoryItem.Category category, int stock, BigDecimal price,
                               String warehouse, String warehouseCode, String aisle) {
        InventoryItem item = new InventoryItem(sku, name, category, stock, price, warehouse, aisle);
        item.setVariant(variant);
        item.setBrand(brand);
        item.setWarehouseCode(warehouseCode);
        item.setCurrency("INR");
        item.setReorderThreshold(25);
        inventoryItemRepository.save(item);
    }
}
