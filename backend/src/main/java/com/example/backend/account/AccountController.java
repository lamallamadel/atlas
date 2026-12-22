package com.example.backend.account;

import com.example.backend.account.AccountService.AccountView;
import com.example.backend.account.AccountService.ImageContent;
import com.example.backend.account.AccountService.ProfileUpdate;
import com.example.backend.util.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Compte de l'utilisateur connecté (Paramètres → Profil) : identité Keycloak en lecture, profil
 * professionnel (téléphone, présentation, photo) modifiable.
 */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Account", description = "Compte de l'utilisateur connecté")
@PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN','ACCOUNTANT')")
public class AccountController {

    private final AccountService accounts;

    public AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    @Operation(summary = "Compte de l'utilisateur connecté et son agence")
    public AccountView me() {
        return accounts.me();
    }

    @PutMapping
    @Operation(summary = "Modifier son téléphone professionnel et sa présentation")
    public AccountView update(@RequestBody ProfileUpdate update) {
        return accounts.updateProfile(update);
    }

    @GetMapping("/photo")
    @Operation(summary = "Sa photo de profil")
    public ResponseEntity<InputStreamResource> photo() {
        return image(accounts.photo(CurrentUser.id().orElse(null)));
    }

    @PutMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Changer sa photo de profil (JPEG, PNG ou WebP, 5 Mo au plus)")
    public AccountView updatePhoto(@RequestParam("file") MultipartFile file) {
        return accounts.updatePhoto(file);
    }

    @DeleteMapping("/photo")
    @Operation(summary = "Retirer sa photo de profil")
    public AccountView deletePhoto() {
        return accounts.deletePhoto();
    }

    static ResponseEntity<InputStreamResource> image(ImageContent content) {
        MediaType type =
                content.contentType() != null
                        ? MediaType.parseMediaType(content.contentType())
                        : MediaType.APPLICATION_OCTET_STREAM;
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(content.stream()));
    }
}
