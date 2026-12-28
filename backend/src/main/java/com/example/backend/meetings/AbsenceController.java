package com.example.backend.meetings;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Absences des membres de l'agence (SF-32, UC-MTG1). */
@RestController
@RequestMapping("/api/v1/absences")
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
@RequiresFeature(Feature.MODULE_MEETING)
public class AbsenceController {

    private final AbsenceService absences;

    public AbsenceController(AbsenceService absences) {
        this.absences = absences;
    }

    @GetMapping
    public List<AbsenceService.AbsenceView> between(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return absences.between(from, to);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AbsenceService.AbsenceCreated create(@RequestBody AbsenceService.AbsenceRequest body) {
        return absences.create(body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long id) {
        absences.remove(id);
    }
}
