package com.project.bluemoon.identity.controller;

import com.project.bluemoon.identity.dto.request.CreatePersonRequest;
import com.project.bluemoon.identity.dto.request.UpdatePersonRequest;
import com.project.bluemoon.identity.dto.response.PersonResponse;
import com.project.bluemoon.identity.service.PersonService;
import com.project.bluemoon.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/persons")
public class PersonController {

    private final PersonService personService;

    public PersonController(PersonService personService) {
        this.personService = personService;
    }

    @PostMapping
    public ResponseEntity<PersonResponse> createPerson(
            @Valid @RequestBody CreatePersonRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        Long actorAccountId = principal != null ? principal.getId() : null;
        PersonResponse response = personService.createPerson(request, actorAccountId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<PersonResponse> updatePerson(
            @PathVariable Long id,
            @Valid @RequestBody UpdatePersonRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        Long actorAccountId = principal != null ? principal.getId() : null;
        PersonResponse response = personService.updatePerson(id, request, actorAccountId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PersonResponse> getPerson(@PathVariable Long id) {
        PersonResponse response = personService.getPerson(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<Page<PersonResponse>> searchPersons(
            @RequestParam(required = false) String fullName,
            @RequestParam(required = false) String identityNumber,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        Page<PersonResponse> response = personService.searchPersons(fullName, identityNumber, pageable);
        return ResponseEntity.ok(response);
    }
}
