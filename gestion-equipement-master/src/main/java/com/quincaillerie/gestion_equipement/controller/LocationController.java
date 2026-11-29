package com.quincaillerie.gestion_equipement.controller;

import com.quincaillerie.gestion_equipement.dto.LocationRequestDTO;
import com.quincaillerie.gestion_equipement.dto.LocationResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.enums.StatutLocation;
import com.quincaillerie.gestion_equipement.service.LocationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/locations")
@RequiredArgsConstructor
@Tag(name = "Locations", description = "Gestion des locations de machines, retours et annulations")
public class LocationController {

    private final LocationService locationService;

    @GetMapping
    @Operation(summary = "Lister, filtrer (statut, retard, client, machine) et paginer les locations")
    public PageResponseDTO<LocationResponseDTO> getAll(
            @RequestParam(required = false) StatutLocation statut,
            @RequestParam(required = false) Boolean overdue,
            @RequestParam(required = false) UUID clientId,
            @RequestParam(required = false) UUID machineId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return locationService.getAll(statut, overdue, clientId, machineId, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Recuperer une location par ID")
    public LocationResponseDTO getById(@PathVariable UUID id) {
        return locationService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Creer une location avec verification de chevauchement de dates et calcul du montant")
    public LocationResponseDTO create(@Valid @RequestBody LocationRequestDTO dto) {
        return locationService.create(dto);
    }

    @PostMapping("/{id}/retour")
    @Operation(summary = "Terminer une location (retour machine et calcul de penalite de retard)")
    public LocationResponseDTO terminerLocation(@PathVariable UUID id) {
        return locationService.terminerLocation(id);
    }

    @PostMapping("/{id}/annuler")
    @Operation(summary = "Annuler une location en cours et liberer la machine")
    public LocationResponseDTO annulerLocation(@PathVariable UUID id) {
        return locationService.annulerLocation(id);
    }
}
