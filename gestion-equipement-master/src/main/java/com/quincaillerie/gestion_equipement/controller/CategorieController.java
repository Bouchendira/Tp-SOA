package com.quincaillerie.gestion_equipement.controller;

import com.quincaillerie.gestion_equipement.dto.CategorieRequestDTO;
import com.quincaillerie.gestion_equipement.dto.CategorieResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.service.CategorieService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
@Tag(name = "Categories", description = "Gestion des categories d'equipements")
public class CategorieController {

    private final CategorieService categorieService;

    @GetMapping
    @Operation(summary = "Lister, rechercher et paginer les categories")
    public PageResponseDTO<CategorieResponseDTO> getAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return categorieService.getAll(search, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Recuperer une categorie par ID")
    public CategorieResponseDTO getById(@PathVariable UUID id) {
        return categorieService.getById(id);
    }

    @GetMapping("/nom/{nom}")
    @Operation(summary = "Rechercher des categories par nom exact")
    public List<CategorieResponseDTO> getByNom(@PathVariable String nom) {
        return categorieService.getByName(nom);
    }

    @GetMapping("/desc/{description}")
    @Operation(summary = "Rechercher des categories par description")
    public List<CategorieResponseDTO> getByDescription(@PathVariable String description) {
        return categorieService.getByDescription(description);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Creer une categorie")
    public CategorieResponseDTO create(@Valid @RequestBody CategorieRequestDTO dto) {
        return categorieService.create(dto);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mettre a jour une categorie")
    public CategorieResponseDTO update(@PathVariable UUID id, @Valid @RequestBody CategorieRequestDTO dto) {
        return categorieService.update(id, dto);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer une categorie")
    public void delete(@PathVariable UUID id) {
        categorieService.delete(id);
    }
}
