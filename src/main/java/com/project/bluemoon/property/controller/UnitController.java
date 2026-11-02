package com.project.bluemoon.property.controller;

import com.project.bluemoon.property.dto.request.SaveDraftUnitRequest;
import com.project.bluemoon.property.dto.response.PageResponse;
import com.project.bluemoon.property.dto.response.UnitResponse;
import com.project.bluemoon.property.service.UnitService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/units")
public class UnitController {
    private final UnitService service;

    public UnitController(UnitService service) {
        this.service = service;
    }

    @PostMapping 
    public ResponseEntity<UnitResponse> create(@Valid @RequestBody SaveDraftUnitRequest request) {
        UnitResponse response = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/units/" + response.id())).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<UnitResponse> get(@PathVariable long id) {
        return ResponseEntity.ok(service.get(id));
    }

    @GetMapping
    public ResponseEntity<PageResponse<UnitResponse>> list(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.list(page, size));
    }

    @PutMapping("/{id}/draft")
    public ResponseEntity<UnitResponse> replaceDraft(
        @PathVariable long id, @Valid @RequestBody SaveDraftUnitRequest request) {
        return ResponseEntity.ok(service.replaceDraft(id, request));
    }

    @PostMapping("/{id}/activate")
    public ResponseEntity<UnitResponse> activate(@PathVariable long id) {
        return ResponseEntity.ok(service.activate(id));
    }

}
