package com.example.backend.accounting;

import com.example.backend.accounting.AccountingDtos.ConnectRequest;
import com.example.backend.accounting.AccountingDtos.ConnectionView;
import com.example.backend.accounting.AccountingDtos.MappingsInput;
import com.example.backend.accounting.AccountingDtos.MappingsView;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Logiciel comptable de l'agence (SF-25 § 8, lot 2.2) : seul l'administrateur relie, délie et fait
 * les correspondances ; le manager les lit. Le comptable ne relie pas le logiciel (§ 7).
 */
@RestController
@RequestMapping("/api/v1/integrations/accounting")
@RequiresFeature(Feature.ADDON_INTEGRATIONS)
@PreAuthorize("hasRole('ADMIN')")
public class AccountingConnectionController {

    private final AccountingConnectionService service;

    public AccountingConnectionController(AccountingConnectionService service) {
        this.service = service;
    }

    @GetMapping("/connection")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public ConnectionView get() {
        return service.get();
    }

    @PostMapping("/connection")
    public ConnectionView connect(@RequestBody ConnectRequest body) {
        return service.connect(body);
    }

    @DeleteMapping("/connection")
    public ConnectionView disconnect() {
        return service.disconnect();
    }

    @PostMapping("/connection/refresh-setup")
    public ConnectionView refreshSetup() {
        return service.refreshSetup();
    }

    @GetMapping("/mappings")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public MappingsView mappings() {
        return service.mappings();
    }

    @PutMapping("/mappings")
    public MappingsView saveMappings(@RequestBody MappingsInput body) {
        return service.saveMappings(body);
    }
}
