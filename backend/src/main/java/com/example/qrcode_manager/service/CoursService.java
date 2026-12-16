package com.example.qrcode_manager.service;

import com.example.qrcode_manager.config.CompteConnecte;
import com.example.qrcode_manager.dto.CoursRequest;
import com.example.qrcode_manager.dto.CoursResponse;
import com.example.qrcode_manager.entity.*;
import com.example.qrcode_manager.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.List;

/**
 * Cours. Les droits sont vérifiés ici, à partir du compte du jeton (ADR 0011) :
 * un formateur ne voit et ne modifie que ses cours, un étudiant ne voit que ceux de sa promo.
 * La forme de CoursResponse n'est pas encore celle du contrat (lot 4, ADR 0012).
 */
@Service
public class CoursService {
    private final CoursRepository coursRepository;
    private final PromotionRepository promotionRepository;
    private final ProfRepository profRepository;
    private final SalleRepository salleRepository;
    private final EleveRepository eleveRepository;

    public CoursService(CoursRepository coursRepository, PromotionRepository promotionRepository, ProfRepository profRepository,
                        SalleRepository salleRepository, EleveRepository eleveRepository) {
        this.coursRepository = coursRepository; this.promotionRepository = promotionRepository; this.profRepository = profRepository;
        this.salleRepository = salleRepository; this.eleveRepository = eleveRepository;
    }

    /**
     * Cours visibles par le compte, du plus ancien au plus récent : ceux du formateur, ceux de la promo
     * de l'étudiant, ou tous pour l'administration.
     *
     * @param jour seulement ceux de ce jour (heure de Paris, comme cours.jour), ou null pour tous
     */
    @Transactional(readOnly = true)
    public List<CoursResponse> findAll(CompteConnecte compte, LocalDate jour) {
        List<Cours> cours = switch (compte.role()) {
            case CompteConnecte.PROF -> coursRepository.findByProf_Compte_IdOrderByJourAscHeureDebutAsc(compte.id());
            case CompteConnecte.ETUDIANT -> eleveRepository.findFirstByCompte_Id(compte.id())
                .map(e -> coursRepository.findByPromotion_IdOrderByJourAscHeureDebutAsc(e.getPromotion().getId()))
                .orElse(List.of());
            case CompteConnecte.ADMIN -> coursRepository.findAllByOrderByJourAscHeureDebutAsc();
            default -> List.of();
        };
        return cours.stream().filter(c -> jour == null || jour.equals(c.getJour())).map(this::toResponse).toList();
    }

    /** Un cours : à son formateur, ou à l'administration ; 403 pour tout autre compte. */
    @Transactional(readOnly = true)
    public CoursResponse findById(Long id, CompteConnecte compte) {
        Cours cours = getCours(id);
        if (!compte.est(CompteConnecte.ADMIN)) {
            verifierFormateur(cours, compte.id());
        }
        return toResponse(cours);
    }

    /** Crée un cours dont le formateur est le compte connecté (403 si ce compte n'a pas de fiche formateur). */
    @Transactional
    public CoursResponse create(CoursRequest request, Long compteId) {
        Prof prof = profRepository.findByCompte_Id(compteId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce compte n'a pas de fiche formateur."));
        Cours cours = new Cours();
        cours.setProf(prof);
        apply(cours, request);
        return toResponse(coursRepository.save(cours));
    }

    @Transactional
    public CoursResponse update(Long id, CoursRequest request, Long compteId) {
        Cours cours = coursDuFormateur(id, compteId);
        apply(cours, request);
        return toResponse(cours);
    }

    @Transactional
    public void delete(Long id, Long compteId) { coursRepository.delete(coursDuFormateur(id, compteId)); }

    /** Le cours, s'il existe (404) et appartient au formateur connecté (403). */
    @Transactional(readOnly = true)
    public Cours coursDuFormateur(Long coursId, Long compteId) {
        Cours cours = getCours(coursId);
        verifierFormateur(cours, compteId);
        return cours;
    }

    /** 403 si le cours n'est pas celui du formateur dont le compte a cet id. */
    static void verifierFormateur(Cours cours, Long compteId) {
        if (!cours.getProf().getCompte().getId().equals(compteId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce cours n'est pas le vôtre.");
        }
    }

    /** Promo et salle inconnues sont des erreurs de saisie : 400, comme le dit le contrat (docs/api.md). */
    private void apply(Cours cours, CoursRequest request) {
        if (!request.heureFin().isAfter(request.heureDebut())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'heure de fin doit être après l'heure de début.");
        }
        Promotion promotion = promotionRepository.findById(request.promotionId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Promotion inconnue."));
        Salle salle = salleRepository.findById(request.salleId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Salle inconnue."));
        cours.setNomCours(request.nomCours().trim()); cours.setHeureDebut(request.heureDebut()); cours.setHeureFin(request.heureFin()); cours.setJour(request.jour());
        cours.setPromotion(promotion); cours.setSalle(salle);
    }

    private Cours getCours(Long id) { return coursRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cours introuvable.")); }

    private CoursResponse toResponse(Cours c) {
        Compte profCompte = c.getProf().getCompte();
        return new CoursResponse(c.getId(), c.getNomCours(), c.getHeureDebut(), c.getHeureFin(), c.getJour(), c.getPromotion().getId(), c.getPromotion().getNom(), c.getProf().getId(), profCompte.getNom(), profCompte.getPrenom(), c.getSalle().getId(), c.getSalle().getNumero());
    }
}
