package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Eleve;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface EleveRepository extends JpaRepository<Eleve, Long> {
    List<Eleve> findByPromotion_IdOrderByIdAsc(Long promotionId);

    /** Fiche élève d'un compte (pour connaître sa promotion), vide si le compte n'est pas un élève. */
    Optional<Eleve> findFirstByCompte_Id(Long compteId);

    /** Fiche élève d'un compte qui a bien le rôle donné (une fiche incohérente, saisie à la main, est ignorée). */
    Optional<Eleve> findByCompte_IdAndCompte_Role(Long compteId, String role);

    /** Tous les élèves, avec compte et promo chargés en une requête (listes de l'administration). */
    @EntityGraph(attributePaths = {"compte", "promotion"})
    List<Eleve> findAllBy();

    /** Élèves d'une promo, avec compte et promo chargés en une requête. */
    @EntityGraph(attributePaths = {"compte", "promotion"})
    List<Eleve> findAllByPromotion_Id(Long promotionId);

    boolean existsByPromotion_Id(Long promotionId);

    long countByPromotion_Id(Long promotionId);

    /** Effectif de chaque promo qui a au moins un élève : lignes [id de la promo, nombre d'élèves]. */
    @Query("select e.promotion.id, count(e) from Eleve e group by e.promotion.id")
    List<Object[]> compterParPromotion();
}
