package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.ProfCreateRequest;
import com.example.qrcode_manager.dto.ProfResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.ProfRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class ProfService {
    private final ProfRepository profRepository;
    private final CompteRepository compteRepository;
    public ProfService(ProfRepository profRepository, CompteRepository compteRepository) { this.profRepository = profRepository; this.compteRepository = compteRepository; }

    @Transactional(readOnly = true)
    public List<ProfResponse> findAll() { return profRepository.findAll().stream().map(this::toResponse).toList(); }

    @Transactional
    public ProfResponse create(ProfCreateRequest request) {
        Compte compte = compteRepository.findById(request.compteId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte introuvable."));
        Prof prof = new Prof(); prof.setCompte(compte); return toResponse(profRepository.save(prof));
    }

    private ProfResponse toResponse(Prof p) {
        Compte c = p.getCompte();
        return new ProfResponse(p.getId(), c.getId(), c.getNom(), c.getPrenom(), c.getMail());
    }
}
