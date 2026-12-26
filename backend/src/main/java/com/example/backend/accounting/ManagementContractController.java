package com.example.backend.accounting;

import com.example.backend.accounting.ManagementContractService.ContractInput;
import com.example.backend.accounting.ManagementContractService.ContractView;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Contrats de gestion d'un compte de bailleur, tenus par les membres de l'agence. */
@RestController
@RequiresFeature(Feature.ADDON_INTEGRATIONS)
@PreAuthorize("hasAnyRole('ADMIN','PRO')")
public class ManagementContractController {

    private final ManagementContractService contracts;

    public ManagementContractController(ManagementContractService contracts) {
        this.contracts = contracts;
    }

    @GetMapping("/api/v1/accounts/{accountId}/management-contracts")
    public List<ContractView> forAccount(@PathVariable Long accountId) {
        return contracts.forAccount(accountId);
    }

    @PostMapping("/api/v1/accounts/{accountId}/management-contracts")
    @ResponseStatus(HttpStatus.CREATED)
    public ContractView create(@PathVariable Long accountId, @RequestBody ContractInput body) {
        return contracts.create(accountId, body);
    }

    @PutMapping("/api/v1/management-contracts/{id}")
    public ContractView update(@PathVariable Long id, @RequestBody ContractInput body) {
        return contracts.update(id, body);
    }
}
