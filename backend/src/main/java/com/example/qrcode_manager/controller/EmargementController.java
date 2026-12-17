package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.config.CompteConnecte;
import com.example.qrcode_manager.dto.LigneEmargementResponse;
import com.example.qrcode_manager.dto.PointageRequest;
import com.example.qrcode_manager.service.EmargementService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Lignes d'une feuille d'émargement. Formateur du cours seulement (SecurityConfig, puis EmargementService). */
@RestController
@RequestMapping("/api/emargements")
public class EmargementController {
    private final EmargementService service;
    public EmargementController(EmargementService service) { this.service = service; }

    /** Pointage d'un élève : présent ou absent. */
    @PatchMapping("/{id}")
    public LigneEmargementResponse pointer(@PathVariable Long id, @RequestBody PointageRequest request, Authentication authentification) {
        return service.pointer(id, request.statut(), CompteConnecte.de(authentification).id());
    }
}
