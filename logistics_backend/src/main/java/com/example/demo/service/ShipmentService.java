package com.example.demo.service;

import com.example.demo.dto.PageResponse;
import com.example.demo.dto.ShipmentDto;
import com.example.demo.dto.ShipmentCreateRequest;
import com.example.demo.entity.Shipment;
import com.example.demo.entity.Shipment.Status;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.ShipmentRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.exception.ResourceNotFoundException;
import jakarta.validation.Valid;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ShipmentService {

    private final ShipmentRepository shipmentRepository;
    private final VehicleRepository vehicleRepository;
    private final ModelMapper modelMapper;

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> findAll(int page, int size, String sort, String dir) {
        Sort sortObj = Sort.by(Sort.Order.by(sort != null ? sort : "createdAt"));
        if ("desc".equalsIgnoreCase(dir)) {
            sortObj = sortObj.descending();
        }
        Pageable pageable = PageRequest.of(page, size, sortObj);
        Page<Shipment> shipments = shipmentRepository.findAll(pageable);
        return mapPage(shipments);
    }

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> search(String keyword, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<Shipment> shipments = shipmentRepository.searchByKeyword(keyword, pageable);
        return mapPage(shipments);
    }

    @Transactional(readOnly = true)
    public ShipmentDto findById(Long id) {
        Shipment shipment = shipmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        return toDto(shipment);
    }

    @Transactional(readOnly = true)
    public PageResponse<ShipmentDto> findByStatus(String status, int page, int size) {
        Status s = Status.valueOf(status.toUpperCase());
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<Shipment> shipments = shipmentRepository.findByStatus(s, pageable);
        return mapPage(shipments);
    }

    @Transactional
    public ShipmentDto create(@Valid ShipmentCreateRequest request) {
        if (shipmentRepository.existsByShipmentCode(request.getShipmentCode())) {
            throw new IllegalArgumentException("Shipment code already exists: " + request.getShipmentCode());
        }
        Vehicle vehicle = vehicleRepository.findByVehicleCode(request.getVehicleCode())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle not found: " + request.getVehicleCode()));
        Shipment shipment = new Shipment(request.getShipmentCode(), request.getOrigin(), request.getDestination());
        shipment.setVehicle(vehicle);
        shipment.setStatus(Status.PENDING);
        shipment.setProgress(0);
        shipment = shipmentRepository.save(shipment);
        return toDto(shipment);
    }

    @Transactional
    public ShipmentDto updateProgress(Long id, Integer progress) {
        Shipment shipment = shipmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        if (progress < 0 || progress > 100) {
            throw new IllegalArgumentException("Progress must be between 0 and 100");
        }
        shipment.setProgress(progress);
        if (progress >= 100) {
            shipment.setStatus(Status.DELIVERED);
        } else if (progress > 0) {
            shipment.setStatus(Status.IN_TRANSIT);
        }
        shipment = shipmentRepository.save(shipment);
        return toDto(shipment);
    }

    @Transactional
    public ShipmentDto updateStatus(Long id, String status) {
        Shipment shipment = shipmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipment not found: " + id));
        shipment.setStatus(Status.valueOf(status.toUpperCase()));
        shipment = shipmentRepository.save(shipment);
        return toDto(shipment);
    }

    @Transactional
    public void delete(Long id) {
        if (!shipmentRepository.existsById(id)) {
            throw new ResourceNotFoundException("Shipment not found: " + id);
        }
        shipmentRepository.deleteById(id);
    }

    private ShipmentDto toDto(Shipment shipment) {
        ShipmentDto dto = modelMapper.map(shipment, ShipmentDto.class);
        if (shipment.getVehicle() != null) {
            dto.setVehicleCode(shipment.getVehicle().getVehicleCode());
            dto.setDriverName(shipment.getVehicle().getDriverName());
        }
        return dto;
    }

    private PageResponse<ShipmentDto> mapPage(Page<Shipment> page) {
        List<ShipmentDto> content = page.getContent().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
        return new PageResponse<>(content, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isLast());
    }
}
