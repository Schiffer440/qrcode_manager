package com.example.qrcode_manager.controller;

import com.example.qrcode_manager.dto.ProfCreateRequest;
import com.example.qrcode_manager.dto.ProfResponse;
import com.example.qrcode_manager.service.ProfService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/profs")
public class ProfController {
    private final ProfService service;
    public ProfController(ProfService service) { this.service = service; }
    @GetMapping public List<ProfResponse> findAll() { return service.findAll(); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public ProfResponse create(@Valid @RequestBody ProfCreateRequest request) { return service.create(request); }
}
