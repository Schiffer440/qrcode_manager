package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface CoursRepository extends JpaRepository<Cours, Long> {
    List<Cours> findByJourOrderByHeureDebutAsc(java.time.LocalDate jour);
    List<Cours> findByPromotion_IdOrderByJourAscHeureDebutAsc(Long promotionId);
    List<Cours> findByProf_Compte_IdOrderByJourAscHeureDebutAsc(Long compteId);
    List<Cours> findAllByOrderByJourAscHeureDebutAsc();

    // Vérifications avant une suppression dans l'administration (les clés étrangères la refuseraient de toute façon).
    boolean existsByPromotion_Id(Long promotionId);
    boolean existsBySalle_Id(Long salleId);
    boolean existsByProf_Id(Long profId);

    // Espace formateur : un formateur voit les promos de ses cours, et seulement elles.
    @Query("select distinct c.promotion from Cours c where c.prof.compte.id = :compteId")
    List<Promotion> promotionsDuFormateur(@Param("compteId") Long compteId);

    boolean existsByProf_Compte_IdAndPromotion_Id(Long compteId, Long promotionId);
}
