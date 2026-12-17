package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.PromotionDetailResponse;
import com.example.qrcode_manager.dto.PromotionRequest;
import com.example.qrcode_manager.dto.SalleResponse;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.entity.Salle;
import com.example.qrcode_manager.repository.CoursRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import com.example.qrcode_manager.repository.PromotionRepository;
import com.example.qrcode_manager.repository.SalleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Promos, avec leur salle attitrée (ADR 0012). */
@Service
public class PromotionService {
    private final PromotionRepository repository;
    private final SalleRepository salleRepository;
    private final EleveRepository eleveRepository;
    private final CoursRepository coursRepository;

    public PromotionService(PromotionRepository repository, SalleRepository salleRepository,
                            EleveRepository eleveRepository, CoursRepository coursRepository) {
        this.repository = repository;
        this.salleRepository = salleRepository;
        this.eleveRepository = eleveRepository;
        this.coursRepository = coursRepository;
    }

    /** Toutes les promos par ordre alphabétique, avec leur effectif. */
    @Transactional(readOnly = true)
    public List<PromotionDetailResponse> findAll() {
        return detailler(repository.findAllBy());
    }

    /** Promos données, par ordre alphabétique, avec leur salle attitrée et leur effectif. */
    @Transactional(readOnly = true)
    public List<PromotionDetailResponse> detailler(List<Promotion> promotions) {
        Map<Long, Long> effectifs = new HashMap<>();
        for (Object[] ligne : eleveRepository.compterParPromotion()) {
            effectifs.put((Long) ligne[0], (Long) ligne[1]);
        }
        return promotions.stream()
            .map(p -> toResponse(p, effectifs.getOrDefault(p.getId(), 0L)))
            .sorted(Comparator.comparing(PromotionDetailResponse::nom, OrdreAlphabetique.francais()))
            .toList();
    }

    @Transactional
    public PromotionDetailResponse create(PromotionRequest request) {
        String nom = request.nom().trim();
        if (repository.existsByNomIgnoreCase(nom)) {
            throw nomDejaUtilise(nom);
        }
        Promotion p = new Promotion();
        p.setNom(nom);
        p.setSalle(salleOuNull(request.salleId()));
        return toResponse(repository.save(p), 0);
    }

    @Transactional
    public PromotionDetailResponse update(Long id, PromotionRequest request) {
        Promotion p = trouver(id);
        String nom = request.nom().trim();
        if (repository.existsByNomIgnoreCaseAndIdNot(nom, id)) {
            throw nomDejaUtilise(nom);
        }
        p.setNom(nom);
        p.setSalle(salleOuNull(request.salleId()));
        return toResponse(p, eleveRepository.countByPromotion_Id(id));
    }

    /**
     * Supprime une promo vide. Une promo qui a des élèves ou des cours est refusée (409) :
     * il faudrait sinon décider à la place de l'administration où vont les élèves, et les
     * cours (et leurs feuilles d'émargement) perdraient leur promo.
     */
    @Transactional
    public void delete(Long id) {
        Promotion p = trouver(id);
        if (eleveRepository.existsByPromotion_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Des élèves sont inscrits dans cette promo : changez-les de promo avant de la supprimer.");
        }
        if (coursRepository.existsByPromotion_Id(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Des cours sont prévus pour cette promo : elle ne peut pas être supprimée.");
        }
        repository.delete(p);
    }

    private Promotion trouver(Long id) {
        return repository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Promotion introuvable."));
    }

    /** Salle attitrée demandée : une salle inconnue est une erreur de saisie (400), pas une ressource absente. */
    private Salle salleOuNull(Long salleId) {
        if (salleId == null) {
            return null;
        }
        return salleRepository.findById(salleId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Salle inconnue."));
    }

    private static ResponseStatusException nomDejaUtilise(String nom) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Une promo s'appelle déjà « " + nom + " ».");
    }

    private static PromotionDetailResponse toResponse(Promotion p, long nombreEleves) {
        Salle s = p.getSalle();
        SalleResponse salle = s == null ? null : new SalleResponse(s.getId(), s.getNumero());
        return new PromotionDetailResponse(p.getId(), p.getNom(), salle, nombreEleves);
    }
}
