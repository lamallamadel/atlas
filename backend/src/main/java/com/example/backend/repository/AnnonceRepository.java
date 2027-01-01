package com.example.backend.repository;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AnnonceRepository
        extends JpaRepository<Annonce, Long>, JpaSpecificationExecutor<Annonce> {

    /** Doublon d'import : même titre, ville et adresse dans l'agence (adresse nulle = nulle). */
    boolean existsByOrgIdAndTitleAndCityAndAddress(
            String orgId, String title, String city, String address);

    /**
     * Annonce déjà présente à l'import (SF-31) : la plus ancienne de même titre, ville, adresse.
     */
    java.util.Optional<Annonce> findFirstByOrgIdAndTitleAndCityAndAddressOrderByIdAsc(
            String orgId, String title, String city, String address);

    default java.util.Optional<Annonce> findFirstByOrgIdAndTitleAndCityAndAddress(
            String orgId, String title, String city, String address) {
        return findFirstByOrgIdAndTitleAndCityAndAddressOrderByIdAsc(orgId, title, city, address);
    }

    List<Annonce> findTop10ByOrgIdOrderByCreatedAtDesc(String orgId);

    /** Annonces récentes à comparer : une annonce archivée n'est le double de personne. */
    List<Annonce> findTop50ByOrgIdAndStatusNotOrderByCreatedAtDesc(
            String orgId, AnnonceStatus status);

    /** Annonces signalées comme doubles de celle-ci. */
    List<Annonce> findByOrgIdAndDuplicateOfId(String orgId, Long duplicateOfId);

    List<Annonce> findByStatus(AnnonceStatus status);

    List<Annonce> findByStatusAndOrgId(AnnonceStatus status, String orgId);

    /** Candidats au matching : annonces récentes de l'organisation dans les statuts donnés. */
    List<Annonce> findTop300ByOrgIdAndStatusInOrderByCreatedAtDesc(
            String orgId, java.util.Collection<AnnonceStatus> statuses);

    @Query("SELECT DISTINCT a.city FROM Annonce a WHERE a.city IS NOT NULL ORDER BY a.city")
    List<String> findDistinctCities();

    Long countByStatus(AnnonceStatus status);

    Long countByOrgIdAndStatus(String orgId, AnnonceStatus status);

    @Query("SELECT COUNT(a) FROM Annonce a WHERE a.status = :status AND a.orgId = :orgId")
    Long countByStatusAndOrgId(@Param("status") AnnonceStatus status, @Param("orgId") String orgId);

    /** Annonces créées entre deux instants et encore à ce statut. */
    @Query(
            "SELECT COUNT(a) FROM Annonce a WHERE a.status = :status AND a.orgId = :orgId"
                    + " AND a.createdAt >= :from AND a.createdAt < :to")
    long countByStatusCreatedBetween(
            @Param("status") AnnonceStatus status,
            @Param("orgId") String orgId,
            @Param("from") java.time.LocalDateTime from,
            @Param("to") java.time.LocalDateTime to);

    @Query(
            "SELECT COUNT(a) FROM Annonce a WHERE a.status = :status AND COALESCE(a.createdAt, CURRENT_TIMESTAMP) >= :startDate")
    Long countByStatusAndCreatedAtAfter(
            @Param("status") AnnonceStatus status, @Param("startDate") LocalDateTime startDate);

    @Query(
            "SELECT COUNT(a) FROM Annonce a WHERE a.status = :status AND a.orgId = :orgId AND COALESCE(a.createdAt, CURRENT_TIMESTAMP) >= :startDate")
    Long countByStatusAndCreatedAtAfter(
            @Param("status") AnnonceStatus status,
            @Param("orgId") String orgId,
            @Param("startDate") LocalDateTime startDate);

    @Query(
            "SELECT COUNT(a) FROM Annonce a WHERE a.status = :status AND COALESCE(a.createdAt, CURRENT_TIMESTAMP) >= :startDate AND COALESCE(a.createdAt, CURRENT_TIMESTAMP) < :endDate")
    Long countByStatusAndCreatedAtBetween(
            @Param("status") AnnonceStatus status,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    @Query(
            "SELECT COUNT(a) FROM Annonce a WHERE a.status = :status AND a.orgId = :orgId AND COALESCE(a.createdAt, CURRENT_TIMESTAMP) >= :startDate AND COALESCE(a.createdAt, CURRENT_TIMESTAMP) < :endDate")
    Long countByStatusAndCreatedAtBetween(
            @Param("status") AnnonceStatus status,
            @Param("orgId") String orgId,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate);

    // Cas d'usage n°1 : annonce d'un bien de propriétaire, modération a priori.
    Optional<Annonce> findFirstByOrgIdAndPropertyId(String orgId, Long propertyId);

    /** Annonce publiée par une agence sous ce mandat (lot B). */
    Optional<Annonce> findFirstByMandateIdOrderByIdAsc(Long mandateId);

    /** Annonces d'un même bien (toutes organisations ; lecture portail ou sans filtre). */
    List<Annonce> findByPropertyIdOrderByIdAsc(Long propertyId);

    List<Annonce> findByOrgIdAndPublisherKind(String orgId, String publisherKind);

    boolean existsByOrgIdAndModerationStatus(String orgId, String moderationStatus);

    List<Annonce> findByModerationStatusOrderByUpdatedAtAsc(String moderationStatus);

    // Facettes du portail : valeurs réellement présentes parmi les annonces publiées.

    @Query(
            "select distinct a.city from Annonce a where a.status = :status and a.city is not null"
                    + " order by a.city")
    List<String> findPublicCities(@Param("status") AnnonceStatus status);

    /** Annonces publiées par ville, de la plus fournie à la moins fournie (accueil du portail). */
    @Query(
            "select a.city, count(a) from Annonce a where a.status = :status and a.city is not null"
                    + " group by a.city order by count(a) desc, a.city")
    List<Object[]> countPublicByCity(@Param("status") AnnonceStatus status);

    @Query(
            "select distinct a.category from Annonce a where a.status = :status"
                    + " and a.category is not null order by a.category")
    List<String> findPublicCategories(@Param("status") AnnonceStatus status);

    @Query(
            "select distinct a.category from Annonce a where a.status = :status"
                    + " and a.category is not null and a.city = :city order by a.category")
    List<String> findPublicCategoriesInCity(
            @Param("status") AnnonceStatus status, @Param("city") String city);

    @Query(
            "select distinct p.district from Annonce a, PropertyEntity p where a.propertyId = p.id"
                    + " and a.status = :status and p.district is not null and a.city = :city"
                    + " order by p.district")
    List<String> findPublicDistrictsInCity(
            @Param("status") AnnonceStatus status, @Param("city") String city);

    /** Annonces publiées d'une ville, toutes agences, pour le repère de prix du propriétaire. */
    @Query(
            "select a from Annonce a where a.status = :status and lower(a.city) = lower(:city)"
                    + " and a.type in :types and a.surface > 0 and a.price > 0")
    List<Annonce> findPublishedPricedInCity(
            @Param("status") AnnonceStatus status,
            @Param("city") String city,
            @Param("types")
                    java.util.Collection<com.example.backend.entity.enums.AnnonceType> types);

    /**
     * Autres annonces de l'agence dans le même statut, même ville, même transaction et même surface
     * : candidates au doublon, l'adresse se compare ensuite (SF-33, EX-AGT-100).
     */
    @Query(
            "select a from Annonce a where a.orgId = :orgId and a.status = :status and a.id <> :id"
                    + " and lower(a.city) = lower(:city) and a.type = :type"
                    + " and a.surface = :surface order by a.id")
    List<Annonce> findTwinCandidates(
            @Param("orgId") String orgId,
            @Param("status") AnnonceStatus status,
            @Param("id") Long id,
            @Param("city") String city,
            @Param("type") com.example.backend.entity.enums.AnnonceType type,
            @Param("surface") Double surface);
}
