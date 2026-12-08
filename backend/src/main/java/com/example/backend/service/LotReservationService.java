package com.example.backend.service;

import com.example.backend.dto.CreateReservationRequest;
import com.example.backend.dto.LotReservationDto;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.LotReservation;
import com.example.backend.entity.ProgramLot;
import com.example.backend.entity.RealEstateProgram;
import com.example.backend.entity.enums.LotStatus;
import com.example.backend.entity.enums.ReservationStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.LotReservationRepository;
import com.example.backend.repository.ProgramLotRepository;
import com.example.backend.repository.RealEstateProgramRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LotReservationService {

    private final LotReservationRepository reservationRepository;
    private final ProgramLotRepository lotRepository;
    private final DossierRepository dossierRepository;
    private final RealEstateProgramRepository programRepository;

    public LotReservationService(
            LotReservationRepository reservationRepository,
            ProgramLotRepository lotRepository,
            DossierRepository dossierRepository,
            RealEstateProgramRepository programRepository) {
        this.reservationRepository = reservationRepository;
        this.lotRepository = lotRepository;
        this.dossierRepository = dossierRepository;
        this.programRepository = programRepository;
    }

    @Transactional
    public LotReservationDto reserveLot(Long lotId, CreateReservationRequest request) {
        return reserveLot(lotId, request, "AGENT");
    }

    /**
     * Réservation saisie par l'agence (AGENT) ou demandée par l'acheteur sur le portail (ONLINE).
     */
    @Transactional
    public LotReservationDto reserveLot(
            Long lotId, CreateReservationRequest request, String channel) {
        String orgId = TenantContext.getOrgId();

        ProgramLot lot =
                lotRepository
                        .findById(lotId)
                        .filter(l -> l.getOrgId().equals(orgId))
                        .orElseThrow(() -> new EntityNotFoundException("Lot not found"));

        releaseIfExpired(lot);
        if (lot.getStatus() != LotStatus.AVAILABLE) {
            throw conflict("Ce lot n'est pas disponible.");
        }

        Dossier dossier =
                dossierRepository
                        .findById(request.getDossierId())
                        .filter(d -> d.getOrgId().equals(orgId))
                        .orElseThrow(() -> new EntityNotFoundException("Dossier not found"));

        LotReservation reservation = new LotReservation();
        reservation.setOrgId(orgId);
        reservation.setLot(lot);
        reservation.setDossier(dossier);
        reservation.setStatus(ReservationStatus.PENDING);
        reservation.setChannel(channel);
        reservation.setDepositAmount(request.getDepositAmount());

        LocalDateTime now = LocalDateTime.now();
        reservation.setReservationDate(now);
        reservation.setExpiryDate(now.plusDays(7)); // Auto-expire in 7 days if not confirmed
        reservation.setCreatedAt(now);
        reservation.setUpdatedAt(now);

        LotReservation saved = reservationRepository.save(reservation);

        // Update lot status
        lot.setStatus(LotStatus.RESERVED);
        lotRepository.save(lot);

        // Update available lots in program
        RealEstateProgram program = lot.getProgram();
        program.setAvailableLots(program.getAvailableLots() - 1);
        programRepository.save(program);

        return mapToDto(saved);
    }

    @Transactional
    public LotReservationDto confirmReservation(Long lotId, Long reservationId) {
        String orgId = TenantContext.getOrgId();

        LotReservation reservation =
                reservationRepository
                        .findById(reservationId)
                        .filter(r -> r.getOrgId().equals(orgId))
                        .filter(r -> r.getLot().getId().equals(lotId))
                        .orElseThrow(() -> new EntityNotFoundException("Reservation not found"));
        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw conflict("Cette réservation n'est plus en attente.");
        }
        if (isExpired(reservation)) {
            throw conflict("Cette réservation a expiré : le lot peut être réservé à nouveau.");
        }
        reservation.setStatus(ReservationStatus.CONFIRMED);
        reservation.setUpdatedAt(LocalDateTime.now());

        ProgramLot lot = reservation.getLot();
        lot.setStatus(LotStatus.SOLD);
        lotRepository.save(lot);

        return mapToDto(reservationRepository.save(reservation));
    }

    /**
     * Annule une réservation en attente (acheteur qui renonce, erreur de saisie) : le lot redevient
     * disponible. Une vente confirmée ne s'annule pas ici (409).
     */
    @Transactional
    public LotReservationDto cancelReservation(Long lotId, Long reservationId) {
        String orgId = TenantContext.getOrgId();
        LotReservation reservation =
                reservationRepository
                        .findById(reservationId)
                        .filter(r -> r.getOrgId().equals(orgId))
                        .filter(r -> r.getLot().getId().equals(lotId))
                        .orElseThrow(() -> new EntityNotFoundException("Reservation not found"));
        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw conflict("Seule une réservation en attente peut être annulée.");
        }
        LocalDateTime now = LocalDateTime.now();
        reservation.setStatus(ReservationStatus.CANCELLED);
        reservation.setUpdatedAt(now);
        ProgramLot lot = reservation.getLot();
        if (lot.getStatus() == LotStatus.RESERVED) {
            lot.setStatus(LotStatus.AVAILABLE);
            lotRepository.save(lot);
            RealEstateProgram program = lot.getProgram();
            program.setAvailableLots(program.getAvailableLots() + 1);
            programRepository.save(program);
        }
        return mapToDto(reservationRepository.save(reservation));
    }

    @Transactional(readOnly = true)
    public List<LotReservationDto> getReservationsForLot(Long lotId) {
        String orgId = TenantContext.getOrgId();
        return reservationRepository.findByLotId(lotId).stream()
                .filter(r -> r.getOrgId().equals(orgId))
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    private LotReservationDto mapToDto(LotReservation entity) {
        LotReservationDto dto = new LotReservationDto();
        dto.setId(entity.getId());
        dto.setLotId(entity.getLot().getId());
        dto.setDossierId(entity.getDossier().getId());
        dto.setDossierName(entity.getDossier().getLeadName());
        dto.setChannel(entity.getChannel());
        dto.setStatus(entity.getStatus());
        dto.setDepositAmount(entity.getDepositAmount());
        dto.setReservationDate(entity.getReservationDate());
        dto.setExpiryDate(entity.getExpiryDate());
        dto.setContractUrl(entity.getContractUrl());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        return dto;
    }

    /** Disponible pour l'acheteur : libre, ou réservé seulement par des demandes expirées. */
    public boolean availableNow(ProgramLot lot) {
        if (lot.getStatus() == LotStatus.AVAILABLE) {
            return true;
        }
        if (lot.getStatus() != LotStatus.RESERVED) {
            return false;
        }
        List<LotReservation> pending =
                reservationRepository.findByLotId(lot.getId()).stream()
                        .filter(r -> r.getStatus() == ReservationStatus.PENDING)
                        .toList();
        return !pending.isEmpty() && pending.stream().allMatch(LotReservationService::isExpired);
    }

    public static boolean isExpired(LotReservation reservation) {
        return reservation.getExpiryDate() != null
                && reservation.getExpiryDate().isBefore(LocalDateTime.now());
    }

    /**
     * Une réservation en attente expire après 7 jours sans confirmation : à la réservation
     * suivante, elle est annulée et le lot redevient disponible (lot T4 ; rien ne le faisait, le
     * lot restait réservé pour toujours).
     */
    private void releaseIfExpired(ProgramLot lot) {
        if (lot.getStatus() != LotStatus.RESERVED) {
            return;
        }
        java.util.List<LotReservation> pending =
                reservationRepository.findByLotId(lot.getId()).stream()
                        .filter(r -> r.getStatus() == ReservationStatus.PENDING)
                        .toList();
        if (pending.isEmpty() || !pending.stream().allMatch(LotReservationService::isExpired)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (LotReservation r : pending) {
            r.setStatus(ReservationStatus.CANCELLED);
            r.setUpdatedAt(now);
            reservationRepository.save(r);
        }
        lot.setStatus(LotStatus.AVAILABLE);
        RealEstateProgram program = lot.getProgram();
        program.setAvailableLots(program.getAvailableLots() + 1);
        programRepository.save(program);
    }

    private static org.springframework.web.server.ResponseStatusException conflict(String message) {
        return new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT, message);
    }
}
