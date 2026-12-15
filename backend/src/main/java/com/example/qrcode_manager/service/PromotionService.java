package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.PromotionRequest;
import com.example.qrcode_manager.dto.PromotionResponse;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.repository.PromotionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class PromotionService {
    private final PromotionRepository repository;
    public PromotionService(PromotionRepository repository) { this.repository = repository; }

    @Transactional(readOnly = true)
    public List<PromotionResponse> findAll() { return repository.findAll().stream().map(this::toResponse).toList(); }

    @Transactional
    public PromotionResponse create(PromotionRequest request) {
        Promotion p = new Promotion(); p.setNom(request.nom().trim());
        return toResponse(repository.save(p));
    }

    @Transactional
    public PromotionResponse update(Long id, PromotionRequest request) {
        Promotion p = repository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Promotion introuvable."));
        p.setNom(request.nom().trim()); return toResponse(p);
    }

    @Transactional
    public void delete(Long id) {
        Promotion p = repository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Promotion introuvable."));
        repository.delete(p);
    }

    private PromotionResponse toResponse(Promotion p) { return new PromotionResponse(p.getId(), p.getNom()); }
}
