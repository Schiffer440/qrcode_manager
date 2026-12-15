package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.CoursRequest;
import com.example.qrcode_manager.dto.CoursResponse;
import com.example.qrcode_manager.entity.*;
import com.example.qrcode_manager.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class CoursService {
    private final CoursRepository coursRepository;
    private final PromotionRepository promotionRepository;
    private final ProfRepository profRepository;
    private final SalleRepository salleRepository;

    public CoursService(CoursRepository coursRepository, PromotionRepository promotionRepository, ProfRepository profRepository, SalleRepository salleRepository) {
        this.coursRepository = coursRepository; this.promotionRepository = promotionRepository; this.profRepository = profRepository; this.salleRepository = salleRepository;
    }

    @Transactional(readOnly = true)
    public List<CoursResponse> findAll() { return coursRepository.findAll().stream().map(this::toResponse).toList(); }

    @Transactional(readOnly = true)
    public CoursResponse findById(Long id) { return toResponse(getCours(id)); }

    @Transactional
    public CoursResponse create(CoursRequest request) {
        Cours cours = new Cours(); apply(cours, request); return toResponse(coursRepository.save(cours));
    }

    @Transactional
    public CoursResponse update(Long id, CoursRequest request) {
        Cours cours = getCours(id); apply(cours, request); return toResponse(cours);
    }

    @Transactional
    public void delete(Long id) { coursRepository.delete(getCours(id)); }

    private void apply(Cours cours, CoursRequest request) {
        if (!request.heureFin().isAfter(request.heureDebut())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'heure de fin doit être après l'heure de début.");
        }
        Promotion promotion = promotionRepository.findById(request.promotionId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Promotion introuvable."));
        Prof prof = profRepository.findById(request.profId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Professeur introuvable."));
        Salle salle = salleRepository.findById(request.salleId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Salle introuvable."));
        cours.setHeureDebut(request.heureDebut()); cours.setHeureFin(request.heureFin()); cours.setJour(request.jour());
        cours.setPromotion(promotion); cours.setProf(prof); cours.setSalle(salle);
    }

    private Cours getCours(Long id) { return coursRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cours introuvable.")); }

    private CoursResponse toResponse(Cours c) {
        Compte profCompte = c.getProf().getCompte();
        return new CoursResponse(c.getId(), c.getHeureDebut(), c.getHeureFin(), c.getJour(), c.getPromotion().getId(), c.getPromotion().getNom(), c.getProf().getId(), profCompte.getNom(), profCompte.getPrenom(), c.getSalle().getId(), c.getSalle().getNumero());
    }
}
