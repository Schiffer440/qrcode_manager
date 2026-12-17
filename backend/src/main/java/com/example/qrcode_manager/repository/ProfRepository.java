package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Prof;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface ProfRepository extends JpaRepository<Prof, Long> {
    /** Fiche formateur d'un compte, vide si le compte n'est pas un formateur. */
    Optional<Prof> findByCompte_Id(Long compteId);

    /** Fiche formateur d'un compte qui a bien le rôle donné (une fiche incohérente, saisie à la main, est ignorée). */
    Optional<Prof> findByCompte_IdAndCompte_Role(Long compteId, String role);

    /** Tous les formateurs, avec leur compte chargé en une requête. */
    @EntityGraph(attributePaths = "compte")
    List<Prof> findAllBy();

    /**
     * Fiche formateur du compte qui a le rôle PROF, verrouillée jusqu'à la fin de la transaction
     * (voir PromotionRepository.verrouiller) ; vide pour tout autre compte.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Prof p join fetch p.compte c where c.id = :compteId and c.role = 'PROF'")
    Optional<Prof> verrouillerParCompte(@Param("compteId") Long compteId);
}
