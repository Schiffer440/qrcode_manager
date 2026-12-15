package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.CoursRequest;
import com.example.qrcode_manager.dto.CoursResponse;
import com.example.qrcode_manager.dto.EmargementResponse;
import com.example.qrcode_manager.service.CoursService;
import com.example.qrcode_manager.service.EmargementService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/cours")
public class CoursController {
    private final CoursService coursService;
    private final EmargementService emargementService;
    public CoursController(CoursService coursService, EmargementService emargementService) { this.coursService = coursService; this.emargementService = emargementService; }
    @GetMapping public List<CoursResponse> findAll() { return coursService.findAll(); }
    @GetMapping("/{id}") public CoursResponse findById(@PathVariable Long id) { return coursService.findById(id); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public CoursResponse create(@Valid @RequestBody CoursRequest request) { return coursService.create(request); }
    @PutMapping("/{id}") public CoursResponse update(@PathVariable Long id, @Valid @RequestBody CoursRequest request) { return coursService.update(id, request); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable Long id) { coursService.delete(id); }

    // Cree la feuille du cours et pre-cree une ligne par eleve de la promotion.
    @PostMapping("/{coursId}/emargement") @ResponseStatus(HttpStatus.CREATED)
    public EmargementResponse createEmargement(@PathVariable Long coursId) { return emargementService.createOrGetForCours(coursId); }

    @GetMapping("/{coursId}/emargement")
    public EmargementResponse getEmargement(@PathVariable Long coursId) { return emargementService.findByCours(coursId); }
}
