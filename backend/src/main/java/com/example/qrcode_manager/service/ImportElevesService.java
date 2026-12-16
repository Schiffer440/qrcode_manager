package com.example.qrcode_manager.service;

import com.example.qrcode_manager.dto.EleveImporteResponse;
import com.example.qrcode_manager.dto.EleveResponse;
import com.example.qrcode_manager.dto.LimitesSaisie;
import com.example.qrcode_manager.entity.Compte;
import com.example.qrcode_manager.entity.Promotion;
import com.example.qrcode_manager.exception.ImportInvalideException;
import com.example.qrcode_manager.service.LecteurCsvEleves.ErreurLigne;
import com.example.qrcode_manager.service.LecteurCsvEleves.LigneEleve;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Import d'une promo entière à partir d'un fichier CSV (nom, prénom, mail ; format dans {@link LecteurCsvEleves}).
 *
 * <p><b>Tout ou rien</b> : chaque ligne est vérifiée avant toute création (mêmes règles que le
 * formulaire, mail unique dans le fichier et en base), et la moindre erreur refuse le fichier entier,
 * avec la liste des lignes à corriger. Un import à moitié fait obligerait l'administration à
 * retrouver qui a été créé avant de relancer.
 *
 * <p>Chaque élève reçoit un mot de passe provisoire généré, renvoyé une seule fois dans la réponse.
 */
@Service
public class ImportElevesService {
    /**
     * Élèves par fichier. Le hachage BCrypt prend environ 80 ms par mot de passe :
     * 100 élèves, c'est déjà une dizaine de secondes d'attente.
     */
    public static final int MAX_ELEVES = 100;

    /** Mêmes règles que le formulaire de création d'un élève (EleveCreateRequest). */
    record LigneAValider(
        @NotBlank(message = "le nom est vide") @Size(max = LimitesSaisie.TAILLE_MAX_NOM, message = "le nom est trop long") String nom,
        @NotBlank(message = "le prénom est vide") @Size(max = LimitesSaisie.TAILLE_MAX_NOM, message = "le prénom est trop long") String prenom,
        @NotBlank(message = "le mail est vide") @Email(message = "le mail n'est pas valide") @Size(max = LimitesSaisie.TAILLE_MAX_MAIL, message = "le mail est trop long") String mail
    ) {}

    private final EleveService eleveService;
    private final CompteService compteService;
    private final GenerateurMotDePasse generateur;
    private final Validator validator;

    public ImportElevesService(EleveService eleveService, CompteService compteService,
                               GenerateurMotDePasse generateur, Validator validator) {
        this.eleveService = eleveService;
        this.compteService = compteService;
        this.generateur = generateur;
        this.validator = validator;
    }

    @Transactional
    public List<EleveImporteResponse> importer(Long promotionId, MultipartFile fichier) {
        Promotion promotion = eleveService.promotionDemandee(promotionId);
        if (fichier.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le fichier est vide.");
        }
        LecteurCsvEleves.Resultat lu = LecteurCsvEleves.lire(octets(fichier), MAX_ELEVES);
        if (!lu.erreurs().isEmpty()) {
            throw new ImportInvalideException(lu.erreurs());
        }
        List<ErreurLigne> erreurs = verifier(lu.lignes());
        if (!erreurs.isEmpty()) {
            throw new ImportInvalideException(erreurs);
        }

        List<EleveImporteResponse> importes = new ArrayList<>();
        for (LigneEleve ligne : lu.lignes()) {
            String motDePasse = generateur.generer();
            Compte compte = compteService.creer(EleveService.ROLE, ligne.nom(), ligne.prenom(), ligne.mail(), motDePasse);
            EleveResponse eleve = EleveService.toResponse(eleveService.inscrire(compte, promotion));
            importes.add(new EleveImporteResponse(eleve.id(), eleve.nom(), eleve.prenom(), eleve.mail(),
                eleve.promotion(), motDePasse));
        }
        return importes;
    }

    /** Toutes les erreurs du fichier d'un coup (pas seulement la première), dans l'ordre des lignes. */
    private List<ErreurLigne> verifier(List<LigneEleve> lignes) {
        List<ErreurLigne> erreurs = new ArrayList<>();
        Set<String> mailsDuFichier = new HashSet<>();
        for (LigneEleve ligne : lignes) {
            List<String> problemes = validator.validate(new LigneAValider(ligne.nom(), ligne.prenom(), ligne.mail()))
                .stream()
                .map(ConstraintViolation::getMessage)
                .sorted(Comparator.naturalOrder())
                .toList();
            if (!problemes.isEmpty()) {
                erreurs.add(new ErreurLigne(ligne.ligne(), majuscule(String.join(", ", problemes)) + "."));
                continue;
            }
            String mail = CompteService.normaliserMail(ligne.mail());
            if (!mailsDuFichier.add(mail)) {
                erreurs.add(new ErreurLigne(ligne.ligne(), "Le mail " + mail + " apparaît plusieurs fois dans le fichier."));
            } else if (compteService.mailUtilise(mail)) {
                erreurs.add(new ErreurLigne(ligne.ligne(), "Le mail " + mail + " est déjà utilisé par un autre compte."));
            }
        }
        return erreurs;
    }

    private static String majuscule(String texte) {
        return Character.toUpperCase(texte.charAt(0)) + texte.substring(1);
    }

    private static byte[] octets(MultipartFile fichier) {
        try {
            return fichier.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
