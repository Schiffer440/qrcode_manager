package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.config.CompteConnecte;
import com.example.qrcode_manager.dto.CoursRequest;
import com.example.qrcode_manager.dto.CoursResponse;
import com.example.qrcode_manager.dto.LigneEmargementResponse;
import com.example.qrcode_manager.dto.SignerRequest;
import com.example.qrcode_manager.service.CoursService;
import com.example.qrcode_manager.service.EmargementService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

/**
 * Cours et feuille d'émargement de chaque cours. L'identité vient toujours du jeton (CompteConnecte), jamais
 * de la requête ; les rôles par route sont dans SecurityConfig, la propriété est vérifiée par les services.
 */
@RestController
@RequestMapping("/api/cours")
public class CoursController {
    private final CoursService coursService;
    private final EmargementService emargementService;
    public CoursController(CoursService coursService, EmargementService emargementService) { this.coursService = coursService; this.emargementService = emargementService; }

    /** Cours du formateur, de la promo de l'étudiant, ou tous pour l'administration ; {@code ?date=YYYY-MM-DD} facultatif. */
    @GetMapping
    public List<CoursResponse> findAll(Authentication authentification,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return coursService.findAll(CompteConnecte.de(authentification), date);
    }

    @GetMapping("/{id}") public CoursResponse findById(@PathVariable Long id, Authentication authentification) { return coursService.findById(id, CompteConnecte.de(authentification)); }
    // Planification : administration seulement (SecurityConfig, ADR 0013), qui désigne le formateur dans le corps.
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public CoursResponse create(@Valid @RequestBody CoursRequest request) { return coursService.create(request); }
    @PutMapping("/{id}") public CoursResponse update(@PathVariable Long id, @Valid @RequestBody CoursRequest request) { return coursService.update(id, request); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable Long id) { coursService.delete(id); }

    // ---- Feuille d'émargement : formateur du cours (SecurityConfig), propriété vérifiée par EmargementService.

    /** Ouvre (ou rouvre) la feuille ; à la première ouverture, tous les élèves de la promo y sont notés absents. */
    @PostMapping("/{id}/ouverture")
    public CoursResponse ouvrir(@PathVariable Long id, Authentication authentification) { return emargementService.ouvrir(id, CompteConnecte.de(authentification).id()); }

    /** Suspend pointage et signature, sans valider. */
    @PostMapping("/{id}/fermeture")
    public CoursResponse fermer(@PathVariable Long id, Authentication authentification) { return emargementService.fermer(id, CompteConnecte.de(authentification).id()); }

    /** Feuille complète, absents compris, triée par nom (interrogée toutes les 3 s pendant la signature). */
    @GetMapping("/{id}/emargements")
    public List<LigneEmargementResponse> lignes(@PathVariable Long id, Authentication authentification) { return emargementService.lignes(id, CompteConnecte.de(authentification).id()); }

    /** Les élèves notés présents peuvent signer depuis l'application. */
    @PostMapping("/{id}/demande-signature")
    public CoursResponse demanderSignatures(@PathVariable Long id, Authentication authentification) { return emargementService.demanderSignatures(id, CompteConnecte.de(authentification).id()); }

    /** Les présents qui n'ont pas signé passent absents, puis la feuille est figée. */
    @PostMapping("/{id}/validation")
    public CoursResponse valider(@PathVariable Long id, Authentication authentification) { return emargementService.valider(id, CompteConnecte.de(authentification).id()); }

    /** Signature de l'élève connecté, depuis l'application (rôle ETUDIANT, SecurityConfig). */
    @PostMapping("/{id}/signature")
    public LigneEmargementResponse signer(@PathVariable Long id, @RequestBody SignerRequest request, Authentication authentification) {
        return emargementService.signer(id, request.signature(), CompteConnecte.de(authentification).id());
    }
}
