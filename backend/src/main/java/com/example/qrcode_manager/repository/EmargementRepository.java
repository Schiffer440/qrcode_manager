package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.Emargement;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmargementRepository extends JpaRepository<Emargement, Long> {
    Optional<Emargement> findByCours_Id(Long coursId);

    /** Une feuille a-t-elle été ouverte pour ce cours ? Dès lors, il est figé (ADR 0013). */
    boolean existsByCours_Id(Long coursId);

    /** Feuilles de plusieurs cours en une requête (liste des cours avec l'état de leur feuille). */
    List<Emargement> findByCours_IdIn(Collection<Long> coursIds);
}
