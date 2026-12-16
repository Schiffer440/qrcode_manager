package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.config.CompteConnecte;
import com.example.qrcode_manager.dto.CoursRequest;
import com.example.qrcode_manager.dto.CoursResponse;
import com.example.qrcode_manager.dto.EmargementResponse;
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
 * Cours et ouverture de leur feuille. L'identité vient toujours du jeton (CompteConnecte), jamais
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
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public CoursResponse create(@Valid @RequestBody CoursRequest request, Authentication authentification) { return coursService.create(request, CompteConnecte.de(authentification).id()); }
    @PutMapping("/{id}") public CoursResponse update(@PathVariable Long id, @Valid @RequestBody CoursRequest request, Authentication authentification) { return coursService.update(id, request, CompteConnecte.de(authentification).id()); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable Long id, Authentication authentification) { coursService.delete(id, CompteConnecte.de(authentification).id()); }

    @PostMapping("/{coursId}/emargement") @ResponseStatus(HttpStatus.CREATED)
    public EmargementResponse createEmargement(@PathVariable Long coursId, Authentication authentification) { return emargementService.createOrGetForCours(coursId, CompteConnecte.de(authentification).id()); }

    @GetMapping("/{coursId}/emargement")
    public EmargementResponse getEmargement(@PathVariable Long coursId, Authentication authentification) { return emargementService.findByCours(coursId, CompteConnecte.de(authentification).id()); }
}
