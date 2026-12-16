package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.EmargementEleveResponse;
import com.example.qrcode_manager.dto.EmargementResponse;
import com.example.qrcode_manager.entity.*;
import com.example.qrcode_manager.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class EmargementService {
    private final EmargementRepository emargementRepository;
    private final EmargementEleveRepository ligneRepository;
    private final CoursRepository coursRepository;
    private final EleveRepository eleveRepository;

    public EmargementService(EmargementRepository emargementRepository, EmargementEleveRepository ligneRepository, CoursRepository coursRepository, EleveRepository eleveRepository) {
        this.emargementRepository = emargementRepository; this.ligneRepository = ligneRepository; this.coursRepository = coursRepository; this.eleveRepository = eleveRepository;
    }

    /**
     * Cree la feuille unique du cours et pre-cree une ligne pour chaque eleve de sa promotion.
     * Reserve au formateur du cours (403 sinon).
     */
    @Transactional
    public EmargementResponse createOrGetForCours(Long coursId, Long compteId) {
        Cours cours = coursRepository.findById(coursId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cours introuvable."));
        CoursService.verifierFormateur(cours, compteId);
        Emargement emargement = emargementRepository.findByCours_Id(coursId).orElseGet(() -> {
            Emargement nouveau = new Emargement();
            nouveau.setCours(cours);
            nouveau.setDateCreation(OffsetDateTime.now(ZoneOffset.UTC));
            nouveau.setValide(false);
            return emargementRepository.save(nouveau);
        });

        List<Eleve> eleves = eleveRepository.findByPromotion_IdOrderByIdAsc(cours.getPromotion().getId());
        Set<Long> dejaAjoutes = new HashSet<>();
        for (EmargementEleve ligne : ligneRepository.findByEmargement_Id(emargement.getId())) {
            dejaAjoutes.add(ligne.getEleve().getId());
        }
        for (Eleve eleve : eleves) {
            if (!dejaAjoutes.contains(eleve.getId())) {
                EmargementEleve ligne = new EmargementEleve();
                ligne.setEmargement(emargement);
                ligne.setEleve(eleve);
                ligne.setSigne(false);
                ligne.setHeure(null);
                ligneRepository.save(ligne);
            }
        }
        return toResponse(emargement);
    }

    @Transactional(readOnly = true)
    public EmargementResponse findByCours(Long coursId, Long compteId) {
        Cours cours = coursRepository.findById(coursId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cours introuvable."));
        CoursService.verifierFormateur(cours, compteId);
        Emargement emargement = emargementRepository.findByCours_Id(coursId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Aucune feuille d'émargement pour ce cours."));
        return toResponse(emargement);
    }

    @Transactional(readOnly = true)
    public List<EmargementEleveResponse> findEleves(Long emargementId, Long compteId) {
        CoursService.verifierFormateur(ensureEmargementExists(emargementId).getCours(), compteId);
        return ligneRepository.findDetailsByEmargementId(emargementId).stream().map(this::toLigneResponse).toList();
    }

    @Transactional
    public EmargementEleveResponse signer(Long emargementId, Long eleveId, Long compteId) {
        Emargement emargement = ensureEmargementExists(emargementId);
        // L'eleve de l'URL doit etre celui du jeton : sinon, un etudiant signerait a la place d'un autre.
        boolean sonPropreCompte = eleveRepository.findById(eleveId)
            .map(e -> e.getCompte().getId().equals(compteId))
            .orElse(false);
        if (!sonPropreCompte) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous ne pouvez signer que pour vous-même.");
        }
        if (Boolean.TRUE.equals(emargement.getValide())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette feuille d'émargement est clôturée.");
        }
        EmargementEleve ligne = ligneRepository.findByEmargement_IdAndEleve_Id(emargementId, eleveId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cet élève n'est pas inscrit sur cette feuille d'émargement."));
        if (!Boolean.TRUE.equals(ligne.getSigne())) {
            ligne.setSigne(true);
            ligne.setHeure(OffsetDateTime.now(ZoneOffset.UTC));
        }
        return toLigneResponse(ligne);
    }

    @Transactional
    public EmargementResponse cloturer(Long emargementId, Long compteId) {
        Emargement emargement = ensureEmargementExists(emargementId);
        CoursService.verifierFormateur(emargement.getCours(), compteId);
        emargement.setValide(true);
        return toResponse(emargement);
    }

    private Emargement ensureEmargementExists(Long id) {
        return emargementRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Émargement introuvable."));
    }

    private EmargementResponse toResponse(Emargement e) {
        List<EmargementEleve> lignes = ligneRepository.findByEmargement_Id(e.getId());
        long signes = lignes.stream().filter(l -> Boolean.TRUE.equals(l.getSigne())).count();
        return new EmargementResponse(e.getId(), e.getCours().getId(), e.getDateCreation(), e.getValide(), lignes.size(), signes);
    }

    private EmargementEleveResponse toLigneResponse(EmargementEleve ligne) {
        Compte compte = ligne.getEleve().getCompte();
        return new EmargementEleveResponse(ligne.getId(), ligne.getEleve().getId(), compte.getNom(), compte.getPrenom(), compte.getMail(), ligne.getHeure(), ligne.getSigne());
    }
}
