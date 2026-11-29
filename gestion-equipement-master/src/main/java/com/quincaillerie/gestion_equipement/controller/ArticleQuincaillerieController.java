package com.quincaillerie.gestion_equipement.controller;

import com.quincaillerie.gestion_equipement.dto.ArticleQuincaillerieRequestDTO;
import com.quincaillerie.gestion_equipement.dto.ArticleQuincaillerieResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.service.ArticleQuincaillerieService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/articles-quincaillerie")
@RequiredArgsConstructor
@Tag(name = "Articles Quincaillerie", description = "Gestion du stock et des articles de quincaillerie")
public class ArticleQuincaillerieController {

    private final ArticleQuincaillerieService articleService;

    @GetMapping
    @Operation(summary = "Lister, filtrer et paginer les articles de quincaillerie")
    public PageResponseDTO<ArticleQuincaillerieResponseDTO> getAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID categorieId,
            @RequestParam(required = false) Boolean lowStock,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return articleService.getAll(search, categorieId, lowStock, page, size);
    }

    @GetMapping("/low-stock")
    @Operation(summary = "Lister les articles dont le stock est inferieur ou egal au seuil de reapprovisionnement")
    public PageResponseDTO<ArticleQuincaillerieResponseDTO> getLowStock(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return articleService.getLowStock(page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Recuperer un article par ID")
    public ArticleQuincaillerieResponseDTO getById(@PathVariable UUID id) {
        return articleService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Creer un article de quincaillerie")
    public ArticleQuincaillerieResponseDTO create(@Valid @RequestBody ArticleQuincaillerieRequestDTO dto) {
        return articleService.create(dto);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mettre a jour un article de quincaillerie")
    public ArticleQuincaillerieResponseDTO update(
            @PathVariable UUID id, @Valid @RequestBody ArticleQuincaillerieRequestDTO dto) {
        return articleService.update(id, dto);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer un article de quincaillerie")
    public void delete(@PathVariable UUID id) {
        articleService.delete(id);
    }
}
