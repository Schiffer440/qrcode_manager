package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.EleveCreateRequest;
import com.example.qrcode_manager.dto.EleveResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.EleveRepository;
import com.example.qrcode_manager.repository.PromotionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class EleveService {
    private final EleveRepository eleveRepository;
    private final CompteRepository compteRepository;
    private final PromotionRepository promotionRepository;

    public EleveService(EleveRepository eleveRepository, CompteRepository compteRepository, PromotionRepository promotionRepository) {
        this.eleveRepository = eleveRepository; this.compteRepository = compteRepository; this.promotionRepository = promotionRepository;
    }

    @Transactional(readOnly = true)
    public List<EleveResponse> findAll() { return eleveRepository.findAll().stream().map(this::toResponse).toList(); }

    @Transactional
    public EleveResponse create(EleveCreateRequest request) {
        Compte compte = compteRepository.findById(request.compteId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte introuvable."));
        Promotion promotion = promotionRepository.findById(request.promotionId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Promotion introuvable."));
        Eleve eleve = new Eleve(); eleve.setCompte(compte); eleve.setPromotion(promotion);
        return toResponse(eleveRepository.save(eleve));
    }

    private EleveResponse toResponse(Eleve e) {
        Compte c = e.getCompte(); Promotion p = e.getPromotion();
        return new EleveResponse(e.getId(), c.getId(), c.getNom(), c.getPrenom(), c.getMail(), p.getId(), p.getNom());
    }
}
