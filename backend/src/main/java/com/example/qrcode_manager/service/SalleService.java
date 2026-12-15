package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.SalleRequest;
import com.example.qrcode_manager.dto.SalleResponse;
import com.example.qrcode_manager.entity.Salle;
import com.example.qrcode_manager.repository.SalleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class SalleService {
    private final SalleRepository repository;
    public SalleService(SalleRepository repository) { this.repository = repository; }

    @Transactional(readOnly = true)
    public List<SalleResponse> findAll() { return repository.findAll().stream().map(this::toResponse).toList(); }

    @Transactional
    public SalleResponse create(SalleRequest request) { Salle s = new Salle(); s.setNumero(request.numero()); return toResponse(repository.save(s)); }

    @Transactional
    public SalleResponse update(Long id, SalleRequest request) {
        Salle s = repository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Salle introuvable."));
        s.setNumero(request.numero()); return toResponse(s);
    }

    @Transactional
    public void delete(Long id) {
        Salle s = repository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Salle introuvable."));
        repository.delete(s);
    }

    private SalleResponse toResponse(Salle s) { return new SalleResponse(s.getId(), s.getNumero()); }
}
