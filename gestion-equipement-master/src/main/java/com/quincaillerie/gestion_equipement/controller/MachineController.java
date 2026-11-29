package com.quincaillerie.gestion_equipement.controller;

import com.quincaillerie.gestion_equipement.dto.MachineDisponibiliteDTO;
import com.quincaillerie.gestion_equipement.dto.MachineRequestDTO;
import com.quincaillerie.gestion_equipement.dto.MachineResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.enums.EtatEquipement;
import com.quincaillerie.gestion_equipement.service.MachineService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/machines")
@RequiredArgsConstructor
@Tag(name = "Machines", description = "Gestion du parc de machines, disponibilite par dates et maintenance")
public class MachineController {

    private final MachineService machineService;

    @GetMapping
    @Operation(summary = "Lister, filtrer (etat, recherche, disponibilite par dates) et paginer les machines")
    public PageResponseDTO<MachineResponseDTO> getAll(
            @RequestParam(required = false) EtatEquipement etat,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID categorieId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate availableFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate availableTo,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return machineService.getAll(etat, search, categorieId, availableFrom, availableTo, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Recuperer une machine par ID")
    public MachineResponseDTO getById(@PathVariable UUID id) {
        return machineService.getById(id);
    }

    @GetMapping("/{id}/disponibilite")
    @Operation(summary = "Verifier la disponibilite d'une machine sur une plage de dates")
    public MachineDisponibiliteDTO checkAvailability(
            @PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateDebut,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFin) {
        return machineService.checkAvailability(id, dateDebut, dateFin);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Creer une machine")
    public MachineResponseDTO create(@Valid @RequestBody MachineRequestDTO dto) {
        return machineService.create(dto);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mettre a jour une machine")
    public MachineResponseDTO update(@PathVariable UUID id, @Valid @RequestBody MachineRequestDTO dto) {
        return machineService.update(id, dto);
    }

    @PostMapping("/{id}/maintenance")
    @Operation(summary = "Passer une machine disponible en maintenance (EN_MAINTENANCE)")
    public MachineResponseDTO setEnMaintenance(@PathVariable UUID id) {
        return machineService.setEnMaintenance(id);
    }

    @PostMapping("/{id}/fin-maintenance")
    @Operation(summary = "Remettre une machine en maintenance a l'etat DISPONIBLE")
    public MachineResponseDTO finMaintenance(@PathVariable UUID id) {
        return machineService.finMaintenance(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une machine")
    public void delete(@PathVariable UUID id) {
        machineService.delete(id);
    }
}
