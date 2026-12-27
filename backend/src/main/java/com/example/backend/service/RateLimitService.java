package com.example.backend.service;

import com.example.backend.config.RateLimitConfig;
import com.example.backend.dto.RateLimitStatsDto;
import com.example.backend.dto.RateLimitTierDto;
import com.example.backend.entity.RateLimitTier;
import com.example.backend.repository.RateLimitTierRepository;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.Refill;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RateLimitService {

    private static final Logger logger = LoggerFactory.getLogger(RateLimitService.class);
    private static final String BUCKET_KEY_PREFIX_ORG = "rate-limit:org:";
    private static final String BUCKET_KEY_PREFIX_IP = "rate-limit:ip:";

    private final RateLimitTierRepository rateLimitTierRepository;
    private final RateLimitConfig rateLimitConfig;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /**
     * Compteurs par IP du portail public : bornés en nombre et oubliés après un jour sans requête,
     * pour qu'un balayage d'adresses ne fasse pas grossir la mémoire sans fin.
     */
    private final Cache<String, Bucket> portalBuckets =
            Caffeine.newBuilder()
                    .maximumSize(200_000)
                    .expireAfterAccess(Duration.ofDays(1))
                    .build();

    private final Counter rateLimitHitsCounter;
    private final Counter rateLimitRejectionsCounter;
    private final Counter rateLimitOrgHitsCounter;
    private final Counter rateLimitOrgRejectionsCounter;
    private final Counter rateLimitIpHitsCounter;
    private final Counter rateLimitIpRejectionsCounter;
    private final Timer rateLimitCheckTimer;

    public RateLimitService(
            RateLimitTierRepository rateLimitTierRepository,
            RateLimitConfig rateLimitConfig,
            MeterRegistry meterRegistry) {
        this.rateLimitTierRepository = rateLimitTierRepository;
        this.rateLimitConfig = rateLimitConfig;

        this.rateLimitHitsCounter =
                Counter.builder("rate_limit.hits")
                        .description("Total number of requests that hit the rate limiter")
                        .register(meterRegistry);
        this.rateLimitRejectionsCounter =
                Counter.builder("rate_limit.rejections")
                        .description("Total number of requests rejected due to rate limiting")
                        .register(meterRegistry);
        this.rateLimitOrgHitsCounter =
                Counter.builder("rate_limit.org.hits")
                        .description("Total number of org-based requests that hit the rate limiter")
                        .register(meterRegistry);
        this.rateLimitOrgRejectionsCounter =
                Counter.builder("rate_limit.org.rejections")
                        .description(
                                "Total number of org-based requests rejected due to rate limiting")
                        .register(meterRegistry);
        this.rateLimitIpHitsCounter =
                Counter.builder("rate_limit.ip.hits")
                        .description("Total number of IP-based requests that hit the rate limiter")
                        .register(meterRegistry);
        this.rateLimitIpRejectionsCounter =
                Counter.builder("rate_limit.ip.rejections")
                        .description(
                                "Total number of IP-based requests rejected due to rate limiting")
                        .register(meterRegistry);
        this.rateLimitCheckTimer =
                Timer.builder("rate_limit.check.duration")
                        .description("Time taken to perform rate limit checks")
                        .register(meterRegistry);

        logger.info(
                "RateLimitService initialized with in-memory buckets (Redis support available for"
                        + " future enhancement)");
    }

    /**
     * Compte une requête d'un membre. Chaque personne a son propre compteur, au plafond de son
     * agence : un collègue très actif, ou une page lourde, ne bloque pas les autres.
     */
    public boolean tryConsumeForMember(String orgId, String userId) {
        return rateLimitCheckTimer.record(
                () -> {
                    rateLimitHitsCounter.increment();
                    rateLimitOrgHitsCounter.increment();

                    String key = BUCKET_KEY_PREFIX_ORG + orgId + ":" + userId;
                    boolean consumed =
                            tryConsumeBucket(key, () -> createOrgBucketConfiguration(orgId));

                    if (!consumed) {
                        rateLimitRejectionsCounter.increment();
                        rateLimitOrgRejectionsCounter.increment();
                        logger.warn("Rate limit exceeded for orgId: {}", orgId);
                    }

                    return consumed;
                });
    }

    public boolean tryConsumeForIp(String ipAddress) {
        return rateLimitCheckTimer.record(
                () -> {
                    rateLimitHitsCounter.increment();
                    rateLimitIpHitsCounter.increment();

                    String key = BUCKET_KEY_PREFIX_IP + ipAddress;
                    boolean consumed = tryConsumeBucket(key, this::createIpBucketConfiguration);

                    if (!consumed) {
                        rateLimitRejectionsCounter.increment();
                        rateLimitIpRejectionsCounter.increment();
                        logger.warn("Rate limit exceeded for IP: {}", ipAddress);
                    }

                    return consumed;
                });
    }

    /**
     * Limite par IP pour le portail public. {@code scope} sépare les compteurs (lecture,
     * formulaires, réservation de lot) ; une limite à 0 n'est pas appliquée.
     */
    public boolean tryConsumeForPortal(
            String scope, String ipAddress, int perMinute, int perHour, int perDay) {
        rateLimitHitsCounter.increment();
        rateLimitIpHitsCounter.increment();
        String key = "rate-limit:portal:" + scope + ":" + ipAddress;
        Bucket bucket =
                portalBuckets.get(
                        key,
                        k -> {
                            var builder = Bucket.builder();
                            if (perMinute > 0) {
                                builder.addLimit(
                                        Bandwidth.classic(
                                                perMinute,
                                                Refill.intervally(
                                                        perMinute, Duration.ofMinutes(1))));
                            }
                            if (perHour > 0) {
                                builder.addLimit(
                                        Bandwidth.classic(
                                                perHour,
                                                Refill.intervally(perHour, Duration.ofHours(1))));
                            }
                            if (perDay > 0) {
                                builder.addLimit(
                                        Bandwidth.classic(
                                                perDay,
                                                Refill.intervally(perDay, Duration.ofDays(1))));
                            }
                            if (perMinute <= 0 && perHour <= 0 && perDay <= 0) {
                                builder.addLimit(
                                        Bandwidth.classic(
                                                Long.MAX_VALUE / 2,
                                                Refill.intervally(
                                                        Long.MAX_VALUE / 2,
                                                        Duration.ofMinutes(1))));
                            }
                            return builder.build();
                        });
        boolean consumed = bucket.tryConsume(1);
        if (!consumed) {
            rateLimitRejectionsCounter.increment();
            rateLimitIpRejectionsCounter.increment();
            logger.warn("Portal rate limit exceeded. Scope: {}, IP: {}", scope, ipAddress);
        }
        return consumed;
    }

    private boolean tryConsumeBucket(String key, Supplier<BucketConfiguration> configSupplier) {
        Bucket bucket =
                buckets.computeIfAbsent(
                        key,
                        k -> {
                            BucketConfiguration config = configSupplier.get();
                            return Bucket.builder().addLimit(config.getBandwidths()[0]).build();
                        });
        return bucket.tryConsume(1);
    }

    private BucketConfiguration createOrgBucketConfiguration(String orgId) {
        int requestsPerMinute = getRateLimitForOrg(orgId);

        Bandwidth limit =
                Bandwidth.classic(
                        requestsPerMinute,
                        Refill.intervally(requestsPerMinute, Duration.ofMinutes(1)));
        return BucketConfiguration.builder().addLimit(limit).build();
    }

    private BucketConfiguration createIpBucketConfiguration() {
        int requestsPerMinute = rateLimitConfig.getIpBasedRequestsPerMinute();
        Bandwidth limit =
                Bandwidth.classic(
                        requestsPerMinute,
                        Refill.intervally(requestsPerMinute, Duration.ofMinutes(1)));
        return BucketConfiguration.builder().addLimit(limit).build();
    }

    private int getRateLimitForOrg(String orgId) {
        return rateLimitTierRepository
                .findByOrgId(orgId)
                .map(RateLimitTier::getRequestsPerMinute)
                .orElse(rateLimitConfig.getDefaultRequestsPerMinute());
    }

    @Transactional(readOnly = true)
    public List<RateLimitTierDto> getAllRateLimits() {
        return rateLimitTierRepository.findAll().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Optional<RateLimitTierDto> getRateLimitByOrgId(String orgId) {
        return rateLimitTierRepository.findByOrgId(orgId).map(this::toDto);
    }

    @Transactional
    public RateLimitTierDto createRateLimit(RateLimitTierDto dto) {
        if (rateLimitTierRepository.findByOrgId(dto.getOrgId()).isPresent()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "Cette agence a déjà une limite : modifiez-la.");
        }
        RateLimitTier entity = new RateLimitTier();
        entity.setOrgId(dto.getOrgId());
        entity.setTierName(dto.getTierName());
        entity.setRequestsPerMinute(dto.getRequestsPerMinute());
        entity.setDescription(dto.getDescription());

        RateLimitTier saved = rateLimitTierRepository.save(entity);

        clearBucketForOrg(dto.getOrgId());

        return toDto(saved);
    }

    @Transactional
    public RateLimitTierDto updateRateLimit(String orgId, RateLimitTierDto dto) {
        RateLimitTier entity =
                rateLimitTierRepository
                        .findByOrgId(orgId)
                        .orElseThrow(
                                () ->
                                        new jakarta.persistence.EntityNotFoundException(
                                                "Rate limit not found for orgId: " + orgId));

        entity.setTierName(dto.getTierName());
        entity.setRequestsPerMinute(dto.getRequestsPerMinute());
        entity.setDescription(dto.getDescription());

        RateLimitTier updated = rateLimitTierRepository.save(entity);

        clearBucketForOrg(orgId);

        return toDto(updated);
    }

    @Transactional
    public void deleteRateLimit(String orgId) {
        RateLimitTier entity =
                rateLimitTierRepository
                        .findByOrgId(orgId)
                        .orElseThrow(
                                () ->
                                        new jakarta.persistence.EntityNotFoundException(
                                                "Rate limit not found for orgId: " + orgId));

        rateLimitTierRepository.delete(entity);
        clearBucketForOrg(orgId);
    }

    public void clearBucket(String orgId) {
        clearBucketForOrg(orgId);
    }

    private void clearBucketForOrg(String orgId) {
        String prefix = BUCKET_KEY_PREFIX_ORG + orgId + ":";
        buckets.keySet().removeIf(key -> key.startsWith(prefix));
        logger.info("Cleared rate limit bucket for orgId: {}", orgId);
    }

    public void clearBucketForIp(String ipAddress) {
        if (ipAddress == null
                || !(ipAddress.matches("^(\\d{1,3}\\.){3}\\d{1,3}$")
                        || ipAddress.matches("^[0-9a-fA-F:]{2,39}$") && ipAddress.contains(":"))) {
            throw new IllegalArgumentException("Adresse IP invalide");
        }
        String key = BUCKET_KEY_PREFIX_IP + ipAddress;
        buckets.remove(key);
        logger.info("Cleared rate limit bucket for IP: {}", ipAddress);
    }

    public RateLimitStatsDto getStatistics() {
        long totalHits = (long) rateLimitHitsCounter.count();
        long totalRejections = (long) rateLimitRejectionsCounter.count();
        long orgHits = (long) rateLimitOrgHitsCounter.count();
        long orgRejections = (long) rateLimitOrgRejectionsCounter.count();
        long ipHits = (long) rateLimitIpHitsCounter.count();
        long ipRejections = (long) rateLimitIpRejectionsCounter.count();

        return new RateLimitStatsDto(
                totalHits, totalRejections, orgHits, orgRejections, ipHits, ipRejections);
    }

    private RateLimitTierDto toDto(RateLimitTier entity) {
        RateLimitTierDto dto = new RateLimitTierDto();
        dto.setId(entity.getId());
        dto.setOrgId(entity.getOrgId());
        dto.setTierName(entity.getTierName());
        dto.setRequestsPerMinute(entity.getRequestsPerMinute());
        dto.setDescription(entity.getDescription());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        return dto;
    }
}
