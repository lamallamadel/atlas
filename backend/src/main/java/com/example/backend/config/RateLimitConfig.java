package com.example.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "rate-limit")
public class RateLimitConfig {

    /** Par membre et par minute. Ouvrir un dossier demande une trentaine de requêtes. */
    private Integer defaultRequestsPerMinute = 600;

    private Integer ipBasedRequestsPerMinute = 60;
    private Boolean enabled = true;
    private Boolean useRedis = true;

    /** Portail public (/api/v1/portal/**), par IP : toutes les requêtes. */
    private Integer portalRequestsPerMinute = 300;

    /** Formulaires publics (contact, signalement, visite, alerte, inscription), par IP. */
    private Integer portalFormsPerMinute = 5;

    private Integer portalFormsPerHour = 30;

    /** Réservation en ligne d'un lot neuf, par IP. */
    private Integer portalLotReservationsPerHour = 3;

    private Integer portalLotReservationsPerDay = 10;

    public Integer getPortalRequestsPerMinute() {
        return portalRequestsPerMinute;
    }

    public void setPortalRequestsPerMinute(Integer portalRequestsPerMinute) {
        this.portalRequestsPerMinute = portalRequestsPerMinute;
    }

    public Integer getPortalFormsPerMinute() {
        return portalFormsPerMinute;
    }

    public void setPortalFormsPerMinute(Integer portalFormsPerMinute) {
        this.portalFormsPerMinute = portalFormsPerMinute;
    }

    public Integer getPortalFormsPerHour() {
        return portalFormsPerHour;
    }

    public void setPortalFormsPerHour(Integer portalFormsPerHour) {
        this.portalFormsPerHour = portalFormsPerHour;
    }

    public Integer getPortalLotReservationsPerHour() {
        return portalLotReservationsPerHour;
    }

    public void setPortalLotReservationsPerHour(Integer portalLotReservationsPerHour) {
        this.portalLotReservationsPerHour = portalLotReservationsPerHour;
    }

    public Integer getPortalLotReservationsPerDay() {
        return portalLotReservationsPerDay;
    }

    public void setPortalLotReservationsPerDay(Integer portalLotReservationsPerDay) {
        this.portalLotReservationsPerDay = portalLotReservationsPerDay;
    }

    @Value("${spring.data.redis.host:localhost}")
    private String redisHost;

    @Value("${spring.data.redis.port:6379}")
    private int redisPort;

    @Value("${spring.data.redis.password:}")
    private String redisPassword;

    public Integer getDefaultRequestsPerMinute() {
        return defaultRequestsPerMinute;
    }

    public void setDefaultRequestsPerMinute(Integer defaultRequestsPerMinute) {
        this.defaultRequestsPerMinute = defaultRequestsPerMinute;
    }

    public Integer getIpBasedRequestsPerMinute() {
        return ipBasedRequestsPerMinute;
    }

    public void setIpBasedRequestsPerMinute(Integer ipBasedRequestsPerMinute) {
        this.ipBasedRequestsPerMinute = ipBasedRequestsPerMinute;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Boolean getUseRedis() {
        return useRedis;
    }

    public void setUseRedis(Boolean useRedis) {
        this.useRedis = useRedis;
    }

    public String getRedisHost() {
        return redisHost;
    }

    public int getRedisPort() {
        return redisPort;
    }

    public String getRedisPassword() {
        return redisPassword;
    }
}
