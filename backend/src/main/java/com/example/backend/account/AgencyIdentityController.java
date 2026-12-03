package com.example.backend.account;

import com.example.backend.account.AccountService.AgencyIdentityUpdate;
import com.example.backend.account.AccountService.AgencyIdentityView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Coordonnées de l'agence (Paramètres → Informations) : lues par tous les membres, modifiées par
 * l'administrateur et les managers ({@link AccountService} vérifie le rôle).
 */
@RestController
@RequestMapping("/api/v1/agency")
@Tag(name = "Agency identity", description = "Nom, coordonnées et logo de l'agence")
@PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
public class AgencyIdentityController {

    private final AccountService accounts;

    public AgencyIdentityController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/identity")
    @Operation(summary = "Nom, adresse, téléphone, e-mail, site et logo de l'agence")
    public AgencyIdentityView identity() {
        return accounts.agency();
    }

    @PutMapping("/identity")
    @Operation(summary = "Modifier les coordonnées de l'agence (administrateur, manager)")
    public AgencyIdentityView update(@RequestBody AgencyIdentityUpdate update) {
        return accounts.updateAgency(update);
    }

    @GetMapping("/identity/logo")
    @Operation(summary = "Logo de l'agence")
    public ResponseEntity<InputStreamResource> logo() {
        return AccountController.image(accounts.logo());
    }

    @PutMapping(value = "/identity/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Changer le logo (JPEG, PNG ou WebP, 5 Mo au plus)")
    public AgencyIdentityView updateLogo(@RequestParam("file") MultipartFile file) {
        return accounts.updateLogo(file);
    }

    @DeleteMapping("/identity/logo")
    @Operation(summary = "Retirer le logo")
    public AgencyIdentityView deleteLogo() {
        return accounts.deleteLogo();
    }

    @GetMapping("/members/summary")
    @Operation(summary = "Dossiers en cours et photo de chaque membre (administrateur, manager)")
    public java.util.List<AccountService.MemberSummary> members() {
        return accounts.members();
    }

    @GetMapping("/members/{userId}/photo")
    @Operation(summary = "Photo de profil d'un membre de l'agence")
    public ResponseEntity<InputStreamResource> memberPhoto(@PathVariable String userId) {
        return AccountController.image(accounts.photo(userId));
    }
}
