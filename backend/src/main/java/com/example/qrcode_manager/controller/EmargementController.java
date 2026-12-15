package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.EmargementEleveResponse;
import com.example.qrcode_manager.dto.EmargementResponse;
import com.example.qrcode_manager.service.EmargementService;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/emargements")
public class EmargementController {
    private final EmargementService service;
    public EmargementController(EmargementService service) { this.service = service; }

    @GetMapping("/{id}/eleves")
    public List<EmargementEleveResponse> findEleves(@PathVariable Long id) { return service.findEleves(id); }

    @PutMapping("/{emargementId}/eleves/{eleveId}/signer")
    public EmargementEleveResponse signer(@PathVariable Long emargementId, @PathVariable Long eleveId) { return service.signer(emargementId, eleveId); }

    @PutMapping("/{id}/cloturer")
    public EmargementResponse cloturer(@PathVariable Long id) { return service.cloturer(id); }
}
