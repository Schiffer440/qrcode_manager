package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.CompteCreateRequest;
import com.example.qrcode_manager.dto.CompteResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.repository.CompteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@Service
public class CompteService {

    private final CompteRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    public CompteService(
            CompteRepository repository,
            PasswordEncoder passwordEncoder,
            EmailService emailService
    ) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    public CompteResponse create(CompteCreateRequest request) {

        if (repository.existsByMailIgnoreCase(request.mail().trim())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cette adresse mail existe déjà."
            );
        }

        if (request.motDePasse().getBytes(StandardCharsets.UTF_8).length
                > AuthService.TAILLE_MAX_MOT_DE_PASSE_OCTETS) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le mot de passe est trop long."
            );
        }

        Compte compte = new Compte();

        compte.setRole(request.role().trim().toUpperCase(Locale.ROOT));
        compte.setNom(request.nom().trim());
        compte.setPrenom(request.prenom().trim());
        compte.setMail(request.mail().trim().toLowerCase(Locale.ROOT));

        compte.setPasswordHash(
                passwordEncoder.encode(request.motDePasse())
        );

        // 1. Enregistrement du compte
        Compte compteEnregistre = repository.save(compte);

        // 2. Envoi de l'email de bienvenue
        try {
            emailService.sendWelcomeEmail(
                    compteEnregistre.getMail(),
                    compteEnregistre.getPrenom()
            );
        } catch (Exception e) {
            // L'échec de l'email ne bloque pas la création du compte
            System.err.println(
                    "Erreur envoi email : " + e.getMessage()
            );
        }

        // 3. Retour du compte créé
        return toResponse(compteEnregistre);
    }

    public List<CompteResponse> findAll() {
        return repository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private CompteResponse toResponse(Compte c) {
        return new CompteResponse(
                c.getId(),
                c.getRole(),
                c.getNom(),
                c.getPrenom(),
                c.getMail()
        );
    }
}
