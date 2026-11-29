package com.quincaillerie.gestion_equipement.controller;

import com.quincaillerie.gestion_equipement.dto.ClientRequestDTO;
import com.quincaillerie.gestion_equipement.dto.ClientResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.enums.TypeClient;
import com.quincaillerie.gestion_equipement.service.ClientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/clients")
@RequiredArgsConstructor
@Tag(name = "Clients", description = "Gestion des clients particuliers et entreprises")
public class ClientController {

    private final ClientService clientService;

    @GetMapping
    @Operation(summary = "Lister, rechercher et paginer les clients")
    public PageResponseDTO<ClientResponseDTO> getAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) TypeClient typeClient,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return clientService.getAll(search, typeClient, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Recuperer un client par ID")
    public ClientResponseDTO getById(@PathVariable UUID id) {
        return clientService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Creer un client")
    public ClientResponseDTO create(@Valid @RequestBody ClientRequestDTO dto) {
        return clientService.create(dto);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mettre a jour un client")
    public ClientResponseDTO update(@PathVariable UUID id, @Valid @RequestBody ClientRequestDTO dto) {
        return clientService.update(id, dto);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer un client")
    public void delete(@PathVariable UUID id) {
        clientService.delete(id);
    }
}
