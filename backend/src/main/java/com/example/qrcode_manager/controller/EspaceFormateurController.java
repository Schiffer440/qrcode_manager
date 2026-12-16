package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.ElevePromoResponse;
import com.example.qrcode_manager.dto.PromotionDetailResponse;
import com.example.qrcode_manager.service.EspaceFormateurService;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Espace du formateur connecté (rôle PROF, SecurityConfig). Le formateur est celui du jeton. */
@RestController
@RequestMapping("/api/me/promotions")
public class EspaceFormateurController {
    private final EspaceFormateurService service;

    public EspaceFormateurController(EspaceFormateurService service) { this.service = service; }

    /** Promos dont le formateur a au moins un cours, passé ou à venir. */
    @GetMapping
    public List<PromotionDetailResponse> mesPromotions(@AuthenticationPrincipal Jwt jeton) {
        return service.mesPromotions(Long.valueOf(jeton.getSubject()));
    }

    @GetMapping("/{id}/eleves")
    public List<ElevePromoResponse> eleves(@AuthenticationPrincipal Jwt jeton, @PathVariable Long id) {
        return service.elevesDeMaPromotion(Long.valueOf(jeton.getSubject()), id);
    }
}
