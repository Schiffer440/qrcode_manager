package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Promotion;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {
    boolean existsByNomIgnoreCase(String nom);

    /** Nom déjà pris par une autre promo que celle qu'on modifie. */
    boolean existsByNomIgnoreCaseAndIdNot(String nom, Long id);

    /** Toutes les promos, avec leur salle attitrée chargée en une requête. */
    @EntityGraph(attributePaths = "salle")
    List<Promotion> findAllBy();
}
