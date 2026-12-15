package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.CompteCreateRequest;
import com.example.qrcode_manager.dto.CompteResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.repository.CompteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@Service
public class CompteService {
    private final CompteRepository repository;
    public CompteService(CompteRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public CompteResponse create(CompteCreateRequest request) {
        if (repository.existsByMailIgnoreCase(request.mail())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette adresse mail existe déjà.");
        }
        Compte compte = new Compte();
        compte.setRole(request.role().trim().toUpperCase());
        compte.setNom(request.nom().trim());
        compte.setPrenom(request.prenom().trim());
        compte.setMail(request.mail().trim().toLowerCase());
        // La valeur reçue est stockée telle quelle (le front envoie déjà sa valeur hachée).
        compte.setPasswordHash(request.motDePasse());
        return toResponse(repository.save(compte));
    }

    @Transactional(readOnly = true)
    public List<CompteResponse> findAll() {
        return repository.findAll().stream().map(this::toResponse).toList();
    }

    private CompteResponse toResponse(Compte c) {
        return new CompteResponse(c.getId(), c.getRole(), c.getNom(), c.getPrenom(), c.getMail());
    }
}
