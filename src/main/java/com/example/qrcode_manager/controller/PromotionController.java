package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.PromotionRequest;
import com.example.qrcode_manager.dto.PromotionResponse;
import com.example.qrcode_manager.service.PromotionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/promotions")
public class PromotionController {
    private final PromotionService service;
    public PromotionController(PromotionService service) { this.service = service; }
    @GetMapping public List<PromotionResponse> findAll() { return service.findAll(); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public PromotionResponse create(@Valid @RequestBody PromotionRequest request) { return service.create(request); }
    @PutMapping("/{id}") public PromotionResponse update(@PathVariable Long id, @Valid @RequestBody PromotionRequest request) { return service.update(id, request); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable Long id) { service.delete(id); }
}
