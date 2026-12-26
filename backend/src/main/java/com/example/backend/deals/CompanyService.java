package com.example.backend.deals;

import com.example.backend.deals.PeopleService.ContactView;
import com.example.backend.deals.PeopleService.PageView;
import com.example.backend.people.ContactRepository;
import com.example.backend.people.SocieteEntity;
import com.example.backend.people.SocieteRepository;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Sociétés auxquelles les contacts de l'agence sont reliés (ADR 0015). */
@Service
public class CompanyService {

    public record CompanyRequest(
            @NotBlank @Size(max = 255) String name,
            @Size(max = 30) String ice,
            @Size(max = 40) String rcNumber) {}

    public record CompanyView(Long id, String name, String ice, String rcNumber) {
        static CompanyView of(SocieteEntity s) {
            return new CompanyView(s.getId(), s.getName(), s.getIce(), s.getRcNumber());
        }
    }

    public record CompanySheet(CompanyView company, List<ContactView> contacts) {}

    private final SocieteRepository companies;
    private final ContactRepository contacts;

    public CompanyService(SocieteRepository companies, ContactRepository contacts) {
        this.companies = companies;
        this.contacts = contacts;
    }

    @Transactional(readOnly = true)
    public PageView<CompanyView> list(String q, int page, int size) {
        Page<SocieteEntity> found =
                companies.search(
                        PeopleService.org(),
                        PeopleService.like(q),
                        PeopleService.page(page, size).withSort(Sort.unsorted()));
        return PeopleService.view(found, found.map(CompanyView::of).getContent());
    }

    @Transactional(readOnly = true)
    public CompanySheet get(Long id) {
        return new CompanySheet(
                CompanyView.of(require(id)),
                contacts
                        .findByOrgIdAndSocieteIdAndArchivedAtIsNullOrderByDisplayName(
                                PeopleService.org(), id)
                        .stream()
                        .filter(PeopleService::seen)
                        .map(ContactView::of)
                        .toList());
    }

    @Transactional
    public CompanyView create(CompanyRequest request) {
        SocieteEntity s = new SocieteEntity();
        s.setOrgId(PeopleService.org());
        return save(s, request);
    }

    @Transactional
    public CompanyView update(Long id, CompanyRequest request) {
        return save(require(id), request);
    }

    private SocieteEntity require(Long id) {
        return companies
                .findById(id)
                .filter(s -> PeopleService.org().equals(s.getOrgId()))
                .orElseThrow(() -> new EntityNotFoundException("Société introuvable"));
    }

    private CompanyView save(SocieteEntity s, CompanyRequest request) {
        String ice = request.ice() == null ? "" : request.ice().replaceAll("\\s", "");
        if (!ice.isEmpty() && !ice.matches("\\d{15}")) {
            throw new IllegalArgumentException("L'ICE compte 15 chiffres.");
        }
        if (!ice.isEmpty()) {
            companies
                    .findFirstByOrgIdAndIce(PeopleService.org(), ice)
                    .filter(other -> !other.getId().equals(s.getId()))
                    .ifPresent(
                            other -> {
                                throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "Cet ICE est déjà celui de « " + other.getName() + " ».");
                            });
        }
        s.setName(request.name().strip());
        s.setIce(ice.isEmpty() ? null : ice);
        s.setRcNumber(
                request.rcNumber() == null ? null : PeopleService.blankToNull(request.rcNumber()));
        return CompanyView.of(companies.saveAndFlush(s));
    }
}
