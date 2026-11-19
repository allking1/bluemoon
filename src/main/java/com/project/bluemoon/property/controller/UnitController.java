package com.project.bluemoon.property.controller;

import com.project.bluemoon.property.dto.request.SaveDraftUnitRequest;
import com.project.bluemoon.property.dto.request.UpdateUnitRequest;
import com.project.bluemoon.property.dto.response.PageResponse;
import com.project.bluemoon.property.dto.response.UnitResponse;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.UnitSearchCriteria;
import com.project.bluemoon.property.service.UnitService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
            @RequestParam(required = false) String unitCode,
            @RequestParam(required = false) Short floorNumber,
            @RequestParam(required = false) UnitType unitType,
            @RequestParam(required = false) UnitStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.search(
                new UnitSearchCriteria(unitCode, floorNumber, unitType, status),
                page,
                size));
    }

    @PutMapping("/{id}")
    public ResponseEntity<UnitResponse> update(
            @PathVariable long id,
            @Valid @RequestBody UpdateUnitRequest request) {
        return ResponseEntity.ok(service.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        service.deleteDraft(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/activate")
    public ResponseEntity<UnitResponse> activate(@PathVariable long id) {
        return ResponseEntity.ok(service.activate(id));
    }
}
