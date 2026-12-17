package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Promotion;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CoursRepository extends JpaRepository<Cours, Long> {
    // Listes : promo, salle et formateur (avec son compte) chargés dans la même requête, pas un par cours.
    @EntityGraph(attributePaths = {"promotion", "salle", "prof.compte"})
    List<Cours> findByPromotion_IdOrderByJourAscHeureDebutAsc(Long promotionId);

    @EntityGraph(attributePaths = {"promotion", "salle", "prof.compte"})
    List<Cours> findByProf_Compte_IdOrderByJourAscHeureDebutAsc(Long compteId);

    @EntityGraph(attributePaths = {"promotion", "salle", "prof.compte"})
    List<Cours> findAllByOrderByJourAscHeureDebutAsc();

    // Vérifications avant une suppression dans l'administration (les clés étrangères la refuseraient de toute façon).
    boolean existsByPromotion_Id(Long promotionId);
    boolean existsBySalle_Id(Long salleId);
    boolean existsByProf_Id(Long profId);

    /**
     * Cours qui occupent déjà la salle, le formateur ou la promo ce jour-là sur des horaires qui chevauchent
     * [debut, fin[ (ADR 0013) : un cours qui finit à 12 h et un autre qui commence à 12 h ne se chevauchent pas.
     *
     * @param exclu id du cours modifié, qui ne se gêne pas lui-même (0 pour une création)
     */
    @EntityGraph(attributePaths = {"promotion", "salle", "prof.compte"})
    @Query("""
        select c from Cours c
        where c.jour = :jour and c.heureDebut < :fin and c.heureFin > :debut and c.id <> :exclu
          and (c.salle.id = :salleId or c.prof.id = :profId or c.promotion.id = :promotionId)
        order by c.heureDebut""")
    List<Cours> chevauchements(@Param("jour") LocalDate jour, @Param("debut") LocalTime debut, @Param("fin") LocalTime fin,
                               @Param("salleId") Long salleId, @Param("profId") Long profId,
                               @Param("promotionId") Long promotionId, @Param("exclu") Long exclu);

    /**
     * Le cours, verrouillé jusqu'à la fin de la transaction (select … for update) : la première ouverture
     * de sa feuille et sa modification ou sa suppression par l'administration passent l'une après l'autre.
     * Sans ce verrou, deux ouvertures simultanées créeraient chacune une feuille (la seconde échouerait
     * sur la contrainte unique), et un cours pourrait être modifié pendant qu'on ouvre sa feuille.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cours c where c.id = :id")
    Optional<Cours> verrouiller(@Param("id") Long id);

    // Espace formateur : un formateur voit les promos de ses cours, et seulement elles.
    @Query("select distinct c.promotion from Cours c where c.prof.compte.id = :compteId")
    List<Promotion> promotionsDuFormateur(@Param("compteId") Long compteId);

    boolean existsByProf_Compte_IdAndPromotion_Id(Long compteId, Long promotionId);
}
