package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Promotion;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.List;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {
    boolean existsByNomIgnoreCase(String nom);

    /** Nom déjà pris par une autre promo que celle qu'on modifie. */
    boolean existsByNomIgnoreCaseAndIdNot(String nom, Long id);

    /** Toutes les promos, avec leur salle attitrée chargée en une requête. */
    @EntityGraph(attributePaths = "salle")
    List<Promotion> findAllBy();

    /**
     * La promo, verrouillée jusqu'à la fin de la transaction (select … for update) : deux plannings
     * simultanés de cours pour cette promo passent l'un après l'autre (ADR 0013).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Promotion p where p.id = :id")
    Optional<Promotion> verrouiller(@Param("id") Long id);
}
