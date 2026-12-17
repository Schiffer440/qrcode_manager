package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.ProfCreateRequest;
import com.example.qrcode_manager.dto.ProfResponse;
import com.example.qrcode_manager.dto.ProfUpdateRequest;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Prof;
import com.example.qrcode_manager.repository.CompteRepository;
import com.example.qrcode_manager.repository.CoursRepository;
import com.example.qrcode_manager.repository.ProfRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.Comparator;
import java.util.List;

/**
 * Formateurs. Un formateur est désigné par l'id de son compte (comme {@code Cours.prof.id} dans
 * le contrat) ; son compte et sa fiche sont créés et supprimés ensemble, dans une transaction.
 */
@Service
public class ProfService {
    static final String ROLE = "PROF";

    private final ProfRepository profRepository;
    private final CompteRepository compteRepository;
    private final CoursRepository coursRepository;
    private final CompteService compteService;

    public ProfService(ProfRepository profRepository, CompteRepository compteRepository,
                       CoursRepository coursRepository, CompteService compteService) {
        this.profRepository = profRepository;
        this.compteRepository = compteRepository;
        this.coursRepository = coursRepository;
        this.compteService = compteService;
    }

    /** Tous les formateurs, par nom puis prénom. */
    @Transactional(readOnly = true)
    public List<ProfResponse> findAll() {
        Comparator<String> ordre = OrdreAlphabetique.francais();
        return profRepository.findAllBy().stream()
            .map(ProfService::toResponse)
            .sorted(Comparator.comparing(ProfResponse::nom, ordre).thenComparing(ProfResponse::prenom, ordre))
            .toList();
    }

    @Transactional
    public ProfResponse create(ProfCreateRequest request) {
        Compte compte = compteService.creer(ROLE, request.nom(), request.prenom(), request.mail(), request.motDePasse());
        Prof prof = new Prof();
        prof.setCompte(compte);
        return toResponse(profRepository.save(prof));
    }

    @Transactional
    public ProfResponse update(Long compteId, ProfUpdateRequest request) {
        Prof prof = trouver(compteId);
        compteService.modifier(prof.getCompte(), request.nom(), request.prenom(), request.mail(), request.motDePasse());
        return toResponse(prof);
    }

    /**
     * Supprime le formateur et son compte : son jeton de connexion est refusé dès la requête suivante.
     * Refusé (409) s'il a des cours, passés ou à venir : leurs feuilles d'émargement doivent garder leur formateur.
     */
    @Transactional
    public void delete(Long compteId) {
        Prof prof = trouver(compteId);
        if (coursRepository.existsByProf_Id(prof.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Des cours sont attribués à ce formateur : il ne peut pas être supprimé.");
        }
        profRepository.delete(prof);
        compteRepository.delete(prof.getCompte());
    }

    /**
     * Fiche du formateur dont le compte a cet id ; 404 aussi si le compte n'est pas celui d'un formateur,
     * même s'il a une fiche par erreur : /profs ne doit jamais modifier un compte ADMIN.
     */
    private Prof trouver(Long compteId) {
        return profRepository.findByCompte_IdAndCompte_Role(compteId, ROLE)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Formateur introuvable."));
    }

    private static ProfResponse toResponse(Prof p) {
        Compte c = p.getCompte();
        return new ProfResponse(c.getId(), c.getNom(), c.getPrenom(), c.getMail());
    }
}
