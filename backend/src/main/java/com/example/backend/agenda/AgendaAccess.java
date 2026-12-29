package com.example.backend.agenda;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Qui voit et modifie l'agenda de qui. Un agent : le sien. Un manager : agents et managers. Un
 * administrateur : tous. Les autres créneaux se lisent « Occupé ».
 */
@Component
public class AgendaAccess {

    private record Members(Map<String, TeamMemberResponse> byId, boolean authoritative) {}

    private final Cache<String, Members> members =
            Caffeine.newBuilder()
                    .maximumSize(1_000)
                    .expireAfterWrite(Duration.ofMinutes(5))
                    .build();

    private final TeamDirectoryService directory;

    /** Démonstration sans annuaire : un membre sans rôle connu est lu comme un agent. */
    private final boolean demo;

    public AgendaAccess(
            TeamDirectoryService directory,
            @Value("${atlas.security.mock-auth-enabled:false}") boolean demo) {
        this.directory = directory;
        this.demo = demo;
    }

    /** À qui est ce rendez-vous : l'agent choisi, sinon celui du dossier, sinon son auteur. */
    public static String ownerOf(AppointmentEntity a) {
        Dossier d = a.getDossier();
        return ownerOf(a.getAssignedTo(), d == null ? null : d.getAssignedTo(), a.getCreatedBy());
    }

    public static String ownerOf(String assignedTo, String dossierAgent, String createdBy) {
        for (String id : new String[] {assignedTo, dossierAgent, createdBy}) {
            if (id != null && !id.isBlank()) {
                return id;
            }
        }
        return null;
    }

    /** Lire en entier, modifier et annuler suivent la même règle. */
    public boolean canManage(String owner) {
        AgencyRole role = AccessPolicy.currentRole();
        if (role == AgencyRole.ADMIN) {
            return true;
        }
        if (role != AgencyRole.MANAGER && role != AgencyRole.AGENT) {
            return false;
        }
        if (owner == null || CurrentUser.id().filter(owner::equals).isPresent()) {
            return true;
        }
        return role == AgencyRole.MANAGER && isBelowAdmin(owner);
    }

    public void requireManage(String owner) {
        if (!canManage(owner)) {
            throw AgendaRules.refused(
                    HttpStatus.FORBIDDEN,
                    AccessPolicy.currentRole() == AgencyRole.MANAGER
                            ? "AGENDA_NOT_YOURS: seul l'administrateur modifie ce rendez-vous."
                            : "AGENDA_NOT_YOURS: ce rendez-vous est dans l'agenda d'un collègue."
                                    + " Demandez-lui, ou à un manager, de le modifier.");
        }
    }

    /** Planifier pour quelqu'un d'autre : la direction seulement, et jamais pour le comptable. */
    public void requirePlanFor(String member) {
        if (CurrentUser.id().filter(member::equals).isPresent()) {
            return;
        }
        if (!canManage(member)) {
            throw AgendaRules.refused(
                    HttpStatus.FORBIDDEN,
                    "AGENDA_NOT_YOURS: vous ne pouvez pas planifier dans l'agenda de ce membre.");
        }
        if (!isActiveMember(member)) {
            throw AgendaRules.refused(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_MEMBER_UNKNOWN: ce membre ne peut pas recevoir de rendez-vous,"
                            + " choisissez-en un autre.");
        }
    }

    /**
     * Membres dont l'agenda se lit en entier ; vide : tous (administrateur). Sert à filtrer une
     * liste en base.
     */
    public Optional<Set<String>> readable(java.util.Collection<String> owners) {
        if (AccessPolicy.currentRole() == AgencyRole.ADMIN) {
            return Optional.empty();
        }
        return Optional.of(owners.stream().filter(this::canManage).collect(Collectors.toSet()));
    }

    /** Nom du membre, ou {@code null} s'il est inconnu. */
    public String nameOf(String member) {
        TeamMemberResponse m = member == null ? null : team().byId().get(member);
        return m == null ? null : m.name();
    }

    /** Membres actifs qui ont un agenda : ni compte désactivé, ni comptable. */
    public java.util.List<String> activeMembers() {
        return team().byId().values().stream()
                .filter(AgendaAccess::hasAgenda)
                .map(TeamMemberResponse::userId)
                .sorted()
                .toList();
    }

    /** Peut être invité ou recevoir un rendez-vous ; annuaire muet : on ne bloque personne. */
    public boolean isActiveMember(String member) {
        Members team = team();
        TeamMemberResponse m = team.byId().get(member);
        return m == null ? !team.authoritative() : hasAgenda(m);
    }

    /** Parti de l'agence : inconnu d'un annuaire qui répond, ou compte désactivé. */
    public boolean hasLeft(String member) {
        Members team = team();
        TeamMemberResponse m = team.byId().get(member);
        return m == null ? team.authoritative() : !m.enabled();
    }

    private static boolean hasAgenda(TeamMemberResponse m) {
        return m.enabled() && !AgencyRole.ACCOUNTANT.name().equals(m.role());
    }

    private boolean isBelowAdmin(String member) {
        TeamMemberResponse m = team().byId().get(member);
        AgencyRole role = m == null ? null : AgencyRole.parse(m.role());
        // Rôle inconnu (annuaire muet) : on ne montre rien plutôt que l'agenda de l'administrateur.
        return role == null ? demo : role != AgencyRole.ADMIN;
    }

    private Members team() {
        String org = TenantContext.getOrgId();
        if (org == null) {
            return new Members(Map.of(), false);
        }
        Members known = members.getIfPresent(org);
        if (known != null) {
            return known;
        }
        TeamDirectoryService.Team t = directory.team(org, true);
        Map<String, TeamMemberResponse> byId = new HashMap<>();
        List<TeamMemberResponse> list = t == null ? List.of() : t.members();
        list.forEach(m -> byId.put(m.userId(), m));
        Members read = new Members(byId, t != null && t.authoritative());
        // Un annuaire muet est relu à la demande suivante.
        if (read.authoritative()) {
            members.put(org, read);
        }
        return read;
    }
}
