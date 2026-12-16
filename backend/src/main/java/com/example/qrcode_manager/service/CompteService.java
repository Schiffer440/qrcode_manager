package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.CompteCreateRequest;
import com.example.qrcode_manager.dto.CompteResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.repository.CompteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Comptes de connexion. Les formateurs et les élèves sont créés par {@link ProfService} et
 * {@link EleveService}, qui passent par {@link #creer} et {@link #modifier} : les règles du mail
 * (unique sans tenir compte de la casse, enregistré en minuscules) et du mot de passe (haché par
 * BCrypt, jamais stocké en clair, ADR 0011) sont ainsi au même endroit.
 */
@Service
public class CompteService {
    static final String MAIL_DEJA_UTILISE = "Cette adresse mail est déjà utilisée par un autre compte.";

    private final CompteRepository repository;
    private final PasswordEncoder passwordEncoder;

    public CompteService(CompteRepository repository, PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public CompteResponse create(CompteCreateRequest request) {
        return toResponse(creer(request.role().trim().toUpperCase(Locale.ROOT), request.nom(), request.prenom(),
            request.mail(), request.motDePasse()));
    }

    @Transactional(readOnly = true)
    public List<CompteResponse> findAll() {
        return repository.findAll().stream().map(this::toResponse).toList();
    }

    /**
     * Crée et enregistre un compte.
     *
     * @throws ResponseStatusException 409 si le mail est déjà pris, 400 si le mot de passe dépasse ce que BCrypt accepte
     */
    @Transactional
    public Compte creer(String role, String nom, String prenom, String mail, String motDePasse) {
        String mailNormalise = normaliserMail(mail);
        if (repository.existsByMailIgnoreCase(mailNormalise)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MAIL_DEJA_UTILISE);
        }
        Compte compte = new Compte();
        compte.setRole(role);
        compte.setNom(nom.trim());
        compte.setPrenom(prenom.trim());
        compte.setMail(mailNormalise);
        compte.setPasswordHash(hacher(motDePasse));
        return repository.save(compte);
    }

    /**
     * Modifie l'identité d'un compte. Le rôle ne change jamais.
     *
     * @param motDePasse nouveau mot de passe, ou null pour garder l'actuel
     * @throws ResponseStatusException 409 si le mail est pris par un autre compte, 400 si le mot de passe est trop long
     */
    @Transactional
    public void modifier(Compte compte, String nom, String prenom, String mail, String motDePasse) {
        String mailNormalise = normaliserMail(mail);
        if (repository.existsByMailIgnoreCaseAndIdNot(mailNormalise, compte.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MAIL_DEJA_UTILISE);
        }
        compte.setNom(nom.trim());
        compte.setPrenom(prenom.trim());
        compte.setMail(mailNormalise);
        if (motDePasse != null) {
            compte.setPasswordHash(hacher(motDePasse));
        }
    }

    /** Vrai si le mail est déjà pris (sans tenir compte de la casse ni des espaces autour). */
    @Transactional(readOnly = true)
    public boolean mailUtilise(String mail) {
        return repository.existsByMailIgnoreCase(normaliserMail(mail));
    }

    /** Mail tel qu'il est enregistré : sans espaces autour, en minuscules. */
    public static String normaliserMail(String mail) {
        return mail.trim().toLowerCase(Locale.ROOT);
    }

    /** Le mot de passe arrive en clair (dans HTTPS) et n'est stocké que haché, par BCrypt (ADR 0011). */
    private String hacher(String motDePasse) {
        // BCrypt n'utilise que 72 octets : au-delà, il lèverait une erreur (500). Les accents comptent double.
        if (motDePasse.getBytes(StandardCharsets.UTF_8).length > AuthService.TAILLE_MAX_MOT_DE_PASSE_OCTETS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le mot de passe est trop long.");
        }
        return passwordEncoder.encode(motDePasse);
    }

    private CompteResponse toResponse(Compte c) {
        return new CompteResponse(c.getId(), c.getRole(), c.getNom(), c.getPrenom(), c.getMail());
    }
}
