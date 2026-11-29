package com.quincaillerie.gestion_equipement.controller;

import com.quincaillerie.gestion_equipement.dto.EmployeRequestDTO;
import com.quincaillerie.gestion_equipement.dto.EmployeResponseDTO;
import com.quincaillerie.gestion_equipement.dto.EmployeUpdateRequestDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.enums.RoleEmploye;
import com.quincaillerie.gestion_equipement.service.EmployeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/employes")
@RequiredArgsConstructor
@Tag(name = "Employes", description = "Administration des comptes employes (ADMINISTRATEUR uniquement)")
public class EmployeController {

    private final EmployeService employeService;

    @GetMapping
    @Operation(summary = "Lister, rechercher et paginer les employes")
    public PageResponseDTO<EmployeResponseDTO> getAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) RoleEmploye role,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return employeService.getAll(search, role, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Recuperer un employe par ID")
    public EmployeResponseDTO getById(@PathVariable UUID id) {
        return employeService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Creer un employe")
    public EmployeResponseDTO create(@Valid @RequestBody EmployeRequestDTO dto) {
        return employeService.create(dto);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mettre a jour un employe")
    public EmployeResponseDTO update(@PathVariable UUID id, @Valid @RequestBody EmployeUpdateRequestDTO dto) {
        return employeService.update(id, dto);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer un employe")
    public void delete(@PathVariable UUID id) {
        employeService.delete(id);
    }
}
