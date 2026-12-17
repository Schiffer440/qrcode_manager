package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Emargement;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmargementRepository extends JpaRepository<Emargement, Long> {
    Optional<Emargement> findByCours_Id(Long coursId);

    /** Une feuille a-t-elle été ouverte pour ce cours ? Dès lors, il est figé (ADR 0013). */
    boolean existsByCours_Id(Long coursId);

    /** Feuilles de plusieurs cours en une requête (liste des cours avec l'état de leur feuille). */
    List<Emargement> findByCours_IdIn(Collection<Long> coursIds);

    /**
     * La feuille du cours, lue et verrouillée jusqu'à la fin de la transaction (select … for update).
     * Toute écriture sur une feuille ou ses lignes passe par ce verrou : une signature et la validation
     * (ou un pointage) arrivées en même temps passent l'une après l'autre, et la seconde voit la première.
     * Seulement pour une feuille pas encore chargée dans la transaction : sinon, la requête renverrait
     * l'instance en mémoire sans la relire (voir EmargementService.verrouillerEtRelire).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Emargement e where e.cours.id = :coursId")
    Optional<Emargement> verrouillerParCours(@Param("coursId") Long coursId);
}
