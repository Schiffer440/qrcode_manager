package com.example.qrcode_manager.service;

import com.example.qrcode_manager.config.CompteConnecte;
import com.example.qrcode_manager.dto.CoursRequest;
import com.example.qrcode_manager.dto.CoursResponse;
import com.example.qrcode_manager.dto.CoursResumeResponse;
import com.example.qrcode_manager.dto.IdentiteResponse;
import com.example.qrcode_manager.dto.PromotionResponse;
import com.example.qrcode_manager.dto.SalleResponse;
import com.example.qrcode_manager.entity.*;
import com.example.qrcode_manager.repository.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cours. Les droits sont vérifiés ici, à partir du compte du jeton (ADR 0011) : un formateur ne voit que
 * ses cours, un étudiant que ceux de sa promo. La planification (création, modification, suppression) est
 * réservée à l'administration par SecurityConfig (ADR 0013).
 *
 * <p>Le contrat parle en instants ISO ({@code debut}, {@code fin}) ; la base stocke le jour et les heures
 * à Paris ({@code jour}, {@code heure_debut}, {@code heure_fin}). La conversion se fait ici seulement.
 */
@Service
public class CoursService {
    /** Fuseau du centre de formation : « jour » et heures d'un cours s'entendent à Paris. */
    public static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private final CoursRepository coursRepository;
    private final PromotionRepository promotionRepository;
    private final ProfRepository profRepository;
    private final SalleRepository salleRepository;
    private final EleveRepository eleveRepository;
    private final EmargementRepository emargementRepository;

    public CoursService(CoursRepository coursRepository, PromotionRepository promotionRepository, ProfRepository profRepository,
                        SalleRepository salleRepository, EleveRepository eleveRepository, EmargementRepository emargementRepository) {
        this.coursRepository = coursRepository; this.promotionRepository = promotionRepository; this.profRepository = profRepository;
        this.salleRepository = salleRepository; this.eleveRepository = eleveRepository; this.emargementRepository = emargementRepository;
    }

    /**
     * Cours visibles par le compte, du plus ancien au plus récent : ceux du formateur, ceux de la promo
     * de l'étudiant, ou tous pour l'administration.
     *
     * @param jour seulement ceux de ce jour (heure de Paris, comme cours.jour), ou null pour tous
     */
    @Transactional(readOnly = true)
    public List<CoursResponse> findAll(CompteConnecte compte, LocalDate jour) {
        List<Cours> cours = switch (compte.role()) {
            case CompteConnecte.PROF -> coursRepository.findByProf_Compte_IdOrderByJourAscHeureDebutAsc(compte.id());
            case CompteConnecte.ETUDIANT -> eleveRepository.findFirstByCompte_Id(compte.id())
                .map(e -> coursRepository.findByPromotion_IdOrderByJourAscHeureDebutAsc(e.getPromotion().getId()))
                .orElse(List.of());
            case CompteConnecte.ADMIN -> coursRepository.findAllByOrderByJourAscHeureDebutAsc();
            default -> List.of();
        };
        List<Cours> retenus = cours.stream().filter(c -> jour == null || jour.equals(c.getJour())).toList();
        if (retenus.isEmpty()) {
            return List.of();
        }
        // Feuilles de tous les cours en une requête, plutôt qu'une par cours.
        Map<Long, Emargement> feuilles = emargementRepository.findByCours_IdIn(retenus.stream().map(Cours::getId).toList())
            .stream().collect(Collectors.toMap(e -> e.getCours().getId(), Function.identity()));
        return retenus.stream().map(c -> toResponse(c, feuilles.get(c.getId()))).toList();
    }

    /** Un cours : à son formateur, ou à l'administration ; 403 pour tout autre compte. */
    @Transactional(readOnly = true)
    public CoursResponse findById(Long id, CompteConnecte compte) {
        Cours cours = getCours(id);
        if (!compte.est(CompteConnecte.ADMIN)) {
            verifierFormateur(cours, compte.id());
        }
        return toResponse(cours);
    }

