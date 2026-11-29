package com.quincaillerie.gestion_equipement.repository;

import com.quincaillerie.gestion_equipement.entity.Location;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface LocationRepository extends JpaRepository<Location, UUID>, JpaSpecificationExecutor<Location> {

    @Query("""
            SELECT CASE WHEN COUNT(l) > 0 THEN true ELSE false END
            FROM Location l
            WHERE l.machine.id = :machineId
              AND l.statut = com.quincaillerie.gestion_equipement.enums.StatutLocation.EN_COURS
              AND l.dateDebut <= :dateFin
              AND (l.dateFinPrevue >= :dateDebut OR :today >= :dateDebut)
            """)
    boolean existsOverlappingActiveRental(
            @Param("machineId") UUID machineId,
            @Param("dateDebut") LocalDate dateDebut,
            @Param("dateFin") LocalDate dateFin,
            @Param("today") LocalDate today);

    @Query("""
            SELECT DISTINCT l.machine.id
            FROM Location l
            WHERE l.statut = com.quincaillerie.gestion_equipement.enums.StatutLocation.EN_COURS
              AND l.dateDebut <= :dateFin
              AND (l.dateFinPrevue >= :dateDebut OR :today >= :dateDebut)
            """)
    List<UUID> findMachineIdsWithOverlappingActiveRental(
            @Param("dateDebut") LocalDate dateDebut,
            @Param("dateFin") LocalDate dateFin,
            @Param("today") LocalDate today);

    @Query("""
            SELECT CASE WHEN COUNT(l) > 0 THEN true ELSE false END
            FROM Location l
            WHERE l.machine.id = :machineId
              AND l.id <> :excludeLocationId
              AND l.statut = com.quincaillerie.gestion_equipement.enums.StatutLocation.EN_COURS
              AND l.dateDebut <= :today
            """)
    boolean existsOtherOngoingRentalCoveringToday(
            @Param("machineId") UUID machineId,
            @Param("excludeLocationId") UUID excludeLocationId,
            @Param("today") LocalDate today);
}
