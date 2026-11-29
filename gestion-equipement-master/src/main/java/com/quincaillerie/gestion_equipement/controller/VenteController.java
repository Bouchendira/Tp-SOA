package com.quincaillerie.gestion_equipement.controller;

import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.dto.VenteRequestDTO;
import com.quincaillerie.gestion_equipement.dto.VenteResponseDTO;
import com.quincaillerie.gestion_equipement.enums.ModePaiement;
import com.quincaillerie.gestion_equipement.enums.StatutVente;
import com.quincaillerie.gestion_equipement.service.VenteService;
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
@RequestMapping("/api/ventes")
@RequiredArgsConstructor
@Tag(name = "Ventes", description = "Gestion des ventes, filtrage par date et annulation/remboursement")
public class VenteController {

    private final VenteService venteService;

    @GetMapping
    @Operation(summary = "Lister, filtrer (plage de dates, client, mode de paiement, statut) et paginer les ventes")
    public PageResponseDTO<VenteResponseDTO> getAll(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID clientId,
            @RequestParam(required = false) ModePaiement modePaiement,
            @RequestParam(required = false) StatutVente statut,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return venteService.getAll(from, to, clientId, modePaiement, statut, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Recuperer une vente par ID")
    public VenteResponseDTO getById(@PathVariable UUID id) {
        return venteService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Creer une vente et mettre a jour le stock / etat des equipements")
    public VenteResponseDTO create(@Valid @RequestBody VenteRequestDTO dto) {
        return venteService.create(dto);
    }

    @PostMapping("/{id}/annuler")
    @Operation(summary = "Annuler une vente et restaurer le stock / etat des equipements")
    public VenteResponseDTO annulerVente(@PathVariable UUID id) {
        return venteService.annulerVente(id);
    }
}
