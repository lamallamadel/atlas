package com.example.backend.calls;

import com.example.backend.calls.CallLogService.CallRequest;
import com.example.backend.calls.CallLogService.CallView;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Appels notés sur un dossier (socle CRM : toujours actif). */
@RestController
public class CallLogController {

    private final CallLogService calls;

    public CallLogController(CallLogService calls) {
        this.calls = calls;
    }

    @GetMapping("/api/v1/dossiers/{id}/calls")
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    public List<CallView> list(@PathVariable Long id) {
        return calls.forDossier(id);
    }

    @PostMapping("/api/v1/dossiers/{id}/calls")
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public CallView log(@PathVariable Long id, @RequestBody CallRequest body) {
        return calls.log(id, body);
    }
}
