package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.CompteCreateRequest;
import com.example.qrcode_manager.dto.CompteResponse;
import com.example.qrcode_manager.dto.CompteUpdateRequest;
import com.example.qrcode_manager.service.CompteService;
import com.example.qrcode_manager.entity.Compte;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/comptes")
public class CompteController {
    private final CompteService service;
    public CompteController(CompteService service) { this.service = service; }
    @GetMapping public List<CompteResponse> findAll() { return service.findAll(); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public CompteResponse create(@Valid @RequestBody CompteCreateRequest request) { return service.create(request); }
    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modifier(
            @PathVariable Long id,
            @RequestBody CompteUpdateRequest request
    ) {
        Compte compte = service.findById(id);

        service.modifier(
                compte,
                request.nom(),
                request.prenom(),
                request.mail(),
                request.motDePasse()
        );
    }
}
