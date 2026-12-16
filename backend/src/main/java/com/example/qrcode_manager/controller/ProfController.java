package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.ProfCreateRequest;
import com.example.qrcode_manager.dto.ProfResponse;
import com.example.qrcode_manager.dto.ProfUpdateRequest;
import com.example.qrcode_manager.service.ProfService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

/** Formateurs, désignés par l'id de leur compte. Réservé à l'ADMIN (SecurityConfig). */
@RestController
@RequestMapping("/api/profs")
public class ProfController {
    private final ProfService service;
    public ProfController(ProfService service) { this.service = service; }
    @GetMapping public List<ProfResponse> findAll() { return service.findAll(); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public ProfResponse create(@Valid @RequestBody ProfCreateRequest request) { return service.create(request); }
    @PutMapping("/{id}") public ProfResponse update(@PathVariable Long id, @Valid @RequestBody ProfUpdateRequest request) { return service.update(id, request); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable Long id) { service.delete(id); }
}