    /** Planifie un cours (administration). 400 saisie invalide, 409 créneau déjà pris. */
    @Transactional
    public CoursResponse create(CoursRequest request) {
        Cours cours = new Cours();
        appliquer(cours, request);
        return toResponse(coursRepository.save(cours), null);
    }

    /** Modifie un cours (administration). 404, 409 feuille déjà ouverte, puis comme la création. */
    @Transactional
    public CoursResponse update(Long id, CoursRequest request) {
        Cours cours = verrouillerCours(id);
        verifierFeuilleJamaisOuverte(cours);
        appliquer(cours, request);
        return toResponse(cours, null);
    }

    /** Supprime un cours (administration). 404, 409 feuille déjà ouverte. */
    @Transactional
    public void delete(Long id) {
        Cours cours = verrouillerCours(id);
        verifierFeuilleJamaisOuverte(cours);
        coursRepository.delete(cours);
    }

    /** Le cours, s'il existe (404) et appartient au formateur connecté (403). */
    @Transactional(readOnly = true)
    public Cours coursDuFormateur(Long coursId, Long compteId) {
        Cours cours = getCours(coursId);
        verifierFormateur(cours, compteId);
        return cours;
    }

    /**
     * Comme {@link #coursDuFormateur}, mais le cours reste verrouillé jusqu'à la fin de la transaction :
     * la première ouverture de sa feuille ne croise ni une autre ouverture, ni une modification du cours.
     */
    @Transactional
    public Cours verrouillerCoursDuFormateur(Long coursId, Long compteId) {
        Cours cours = verrouillerCours(coursId);
        verifierFormateur(cours, compteId);
        return cours;
    }

