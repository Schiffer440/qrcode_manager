package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.EmargementEleve;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface EmargementEleveRepository extends JpaRepository<EmargementEleve, Long> {
    List<EmargementEleve> findByEmargement_Id(Long emargementId);
    Optional<EmargementEleve> findByEmargement_IdAndEleve_Id(Long emargementId, Long eleveId);

    /** L'élève figure-t-il sur au moins une feuille d'émargement ? (Il ne peut alors plus être supprimé.) */
    boolean existsByEleve_Id(Long eleveId);

    @Query("""
        SELECT ee FROM EmargementEleve ee
        JOIN FETCH ee.eleve e
        JOIN FETCH e.compte c
        WHERE ee.emargement.id = :emargementId
        ORDER BY c.nom, c.prenom
        """)
    List<EmargementEleve> findDetailsByEmargementId(@Param("emargementId") Long emargementId);
}
