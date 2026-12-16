package com.example.backend.neuf;

import com.example.backend.branding.AgencyBrandService;
import com.example.backend.branding.PublicAgency;
import com.example.backend.dto.CreateReservationRequest;
import com.example.backend.dto.LotReservationDto;
import com.example.backend.dto.PortalLeadRequest;
import com.example.backend.entity.LotReservation;
import com.example.backend.entity.ProgramLot;
import com.example.backend.entity.RealEstateProgram;
import com.example.backend.entity.enums.LotStatus;
import com.example.backend.entity.enums.ProgramStatus;
import com.example.backend.entity.enums.ReservationStatus;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.mandate.OrgScope;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.repository.LotReservationRepository;
import com.example.backend.repository.ProgramLotRepository;
import com.example.backend.repository.RealEstateProgramRepository;
import com.example.backend.service.LotReservationService;
import com.example.backend.service.PublicLeadService;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Programmes neufs côté acheteur : liste et page publique des programmes publiés, réservation en
 * ligne d'un lot ; et, côté agence, les statistiques d'un programme. Les lectures publiques passent
 * par l'identifiant explicite de l'agence du programme (pas de filtre d'agence sur le portail).
 */
@Service
public class ProgramPublicService {

    public record PublicLot(
            Long id,
            String lotNumber,
            String type,
            BigDecimal surface,
            Integer floorNumber,
            Integer bedrooms,
            BigDecimal price,
            String status,
            String virtualTourUrl,
            String planImageUrl) {}

    public record PublicProgram(
            Long id,
            String name,
            String description,
            String location,
            String city,
            LocalDate deliveryDate,
            BigDecimal minPrice,
            String currency,
            int availableLots,
            int totalLots,
            String virtualTourUrl,
            PublicAgency agency,
            List<PublicLot> lots) {}

    public record OnlineReservation(
            Long reservationId, String programName, String lotNumber, LocalDateTime expiryDate) {}

    public record ProgramStats(
            long views,
            long onlineReservations,
            long agencyReservations,
            long pendingReservations,
            long confirmedSales,
            long cancelledReservations,
            long lotsSold,
            long lotsAvailable,
            long lotsTotal,
            BigDecimal salesAmount) {}

    private final RealEstateProgramRepository programs;
    private final ProgramLotRepository lots;
    private final LotReservationRepository reservations;
    private final LotReservationService reservationService;
    private final PublicLeadService leads;
    private final AgencyBrandService brands;
    private final OrgScope orgScope;
    private final ApplicationEventPublisher events;

    private final SuspendedOrganizations suspended;

    public ProgramPublicService(
            RealEstateProgramRepository programs,
            ProgramLotRepository lots,
            LotReservationRepository reservations,
            LotReservationService reservationService,
            PublicLeadService leads,
            AgencyBrandService brands,
            OrgScope orgScope,
            ApplicationEventPublisher events,
            SuspendedOrganizations suspended) {
        this.suspended = suspended;
        this.programs = programs;
        this.lots = lots;
        this.reservations = reservations;
        this.reservationService = reservationService;
        this.leads = leads;
        this.brands = brands;
        this.orgScope = orgScope;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<PublicProgram> listPublished() {
        java.util.Set<String> hidden = suspended.orgIds();
        return programs.findAll().stream()
                .filter(p -> p.getStatus() == ProgramStatus.ACTIVE)
                .filter(p -> !hidden.contains(p.getOrgId()))
                .sorted(Comparator.comparing(RealEstateProgram::getId).reversed())
                .map(p -> view(p, false))
                .toList();
    }

    /** Page publique ; chaque consultation est comptée. */
    @Transactional
    public PublicProgram show(Long id) {
        RealEstateProgram p = published(id);
        p.setViewCount((p.getViewCount() == null ? 0L : p.getViewCount()) + 1);
        programs.save(p);
        return view(p, true);
    }

    /**
     * L'acheteur réserve un lot disponible : lead « Achat » dans l'agence du programme (contact et
     * consentement vérifiés), réservation en attente 7 jours (canal ONLINE), alerte à l'agence.
     */
    @Transactional
    public OnlineReservation reserve(
            Long programId, Long lotId, PortalLeadRequest visitor, String ip, String userAgent) {
        RealEstateProgram p = published(programId);
        ProgramLot lot =
                lots.findById(lotId)
                        .filter(l -> l.getProgram().getId().equals(p.getId()))
                        .filter(l -> l.getOrgId().equals(p.getOrgId()))
                        .orElseThrow(() -> notFound("LOT_NOT_FOUND: ce lot n'existe pas."));
        if (!reservationService.availableNow(lot)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "LOT_TAKEN: ce lot vient d'être réservé.");
        }
        String note = "Lot " + lot.getLotNumber() + " — " + p.getName();
        Long dossierId = leads.createProgramLead(visitor, p.getOrgId(), note, ip, userAgent);
        CreateReservationRequest req = new CreateReservationRequest();
        req.setDossierId(dossierId);
        LotReservationDto r =
                orgScope.as(
                        p.getOrgId(),
                        () -> reservationService.reserveLot(lot.getId(), req, "ONLINE"));
        events.publishEvent(
                AgencyAlert.of(
                        p.getOrgId(),
                        "Lot " + lot.getLotNumber() + " réservé en ligne",
                        visitor.getName().trim()
                                + " a réservé le lot "
                                + lot.getLotNumber()
                                + " de « "
                                + p.getName()
                                + " ». Confirmez la vente sous 7 jours.",
                        "/pro/programmes/" + p.getId()));
        return new OnlineReservation(r.getId(), p.getName(), lot.getLotNumber(), r.getExpiryDate());
    }

    /** Statistiques d'un programme de l'agence courante. */
    @Transactional(readOnly = true)
    public ProgramStats stats(Long programId) {
        String orgId = TenantContext.getOrgId();
        RealEstateProgram p =
                programs.findById(programId)
                        .filter(x -> x.getOrgId().equals(orgId))
                        .orElseThrow(() -> notFound("Program not found"));
        List<ProgramLot> all = lots.findByProgramId(p.getId());
        List<LotReservation> rs =
                all.stream().flatMap(l -> reservations.findByLotId(l.getId()).stream()).toList();
        long online = rs.stream().filter(r -> "ONLINE".equals(r.getChannel())).count();
        long pending =
                rs.stream()
                        .filter(r -> r.getStatus() == ReservationStatus.PENDING)
                        .filter(r -> !LotReservationService.isExpired(r))
                        .count();
        long confirmed =
                rs.stream().filter(r -> r.getStatus() == ReservationStatus.CONFIRMED).count();
        long cancelled =
                rs.stream()
                        .filter(
                                r ->
                                        r.getStatus() == ReservationStatus.CANCELLED
                                                || (r.getStatus() == ReservationStatus.PENDING
                                                        && LotReservationService.isExpired(r)))
                        .count();
        List<ProgramLot> sold = all.stream().filter(l -> l.getStatus() == LotStatus.SOLD).toList();
        BigDecimal amount =
                sold.stream()
                        .map(ProgramLot::getPrice)
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ProgramStats(
                p.getViewCount() == null ? 0 : p.getViewCount(),
                online,
                rs.size() - online,
                pending,
                confirmed,
                cancelled,
                sold.size(),
                all.stream().filter(reservationService::availableNow).count(),
                all.size(),
                amount);
    }

    private RealEstateProgram published(Long id) {
        return programs.findById(id)
                .filter(p -> p.getStatus() == ProgramStatus.ACTIVE)
                .filter(p -> !suspended.isSuspended(p.getOrgId()))
                .orElseThrow(() -> notFound("PROGRAM_NOT_FOUND: ce programme n'est pas en ligne."));
    }

    private PublicProgram view(RealEstateProgram p, boolean withLots) {
        List<ProgramLot> list = lots.findByProgramId(p.getId());
        List<PublicLot> pub =
                withLots
                        ? list.stream()
                                .sorted(Comparator.comparing(ProgramLot::getLotNumber))
                                .map(
                                        l ->
                                                new PublicLot(
                                                        l.getId(),
                                                        l.getLotNumber(),
                                                        l.getType() == null
                                                                ? null
                                                                : l.getType().name(),
                                                        l.getSurface(),
                                                        l.getFloorNumber(),
                                                        l.getBedrooms(),
                                                        l.getPrice(),
                                                        reservationService.availableNow(l)
                                                                ? "AVAILABLE"
                                                                : l.getStatus().name(),
                                                        l.getVirtualTourUrl(),
                                                        l.getPlanImageUrl()))
                                .toList()
                        : List.of();
        int available = (int) list.stream().filter(reservationService::availableNow).count();
        return new PublicProgram(
                p.getId(),
                p.getName(),
                p.getDescription(),
                p.getLocation(),
                p.getCity(),
                p.getDeliveryDate(),
                p.getMinPrice(),
                p.getCurrency(),
                available,
                list.size(),
                p.getVirtualTourUrl(),
                brands.brand(p.getOrgId()).map(PublicAgency::from).orElse(null),
                pub);
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
