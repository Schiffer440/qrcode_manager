package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.SalleRequest;
import com.example.qrcode_manager.dto.SalleResponse;
import com.example.qrcode_manager.service.SalleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/salles")
public class SalleController {
    private final SalleService service;
    public SalleController(SalleService service) { this.service = service; }
    @GetMapping public List<SalleResponse> findAll() { return service.findAll(); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public SalleResponse create(@Valid @RequestBody SalleRequest request) { return service.create(request); }
    @PutMapping("/{id}") public SalleResponse update(@PathVariable Long id, @Valid @RequestBody SalleRequest request) { return service.update(id, request); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable Long id) { service.delete(id); }
}
