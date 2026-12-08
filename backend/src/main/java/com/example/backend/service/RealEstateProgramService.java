package com.example.backend.service;

import com.example.backend.dto.CreateProgramRequest;
import com.example.backend.dto.RealEstateProgramDto;
import com.example.backend.entity.RealEstateProgram;
import com.example.backend.entity.enums.ProgramStatus;
import com.example.backend.repository.RealEstateProgramRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RealEstateProgramService {

    private final RealEstateProgramRepository repository;

    public RealEstateProgramService(RealEstateProgramRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public RealEstateProgramDto create(CreateProgramRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID is required");
        }

        RealEstateProgram program = new RealEstateProgram();
        program.setOrgId(orgId);
        program.setName(request.getName());
        program.setDescription(request.getDescription());
        program.setLocation(request.getLocation());
        program.setCity(request.getCity());
        program.setDeliveryDate(request.getDeliveryDate());
        program.setStatus(ProgramStatus.DRAFT);

        LocalDateTime now = LocalDateTime.now();
        program.setCreatedAt(now);
        program.setUpdatedAt(now);

        return mapToDto(repository.save(program));
    }

    @Transactional(readOnly = true)
    public List<RealEstateProgramDto> listAll() {
        String orgId = TenantContext.getOrgId();
        return repository.findByOrgId(orgId).stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public RealEstateProgramDto getById(Long id) {
        String orgId = TenantContext.getOrgId();
        RealEstateProgram program =
                repository
                        .findById(id)
                        .filter(p -> p.getOrgId().equals(orgId))
                        .orElseThrow(() -> new EntityNotFoundException("Program not found"));
        return mapToDto(program);
    }

    /** Modification partielle : seuls les champs présents changent ; visite 3D vérifiée. */
    @Transactional
    public RealEstateProgramDto update(Long id, java.util.Map<String, Object> changes) {
        RealEstateProgram program = own(id);
        if (changes.containsKey("name")) {
            String name = str(changes.get("name"));
            if (name == null) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST,
                        "NAME_REQUIRED: le nom du programme est obligatoire.");
            }
            program.setName(name);
        }
        if (changes.containsKey("description"))
            program.setDescription(str(changes.get("description")));
        if (changes.containsKey("location")) program.setLocation(str(changes.get("location")));
        if (changes.containsKey("city")) program.setCity(str(changes.get("city")));
        if (changes.containsKey("deliveryDate")) {
            String d = str(changes.get("deliveryDate"));
            program.setDeliveryDate(d == null ? null : java.time.LocalDate.parse(d));
        }
        if (changes.containsKey("virtualTourUrl")) {
            program.setVirtualTourUrl(
                    com.example.backend.neuf.VirtualTours.check(
                            str(changes.get("virtualTourUrl"))));
        }
        program.setUpdatedAt(LocalDateTime.now());
        return mapToDto(repository.save(program));
    }

    /** Publié (ACTIVE) : visible sur le portail et réservable en ligne ; sinon brouillon. */
    @Transactional
    public RealEstateProgramDto setPublished(Long id, boolean published) {
        RealEstateProgram program = own(id);
        program.setStatus(published ? ProgramStatus.ACTIVE : ProgramStatus.DRAFT);
        program.setUpdatedAt(LocalDateTime.now());
        return mapToDto(repository.save(program));
    }

    private RealEstateProgram own(Long id) {
        String orgId = TenantContext.getOrgId();
        return repository
                .findById(id)
                .filter(p -> p.getOrgId().equals(orgId))
                .orElseThrow(() -> new EntityNotFoundException("Program not found"));
    }

    private static String str(Object v) {
        if (v == null) return null;
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private RealEstateProgramDto mapToDto(RealEstateProgram entity) {
        RealEstateProgramDto dto = new RealEstateProgramDto();
        dto.setId(entity.getId());
        dto.setName(entity.getName());
        dto.setDescription(entity.getDescription());
        dto.setLocation(entity.getLocation());
        dto.setCity(entity.getCity());
        dto.setStatus(entity.getStatus());
        dto.setDeliveryDate(entity.getDeliveryDate());
        dto.setTotalLots(entity.getTotalLots());
        dto.setAvailableLots(entity.getAvailableLots());
        dto.setMinPrice(entity.getMinPrice());
        dto.setCurrency(entity.getCurrency());
        dto.setBrochureUrl(entity.getBrochureUrl());
        dto.setVirtualTourUrl(entity.getVirtualTourUrl());
        dto.setViewCount(entity.getViewCount());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        return dto;
    }
}
