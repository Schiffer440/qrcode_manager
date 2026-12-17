package com.example.qrcode_manager.repository;

import com.example.qrcode_manager.entity.EmargementEleve;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface EmargementEleveRepository extends JpaRepository<EmargementEleve, Long> {
    /** L'élève figure-t-il sur au moins une feuille d'émargement ? (Il ne peut alors plus être supprimé.) */
    boolean existsByEleve_Id(Long eleveId);

    /** Lignes d'une feuille (sans les élèves), pour la validation et la demande de signature. */
    List<EmargementEleve> findByEmargement_Id(Long emargementId);

    /** Une ligne, avec sa feuille et son cours (pointage : le cours dit qui en est le formateur). */
    @EntityGraph(attributePaths = {"emargement.cours.prof.compte", "eleve.compte"})
    Optional<EmargementEleve> findWithCoursById(Long id);

    /** Ligne du compte élève sur la feuille, ou vide s'il n'y figure pas. */
    @EntityGraph(attributePaths = "eleve.compte")
    Optional<EmargementEleve> findByEmargement_IdAndEleve_Compte_Id(Long emargementId, Long compteId);

    /** Feuille complète, absents compris, triée par nom puis prénom (vue formateur). */
    @Query("""
        SELECT ee FROM EmargementEleve ee
        JOIN FETCH ee.eleve e
        JOIN FETCH e.compte c
        WHERE ee.emargement.id = :emargementId
        ORDER BY c.nom, c.prenom, c.id
        """)
    List<EmargementEleve> findDetailsByEmargementId(@Param("emargementId") Long emargementId);

    /**
     * Signatures attendues d'un élève : noté présent, pas encore signé, demande envoyée, feuille ouverte
     * et non validée (contrat : GET /me/demandes-signature).
     */
    @Query("""
        SELECT ee FROM EmargementEleve ee
        JOIN FETCH ee.emargement f
        JOIN FETCH f.cours c
        WHERE ee.eleve.compte.id = :compteId
          AND ee.heure IS NOT NULL AND ee.signeLe IS NULL
          AND f.signatureDemandeeLe IS NOT NULL AND f.ouverte = true AND f.valideeLe IS NULL
        ORDER BY c.jour, c.heureDebut, c.id
        """)
    List<EmargementEleve> demandesDeSignature(@Param("compteId") Long compteId);

    /** Toutes les lignes d'un élève, avec leur cours, du plus ancien au plus récent (historique). */
    @Query("""
        SELECT ee FROM EmargementEleve ee
        JOIN FETCH ee.emargement f
        JOIN FETCH f.cours c
        WHERE ee.eleve.compte.id = :compteId
        ORDER BY c.jour, c.heureDebut, c.id
        """)
    List<EmargementEleve> historique(@Param("compteId") Long compteId);
}
