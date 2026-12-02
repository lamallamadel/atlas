package com.example.backend.visits;

import com.example.backend.controller.PortalPublicController;
import com.example.backend.visits.VisitBookingService.Availability;
import com.example.backend.visits.VisitBookingService.BookingRequest;
import com.example.backend.visits.VisitBookingService.BookingView;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Réservation de visites en ligne, côté visiteur (public, comme le reste de {@code
 * /api/v1/portal}). Le jeton de la réservation, envoyé dans la confirmation, sert de lien de
 * gestion.
 */
@RestController
@RequestMapping("/api/v1/portal")
public class VisitBookingController {

    private final VisitBookingService visits;

    public VisitBookingController(VisitBookingService visits) {
        this.visits = visits;
    }

    @GetMapping("/annonces/{id}/visit-slots")
    public Availability slots(@PathVariable Long id) {
        return visits.availability(id);
    }

    @PostMapping("/annonces/{id}/visits")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingView book(
            @PathVariable Long id, @RequestBody BookingRequest body, HttpServletRequest http) {
        return visits.book(
                id, body, PortalPublicController.clientIp(http), http.getHeader("User-Agent"));
    }

    @GetMapping("/visits/{token}")
    public BookingView get(@PathVariable String token) {
        return visits.get(token);
    }

    @DeleteMapping("/visits/{token}")
    public BookingView cancel(@PathVariable String token) {
        return visits.cancel(token);
    }
}
