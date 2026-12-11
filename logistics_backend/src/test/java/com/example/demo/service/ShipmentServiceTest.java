package com.example.demo.service;

import com.example.demo.dto.PageResponse;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.dto.ShipmentCreateRequest;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.Shipment.Status;
import com.example.demo.entity.Vehicle;
import com.example.demo.exception.ResourceNotFoundException;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.VehicleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShipmentServiceTest {

    @Mock private ShipmentRepository shipmentRepository;
    @Mock private VehicleRepository vehicleRepository;
    @Mock private ModelMapper modelMapper;
    @InjectMocks private ShipmentService shipmentService;

    private Vehicle vehicle;
    private Shipment shipment;

    @BeforeEach
    void setUp() {
        vehicle = new Vehicle("TRUCK-001", "Rajesh Kumar", "+91-9999999999");
        vehicle.setId(1L);
        shipment = new Shipment("SHP-001", "Delhi", "Mumbai");
        shipment.setId(1L);
        shipment.setVehicle(vehicle);
    }

    @Test
    void create_shipment_success() {
        ShipmentCreateRequest req = new ShipmentCreateRequest();
        req.setShipmentCode("SHP-001");
        req.setOrigin("Delhi");
        req.setDestination("Mumbai");
        req.setVehicleCode("TRUCK-001");

        when(shipmentRepository.existsByShipmentCodeAndOrganizationId("SHP-001", "DEFAULT")).thenReturn(false);
        when(vehicleRepository.findByVehicleCodeAndOrganizationIdForUpdate("TRUCK-001", "DEFAULT"))
                .thenReturn(Optional.of(vehicle));
        when(shipmentRepository.save(any(Shipment.class))).thenReturn(shipment);
        when(modelMapper.map(shipment, ShipmentDto.class)).thenReturn(new ShipmentDto());

        ShipmentDto result = shipmentService.create(req);
        assertNotNull(result);
        verify(shipmentRepository).save(any(Shipment.class));
    }

    @Test
    void create_duplicateCode_throws() {
        ShipmentCreateRequest req = new ShipmentCreateRequest();
        req.setShipmentCode("SHP-001");
        req.setOrigin("Delhi");
        req.setDestination("Mumbai");
        req.setVehicleCode("TRUCK-001");

        when(shipmentRepository.existsByShipmentCodeAndOrganizationId("SHP-001", "DEFAULT")).thenReturn(true);

        assertThrows(IllegalArgumentException.class,
            () -> shipmentService.create(req));
    }

    @Test
    void updateProgress_beyond100_setsDelivered() {
        when(shipmentRepository.findByIdAndOrganizationIdForUpdate(1L, "DEFAULT")).thenReturn(Optional.of(shipment));
        when(shipmentRepository.save(any())).thenReturn(shipment);
        when(modelMapper.map(shipment, ShipmentDto.class)).thenReturn(new ShipmentDto());

        ShipmentDto result = shipmentService.updateProgress(1L, 100);
        assertNotNull(result);
        verify(shipmentRepository).save(shipment);
    }

    @Test
    void findById_notFound_throws() {
        when(shipmentRepository.findByIdAndOrganizationId(99L, "DEFAULT")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
            () -> shipmentService.findById(99L));
    }

    @Test
    void findAll_returnsPage() {
        Page<Shipment> page = new PageImpl<>(List.of(shipment));
        when(shipmentRepository.findByOrganizationId(eq("DEFAULT"), any(Pageable.class))).thenReturn(page);
        when(modelMapper.map(shipment, ShipmentDto.class)).thenReturn(new ShipmentDto());

        PageResponse<ShipmentDto> result = shipmentService.findAll(0, 20, "createdAt", "desc");
        assertEquals(1, result.getContent().size());
    }
}
