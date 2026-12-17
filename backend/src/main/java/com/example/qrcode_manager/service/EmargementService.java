package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.CoursResponse;
import com.example.qrcode_manager.dto.DemandeSignatureResponse;
import com.example.qrcode_manager.dto.EmargementEtudiantResponse;
import com.example.qrcode_manager.dto.IdentiteResponse;
import com.example.qrcode_manager.dto.LigneEmargementResponse;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Cours;
import com.example.qrcode_manager.entity.Eleve;
import com.example.qrcode_manager.entity.Emargement;
import com.example.qrcode_manager.entity.EmargementEleve;
import com.example.qrcode_manager.repository.EleveRepository;
import com.example.qrcode_manager.repository.EmargementEleveRepository;
import com.example.qrcode_manager.repository.EmargementRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Feuille d'émargement d'un cours (ADR 0009, routes dans docs/api.md).
 *
 * <p>Déroulé côté formateur : ouvrir la feuille (une ligne par élève de la promo, tous absents : liste
 * figée) → pointer les présents → envoyer la demande de signature → suivre les signatures → valider
 * (les présents qui n'ont pas signé passent absents, puis la feuille est figée). Côté élève : voir les
 * signatures attendues, signer.
 *
 * <p>Droits : le rôle est vérifié par SecurityConfig, la propriété ici, toujours à partir du compte du
 * jeton. Ordre des refus : ressource inexistante (404), puis ressource d'un autre (403), puis état de la
 * feuille (409). Toute écriture verrouille d'abord la feuille ({@code select … for update}) : deux
 * écritures simultanées sur une même feuille passent l'une après l'autre.
 */
@Service
public class EmargementService {
    static final String PRESENT = "PRESENT";
    static final String ABSENT = "ABSENT";
    private static final Set<String> STATUTS = Set.of(PRESENT, ABSENT);

    private final EmargementRepository emargementRepository;
    private final EmargementEleveRepository ligneRepository;
    private final EleveRepository eleveRepository;
    private final CoursService coursService;
    private final Clock clock;
    private final EntityManager entityManager;
    private final EmailService emailService;

    public EmargementService(EmargementRepository emargementRepository, EmargementEleveRepository ligneRepository,
                             EleveRepository eleveRepository, CoursService coursService, Clock clock,
                             EntityManager entityManager, EmailService emailService) {
        this.emargementRepository = emargementRepository; this.ligneRepository = ligneRepository;
        this.eleveRepository = eleveRepository; this.coursService = coursService; this.clock = clock;
        this.entityManager = entityManager;
        this.emailService = emailService;
    }

    // ------------------------------------------------------------------ formateur

    /**
     * Ouvre la feuille. À la première ouverture, une ligne « absent » est créée pour chaque élève de la
     * promo : c'est la liste figée, qui ne suit plus les changements de promo. Ensuite, rouvre simplement.
     * 409 si la feuille est validée.
     */
    @Transactional
    public CoursResponse ouvrir(Long coursId, Long compteId) {
        Cours cours = coursService.verrouillerCoursDuFormateur(coursId, compteId);
        Emargement feuille = emargementRepository.verrouillerParCours(coursId).orElse(null);
        if (feuille == null) {
            feuille = new Emargement();
            feuille.setCours(cours);
            feuille.setDateCreation(maintenant());
            feuille = emargementRepository.save(feuille);
            for (Eleve eleve : eleveRepository.findByPromotion_IdOrderByIdAsc(cours.getPromotion().getId())) {
                EmargementEleve ligne = new EmargementEleve();
                ligne.setEmargement(feuille);
                ligne.setEleve(eleve);
                ligneRepository.save(ligne);
            }
        } else {
            refuserSiValidee(feuille, "Une feuille validée ne peut plus être rouverte.");
            feuille.setOuverte(true);
        }
        return coursService.toResponse(cours, feuille);
    }

    /** Suspend pointage et signature, sans valider. 409 si la feuille n'a jamais été ouverte ou est validée. */
    @Transactional
    public CoursResponse fermer(Long coursId, Long compteId) {
        Cours cours = coursService.coursDuFormateur(coursId, compteId);
        Emargement feuille = feuilleOuverteUneFois(coursId);
        refuserSiValidee(feuille, "Une feuille validée ne peut plus être fermée : elle l'est déjà.");
        feuille.setOuverte(false);
        return coursService.toResponse(cours, feuille);
    }

    /** Feuille complète, absents compris, triée par nom ; vide si elle n'a jamais été ouverte. */
    @Transactional(readOnly = true)
    public List<LigneEmargementResponse> lignes(Long coursId, Long compteId) {
        coursService.coursDuFormateur(coursId, compteId);
        return emargementRepository.findByCours_Id(coursId)
            .map(f -> ligneRepository.findDetailsByEmargementId(f.getId()).stream().map(EmargementService::versLigne).toList())
            .orElse(List.of());
    }

    /**
     * Pointage par le formateur : présent renseigne l'heure de présence (si elle ne l'est pas déjà), absent
     * l'efface. 400 statut inconnu, 404, 403, 409 feuille fermée ou validée, 409 présence déjà signée.
     */
    @Transactional
    public LigneEmargementResponse pointer(Long ligneId, String statut, Long compteId) {
        if (statut == null || !STATUTS.contains(statut)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Statut attendu : ABSENT ou PRESENT.");
        }
        EmargementEleve ligne = ligneRepository.findWithCoursById(ligneId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Émargement introuvable."));
        CoursService.verifierFormateur(ligne.getEmargement().getCours(), compteId);
        // Verrou pris après le contrôle de propriété : un formateur ne bloque jamais la feuille d'un autre.
        Emargement feuille = verrouillerEtRelire(ligne.getEmargement(), ligne);
        refuserSiNonModifiable(feuille);
        if (ABSENT.equals(statut)) {
            // Sans journal des corrections, repasser absent une ligne signée effacerait la preuve.
            if (ligne.estSignee()) {
                throw conflit("Une présence signée ne peut pas être annulée.");
            }
            ligne.setHeure(null);
        } else if (!ligne.estPresent()) {
            ligne.setHeure(maintenant());
        }
        return versLigne(ligne);
    }


    /**
     * Les élèves notés présents (et ceux pointés ensuite) peuvent signer depuis l'application.
     * 409 feuille fermée ou validée, 409 aucun élève présent.
     * Renvoyer la demande garde la première date.
     */
    @Transactional
    public CoursResponse demanderSignatures(Long coursId, Long compteId) {
        Cours cours = coursService.coursDuFormateur(coursId, compteId);

        Emargement feuille = emargementRepository.verrouillerParCours(coursId)
                .orElseThrow(() -> conflit(
                        "Ouvrez la feuille d'émargement avant de demander les signatures."
                ));

        if (!feuille.estModifiable()) {
            throw conflit(
                    "Ouvrez la feuille d'émargement avant de demander les signatures."
            );
        }

        // Récupération des lignes de la feuille
        List<EmargementEleve> lignes =
                ligneRepository.findByEmargement_Id(feuille.getId());

        // On conserve uniquement les élèves présents
        List<EmargementEleve> presents = lignes.stream()
                .filter(EmargementEleve::estPresent)
                .toList();

        if (presents.isEmpty()) {
            throw conflit("Notez au moins un élève présent.");
        }

        // Enregistrement de la date de première demande
        if (feuille.getSignatureDemandeeLe() == null) {
            feuille.setSignatureDemandeeLe(maintenant());
        }

        // Envoi d'un email à chaque élève présent
        for (EmargementEleve ligne : presents) {
            Compte compte = ligne.getEleve().getCompte();

            try {
                emailService.sendEmargementEmail(
                        compte.getMail(),
                        compte.getPrenom()
                );
            } catch (Exception e) {
                // Une erreur d'envoi ne doit pas empêcher les autres emails
                System.err.println(
                        "Erreur d'envoi de l'email à "
                                + compte.getMail()
                                + " : "
                                + e.getMessage()
                );
            }
        }

        return coursService.toResponse(cours, feuille);
    }


    /**
     * Valide la feuille, en une transaction : les présents qui n'ont pas signé passent absents, puis la
     * feuille est fermée et figée. 409 jamais ouverte ou déjà validée ; 409 signatures non demandées
     * alors que des élèves sont notés présents (ils passeraient tous absents, sans retour possible).
     */
    @Transactional
    public CoursResponse valider(Long coursId, Long compteId) {
        Cours cours = coursService.coursDuFormateur(coursId, compteId);
        Emargement feuille = feuilleOuverteUneFois(coursId);
        refuserSiValidee(feuille, "La feuille est déjà validée.");
        List<EmargementEleve> lignes = ligneRepository.findByEmargement_Id(feuille.getId());
        if (feuille.getSignatureDemandeeLe() == null && lignes.stream().anyMatch(EmargementEleve::estPresent)) {
            throw conflit("Demandez la signature aux présents avant de valider la feuille.");
        }
        for (EmargementEleve ligne : lignes) {
            if (ligne.estPresent() && !ligne.estSignee()) {
                ligne.setHeure(null);
            }
        }
        feuille.valider(maintenant());
        return coursService.toResponse(cours, feuille);
    }

    // ------------------------------------------------------------------ élève

    /** Signatures attendues : noté présent, demande envoyée, pas encore signé, feuille ouverte et non validée. */
    @Transactional(readOnly = true)
    public List<DemandeSignatureResponse> demandesDeSignature(Long compteId) {
        return ligneRepository.demandesDeSignature(compteId).stream()
            .map(l -> new DemandeSignatureResponse(CoursService.resume(l.getEmargement().getCours()),
                l.getEmargement().getSignatureDemandeeLe()))
            .toList();
    }

    /** La signature attendue de l'élève pour ce cours, avec les mêmes critères que {@link #demandesDeSignature}. */
    @Transactional(readOnly = true)
    public Optional<DemandeSignatureResponse> demandeDeSignature(Long coursId, Long compteId) {
        return demandesDeSignature(compteId).stream()
            .filter(d -> d.cours().id().equals(coursId))
            .findFirst();
    }

    /**
     * Signature depuis l'application. Contrôles dans l'ordre du contrat : 400 tracé invalide ; 403 pas de
     * ligne sur la feuille (cours inexistant, autre promo ou feuille jamais ouverte : rien n'est révélé) ;
     * 409 pas de demande, feuille fermée ou validée ; 403 pas noté présent ; 409 déjà signé.
     */
    @Transactional
    public LigneEmargementResponse signer(Long coursId, String trace, Long compteId) {
        String signature = TraceSignature.verifier(trace);
        Emargement feuille = emargementRepository.findByCours_Id(coursId).orElseThrow(EmargementService::pasInscrit);
        EmargementEleve ligne = ligneRepository.findByEmargement_IdAndEleve_Compte_Id(feuille.getId(), compteId)
            .orElseThrow(EmargementService::pasInscrit);
        // Verrou pris une fois l'élève reconnu sur la feuille : un élève d'une autre promo ne la bloque jamais.
        verrouillerEtRelire(feuille, ligne);
        if (feuille.getSignatureDemandeeLe() == null || !feuille.estModifiable()) {
            throw conflit("Le formateur n'attend pas de signature pour ce cours.");
        }
        if (!ligne.estPresent()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Le formateur ne vous a pas noté présent à ce cours.");
        }
        if (ligne.estSignee()) {
            throw conflit("Votre signature est déjà enregistrée.");
        }
        ligne.signer(signature, maintenant());
        return versLigne(ligne);
    }

    /** Historique de l'élève : une ligne par feuille où il figure, du cours le plus ancien au plus récent. */
    @Transactional(readOnly = true)
    public List<EmargementEtudiantResponse> historique(Long compteId) {
        return ligneRepository.historique(compteId).stream()
            .map(l -> new EmargementEtudiantResponse(l.getId(), CoursService.resume(l.getEmargement().getCours()),
                statut(l), l.getSigneLe()))
            .toList();
    }

    // ------------------------------------------------------------------ outils

    /**
     * Verrouille une feuille déjà chargée ({@code select … for update}) puis relit sa ligne : l'état lu avant
     * le verrou peut être périmé. Une requête de verrouillage ne suffirait pas : elle renverrait l'instance
     * déjà en mémoire sans la relire. Et Hibernate réécrit toutes les colonnes d'une ligne modifiée : sans
     * relecture, repasser absent un élève qui vient de signer effacerait sa signature.
     * Toutes les écritures sur les lignes d'une feuille se font sous ce verrou.
     */
    private Emargement verrouillerEtRelire(Emargement feuille, EmargementEleve ligne) {
        entityManager.refresh(feuille, LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(ligne);
        return feuille;
    }

    /** La feuille du cours, verrouillée ; 409 si elle n'a jamais été ouverte. */
    private Emargement feuilleOuverteUneFois(Long coursId) {
        return emargementRepository.verrouillerParCours(coursId)
            .orElseThrow(() -> conflit("La feuille d'émargement n'a jamais été ouverte."));
    }

    private static void refuserSiValidee(Emargement feuille, String detail) {
        if (feuille.estValidee()) {
            throw conflit(detail);
        }
    }

    private static void refuserSiNonModifiable(Emargement feuille) {
        if (!feuille.estModifiable()) {
            throw conflit(feuille.estValidee()
                ? "La feuille est validée : elle ne peut plus être modifiée."
                : "La feuille est fermée : rouvrez-la pour pointer.");
        }
    }

    /**
     * Maintenant, à la microseconde : la précision de timestamptz. Sans cela, la réponse d'une action
     * (valeur en mémoire, à la nanoseconde) et les lectures suivantes (valeur relue en base) donneraient
     * deux dates différentes pour le même instant.
     */
    private OffsetDateTime maintenant() {
        return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    private static ResponseStatusException conflit(String detail) {
        return new ResponseStatusException(HttpStatus.CONFLICT, detail);
    }

    private static ResponseStatusException pasInscrit() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "Vous n'êtes pas inscrit à ce cours.");
    }

    private static String statut(EmargementEleve ligne) {
        return ligne.estPresent() ? PRESENT : ABSENT;
    }

    private static LigneEmargementResponse versLigne(EmargementEleve ligne) {
        Compte compte = ligne.getEleve().getCompte();
        return new LigneEmargementResponse(ligne.getId(), new IdentiteResponse(compte.getId(), compte.getNom(), compte.getPrenom()),
            statut(ligne), ligne.getHeure(), ligne.getSigneLe(), ligne.getSignature());
    }
}
