package com.example.backend.neuf;

import com.example.backend.controller.PortalPublicController;
import com.example.backend.dto.PortalLeadRequest;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Programmes neufs publiés, sans compte : liste, page d'un programme, réservation d'un lot. */
@RestController
@RequestMapping("/api/v1/portal/programmes")
public class PortalProgramController {

    private final ProgramPublicService service;

    public PortalProgramController(ProgramPublicService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<ProgramPublicService.PublicProgram>> list() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(2)).cachePublic())
                .body(service.listPublished());
    }

    @GetMapping("/{id}")
    public ProgramPublicService.PublicProgram show(@PathVariable Long id) {
        return service.show(id);
    }

    @PostMapping("/{id}/lots/{lotId}/reservations")
    public ResponseEntity<ProgramPublicService.OnlineReservation> reserve(
            @PathVariable Long id,
            @PathVariable Long lotId,
            @RequestBody PortalLeadRequest visitor,
            HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        service.reserve(
                                id,
                                lotId,
                                visitor,
                                PortalPublicController.clientIp(http),
                                http.getHeader("User-Agent")));
    }
}
