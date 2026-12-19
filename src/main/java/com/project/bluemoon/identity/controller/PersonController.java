package com.project.bluemoon.identity.controller;

import com.project.bluemoon.identity.dto.request.CreatePersonRequest;
import com.project.bluemoon.identity.dto.request.UpdatePersonRequest;
import com.project.bluemoon.identity.dto.response.PersonResponse;
import com.project.bluemoon.identity.service.PersonService;
import com.project.bluemoon.shared.api.PageResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/persons")
public class PersonController {

    private final PersonService personService;

    public PersonController(PersonService personService) {
        this.personService = personService;
    }

    @PostMapping
    public ResponseEntity<PersonResponse> createPerson(@Valid @RequestBody CreatePersonRequest request) {
        PersonResponse response = personService.createPerson(request);
        return ResponseEntity.created(URI.create("/api/v1/persons/" + response.getId())).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<PersonResponse> updatePerson(
            @PathVariable Long id,
            @Valid @RequestBody UpdatePersonRequest request) {
        PersonResponse response = personService.updatePerson(id, request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PersonResponse> getPerson(@PathVariable Long id) {
        PersonResponse response = personService.getPerson(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<PageResponse<PersonResponse>> searchPersons(
            @RequestParam(required = false) String fullName,
            @RequestParam(required = false) String identityNumber,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageResponse<PersonResponse> response = personService.searchPersons(fullName, identityNumber, page, size);
        return ResponseEntity.ok(response);
    }
}
