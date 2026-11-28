package com.example.backend.portal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Carte des prix affichés au m² (public, comme le reste du portail). */
@RestController
@RequestMapping("/api/v1/portal/prices")
public class PortalPricesController {

    private final PriceMapService prices;

    public PortalPricesController(PriceMapService prices) {
        this.prices = prices;
    }

    @GetMapping
    public PriceMapService.PriceMap prices(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String category) {
        return prices.map(city, category);
    }
}
