package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.EleveCreateRequest;
import com.example.qrcode_manager.dto.EleveImporteResponse;
import com.example.qrcode_manager.dto.EleveResponse;
import com.example.qrcode_manager.dto.EleveUpdateRequest;
import com.example.qrcode_manager.service.EleveService;
import com.example.qrcode_manager.service.ImportElevesService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

/** Élèves, désignés par l'id de leur compte. Réservé à l'ADMIN (SecurityConfig). */
@RestController
@RequestMapping("/api/eleves")
public class EleveController {
    private final EleveService service;
    private final ImportElevesService importService;

    public EleveController(EleveService service, ImportElevesService importService) {
        this.service = service;
        this.importService = importService;
    }

    /** Tous les élèves, ou ceux d'une promo avec {@code ?promotionId=}. */
    @GetMapping public List<EleveResponse> findAll(@RequestParam(required = false) Long promotionId) { return service.findAll(promotionId); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public EleveResponse create(@Valid @RequestBody EleveCreateRequest request) { return service.create(request); }
    @PutMapping("/{id}") public EleveResponse update(@PathVariable Long id, @Valid @RequestBody EleveUpdateRequest request) { return service.update(id, request); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable Long id) { service.delete(id); }

    /** Import CSV d'élèves dans une promo (multipart : {@code fichier} et {@code promotionId}), tout ou rien. */
    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public List<EleveImporteResponse> importer(@RequestParam Long promotionId, @RequestPart("fichier") MultipartFile fichier) {
        return importService.importer(promotionId, fichier);
    }
}
