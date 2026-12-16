package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.ElevePromoResponse;
import com.example.qrcode_manager.dto.PromotionDetailResponse;
import com.example.qrcode_manager.repository.CoursRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Espace du formateur, en lecture (ADR 0012) : les promos dont il a au moins un cours, et leurs élèves.
 * Le formateur est toujours celui du jeton, jamais un id passé dans la requête (ADR 0011).
 */
@Service
public class EspaceFormateurService {
    private final CoursRepository coursRepository;
    private final EleveRepository eleveRepository;
    private final PromotionService promotionService;

    public EspaceFormateurService(CoursRepository coursRepository, EleveRepository eleveRepository,
                                  PromotionService promotionService) {
        this.coursRepository = coursRepository;
        this.eleveRepository = eleveRepository;
        this.promotionService = promotionService;
    }

    @Transactional(readOnly = true)
    public List<PromotionDetailResponse> mesPromotions(Long compteId) {
        return promotionService.detailler(coursRepository.promotionsDuFormateur(compteId));
    }

    /**
     * Élèves d'une promo du formateur, par nom puis prénom. 403 si le formateur n'a aucun cours
     * avec cette promo, y compris quand la promo n'existe pas : on ne révèle pas quelles promos existent.
     */
    @Transactional(readOnly = true)
    public List<ElevePromoResponse> elevesDeMaPromotion(Long compteId, Long promotionId) {
        if (!coursRepository.existsByProf_Compte_IdAndPromotion_Id(compteId, promotionId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous n'avez aucun cours avec cette promo.");
        }
        Comparator<String> ordre = OrdreAlphabetique.francais();
        return eleveRepository.findAllByPromotion_Id(promotionId).stream()
            .map(e -> new ElevePromoResponse(e.getCompte().getId(), e.getCompte().getNom(), e.getCompte().getPrenom()))
            .sorted(Comparator.comparing(ElevePromoResponse::nom, ordre).thenComparing(ElevePromoResponse::prenom, ordre))
            .toList();
    }
}
