package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.EleveCreateRequest;
import com.example.qrcode_manager.dto.EleveResponse;
import com.example.qrcode_manager.dto.EleveUpdateRequest;
import com.example.qrcode_manager.dto.PromotionResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import com.example.qrcode_manager.repository.EmargementEleveRepository;
import com.example.qrcode_manager.repository.PromotionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.Comparator;
import java.util.List;

/**
 * Élèves. Un élève est désigné par l'id de son compte (comme {@code LigneEmargement.etudiant.id}
 * dans le contrat) et appartient toujours à une promo ; son compte et sa fiche sont créés et
 * supprimés ensemble, dans une transaction.
 */
@Service
public class EleveService {
    static final String ROLE = "ETUDIANT";

    private final EleveRepository eleveRepository;
    private final CompteRepository compteRepository;
    private final PromotionRepository promotionRepository;
    private final EmargementEleveRepository emargementEleveRepository;
    private final CompteService compteService;

    public EleveService(EleveRepository eleveRepository, CompteRepository compteRepository,
                        PromotionRepository promotionRepository, EmargementEleveRepository emargementEleveRepository,
                        CompteService compteService) {
        this.eleveRepository = eleveRepository;
        this.compteRepository = compteRepository;
        this.promotionRepository = promotionRepository;
        this.emargementEleveRepository = emargementEleveRepository;
        this.compteService = compteService;
    }

    /**
     * Élèves par nom puis prénom.
     *
     * @param promotionId seulement ceux de cette promo, ou null pour tous
     */
    @Transactional(readOnly = true)
    public List<EleveResponse> findAll(Long promotionId) {
        List<Eleve> eleves = promotionId == null
            ? eleveRepository.findAllBy()
            : eleveRepository.findAllByPromotion_Id(promotionId);
        Comparator<String> ordre = OrdreAlphabetique.francais();
        return eleves.stream()
            .map(EleveService::toResponse)
            .sorted(Comparator.comparing(EleveResponse::nom, ordre).thenComparing(EleveResponse::prenom, ordre))
            .toList();
    }

    @Transactional
    public EleveResponse create(EleveCreateRequest request) {
        Promotion promotion = promotionDemandee(request.promotionId());
        Compte compte = compteService.creer(ROLE, request.nom(), request.prenom(), request.mail(), request.motDePasse());
        return toResponse(inscrire(compte, promotion));
    }

    /**
     * Modifie un élève, y compris sa promo. Les feuilles d'émargement déjà ouvertes ne changent pas :
     * elles ont figé la liste des élèves attendus à leur ouverture (ADR 0007).
     */
    @Transactional
    public EleveResponse update(Long compteId, EleveUpdateRequest request) {
        Eleve eleve = trouver(compteId);
        Promotion promotion = promotionDemandee(request.promotionId());
        compteService.modifier(eleve.getCompte(), request.nom(), request.prenom(), request.mail(), request.motDePasse());
        eleve.setPromotion(promotion);
        return toResponse(eleve);
    }

    /**
     * Supprime l'élève et son compte. Refusé (409) s'il figure sur une feuille d'émargement :
     * on doit pouvoir prouver qui était présent ou absent à chaque cours.
     */
    @Transactional
    public void delete(Long compteId) {
        Eleve eleve = trouver(compteId);
        if (emargementEleveRepository.existsByEleve_Id(eleve.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Cet élève figure sur une feuille d'émargement : il ne peut pas être supprimé, pour garder la preuve des présences.");
        }
        eleveRepository.delete(eleve);
        compteRepository.delete(eleve.getCompte());
    }

    /** Crée la fiche élève d'un compte qui vient d'être créé (aussi utilisé par l'import CSV). */
    Eleve inscrire(Compte compte, Promotion promotion) {
        Eleve eleve = new Eleve();
        eleve.setCompte(compte);
        eleve.setPromotion(promotion);
        return eleveRepository.save(eleve);
    }

    /** Promo choisie dans le formulaire : une promo inconnue est une erreur de saisie (400). */
    Promotion promotionDemandee(Long promotionId) {
        return promotionRepository.findById(promotionId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Promotion inconnue."));
    }

    /**
     * Fiche de l'élève dont le compte a cet id ; 404 aussi si le compte n'est pas celui d'un élève,
     * même s'il a une fiche par erreur : /eleves ne doit jamais modifier un compte ADMIN.
     */
    private Eleve trouver(Long compteId) {
        return eleveRepository.findByCompte_IdAndCompte_Role(compteId, ROLE)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable."));
    }

    static EleveResponse toResponse(Eleve e) {
        Compte c = e.getCompte();
        Promotion p = e.getPromotion();
        return new EleveResponse(c.getId(), c.getNom(), c.getPrenom(), c.getMail(),
            new PromotionResponse(p.getId(), p.getNom()));
    }
}
