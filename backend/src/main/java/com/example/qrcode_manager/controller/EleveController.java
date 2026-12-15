package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.EleveCreateRequest;
import com.example.qrcode_manager.dto.EleveResponse;
import com.example.qrcode_manager.service.EleveService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/eleves")
public class EleveController {
    private final EleveService service;
    public EleveController(EleveService service) { this.service = service; }
    @GetMapping public List<EleveResponse> findAll() { return service.findAll(); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public EleveResponse create(@Valid @RequestBody EleveCreateRequest request) { return service.create(request); }
}