    /** 403 si le cours n'est pas celui du formateur dont le compte a cet id. */
    static void verifierFormateur(Cours cours, Long compteId) {
        if (!cours.getProf().getCompte().getId().equals(compteId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ce cours n'est pas le vôtre.");
        }
    }

    /** Une feuille ouverte fait du cours une preuve de présence : il ne change plus (ADR 0013). */
    private void verifierFeuilleJamaisOuverte(Cours cours) {
        if (emargementRepository.existsByCours_Id(cours.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La feuille d'émargement de ce cours a déjà été ouverte : il ne peut plus être modifié ni supprimé.");
        }
    }

    /**
     * Vérifie la saisie puis l'applique au cours. Ordre : horaires (400), promo, salle et formateur
     * inconnus (400), créneau déjà pris (409).
     *
     * <p>Promo, salle et fiche du formateur sont verrouillées, toujours dans cet ordre, avant de chercher
     * les chevauchements : deux plannings simultanés qui se disputent l'une d'elles passent l'un après
     * l'autre, et le second voit le premier.
     */
    private void appliquer(Cours cours, CoursRequest request) {
        ZonedDateTime debut = request.debut().atZoneSameInstant(PARIS).truncatedTo(ChronoUnit.MINUTES);
        ZonedDateTime fin = request.fin().atZoneSameInstant(PARIS).truncatedTo(ChronoUnit.MINUTES);
        if (!debut.toLocalDate().equals(fin.toLocalDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le cours doit commencer et finir le même jour.");
        }
        if (!fin.isAfter(debut)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'heure de fin doit être après l'heure de début.");
        }
        Promotion promotion = promotionRepository.verrouiller(request.promotionId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Promotion inconnue."));
        Salle salle = salleRepository.verrouiller(request.salleId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Salle inconnue."));
        Prof prof = profRepository.verrouillerParCompte(request.profId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Formateur inconnu."));

        LocalDate jour = debut.toLocalDate();
        LocalTime heureDebut = debut.toLocalTime();
        LocalTime heureFin = fin.toLocalTime();
        Long exclu = cours.getId() == null ? 0L : cours.getId();
        List<Cours> occupes = coursRepository.chevauchements(jour, heureDebut, heureFin, salle.getId(), prof.getId(),
            promotion.getId(), exclu);
        if (!occupes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, messageConflit(occupes, salle, prof, promotion));
        }

        cours.setNomCours(request.nomCours().trim());
        cours.setJour(jour);
        cours.setHeureDebut(heureDebut);
        cours.setHeureFin(heureFin);
        cours.setPromotion(promotion);
        cours.setSalle(salle);
        cours.setProf(prof);
    }

    /** Message du premier conflit, dans cet ordre : salle, formateur, promo (docs/api.md). */
    static String messageConflit(List<Cours> occupes, Salle salle, Prof prof, Promotion promotion) {
        for (Cours autre : occupes) {
            if (autre.getSalle().getId().equals(salle.getId())) {
                return "La salle " + salle.getNumero() + " est déjà occupée " + creneau(autre) + ".";
            }
        }
        for (Cours autre : occupes) {
            if (autre.getProf().getId().equals(prof.getId())) {
                Compte compte = prof.getCompte();
                return compte.getPrenom() + " " + compte.getNom() + " a déjà un cours " + creneau(autre) + ".";
            }
        }
        Cours autre = occupes.getFirst();
        return "La promo " + promotion.getNom() + " a déjà un cours " + creneau(autre) + ".";
    }

    /** « de 9 h 00 à 12 h 00 (Architecture logicielle) ». */
    private static String creneau(Cours c) {
        return "de " + heure(c.getHeureDebut()) + " à " + heure(c.getHeureFin()) + " (" + c.getNomCours() + ")";
    }

    /** Heure au format typographique français, comme le front : « 9 h 00 ». */
    static String heure(LocalTime t) {
        return t.getHour() + " h " + String.format("%02d", t.getMinute());
    }

    private Cours getCours(Long id) { return coursRepository.findById(id).orElseThrow(CoursService::introuvable); }

    /**
     * Le cours, verrouillé : une modification ou une suppression par l'administration et l'ouverture de sa
     * feuille passent l'une après l'autre, et la seconde voit si la feuille a été ouverte entre-temps.
     */
    private Cours verrouillerCours(Long id) { return coursRepository.verrouiller(id).orElseThrow(CoursService::introuvable); }

    private static ResponseStatusException introuvable() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Cours introuvable."); }

    private CoursResponse toResponse(Cours c) {
        return toResponse(c, emargementRepository.findByCours_Id(c.getId()).orElse(null));
    }

    /**
     * Le cours et l'état de sa feuille, sous la forme du contrat.
     *
     * @param feuille feuille d'émargement du cours, ou null si elle n'a jamais été ouverte
     */
    CoursResponse toResponse(Cours c, Emargement feuille) {
        Compte profCompte = c.getProf().getCompte();
        return new CoursResponse(
            c.getId(),
            c.getNomCours(),
            instantParis(c.getJour(), c.getHeureDebut()),
            instantParis(c.getJour(), c.getHeureFin()),
            new PromotionResponse(c.getPromotion().getId(), c.getPromotion().getNom()),
            new IdentiteResponse(profCompte.getId(), profCompte.getNom(), profCompte.getPrenom()),
            new SalleResponse(c.getSalle().getId(), c.getSalle().getNumero()),
            feuille != null && feuille.estModifiable(),
            feuille == null ? null : feuille.getDateCreation(),
            feuille == null ? null : feuille.getSignatureDemandeeLe(),
            feuille == null ? null : feuille.getValideeLe());
    }

    /** Le cours cité dans une autre ressource : demande de signature, historique d'un élève. */
    static CoursResumeResponse resume(Cours c) {
        return new CoursResumeResponse(c.getId(), c.getNomCours(),
            instantParis(c.getJour(), c.getHeureDebut()), instantParis(c.getJour(), c.getHeureFin()));
    }

    /** Instant d'un jour et d'une heure à Paris, avec le décalage de ce jour-là (+01:00 l'hiver, +02:00 l'été). */
    static OffsetDateTime instantParis(LocalDate jour, LocalTime heure) {
        return ZonedDateTime.of(jour, heure, PARIS).toOffsetDateTime();
    }
}
