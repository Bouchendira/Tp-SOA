package com.quincaillerie.gestion_equipement.service;

import com.quincaillerie.gestion_equipement.dto.CategorieRequestDTO;
import com.quincaillerie.gestion_equipement.dto.CategorieResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.entity.Categorie;
import com.quincaillerie.gestion_equipement.exception.ConflictException;
import com.quincaillerie.gestion_equipement.exception.ResourceNotFoundException;
import com.quincaillerie.gestion_equipement.repository.CategorieRepository;
import com.quincaillerie.gestion_equipement.util.PaginationUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CategorieService {

    private final CategorieRepository categorieRepository;
    private final AuditLogService auditLogService;

    private CategorieResponseDTO toResponseDTO(Categorie categorie) {
        return new CategorieResponseDTO(categorie.getId(), categorie.getNom(), categorie.getDescription());
    }

    public PageResponseDTO<CategorieResponseDTO> getAll(String search, Integer page, Integer size) {
        Specification<Categorie> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("nom")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Pageable pageable = PaginationUtils.toPageable(page, size, Sort.by("nom").ascending());
        Page<Categorie> result = categorieRepository.findAll(spec, pageable);
        return PaginationUtils.toPageResponse(result, this::toResponseDTO);
    }

    public CategorieResponseDTO getById(UUID id) {
        Categorie categorie = categorieRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Categorie introuvable avec id: " + id));
        return toResponseDTO(categorie);
    }

    public List<CategorieResponseDTO> getByName(String nom) {
        return categorieRepository.findCategoriesByNom(nom).stream().map(this::toResponseDTO).toList();
    }

    public List<CategorieResponseDTO> getByDescription(String description) {
        return categorieRepository.findCategoriesByDescriptionContainingIgnoreCase(description)
                .stream().map(this::toResponseDTO).toList();
    }

    public CategorieResponseDTO create(CategorieRequestDTO dto) {
        if (!categorieRepository.findCategoriesByNom(dto.getNom()).isEmpty()) {
            throw new ConflictException("La categorie avec ce nom existe deja.");
        }
        Categorie categorie = new Categorie();
        categorie.setNom(dto.getNom());
        categorie.setDescription(dto.getDescription());
        Categorie saved = categorieRepository.save(categorie);
        auditLogService.log("CREATE", "CATEGORIE", saved.getId(), "Creation categorie: " + saved.getNom());
        return toResponseDTO(saved);
    }

    public CategorieResponseDTO update(UUID id, CategorieRequestDTO dto) {
        Categorie categorie = categorieRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Categorie introuvable avec id: " + id));
        categorie.setNom(dto.getNom());
        categorie.setDescription(dto.getDescription());
        Categorie updated = categorieRepository.save(categorie);
        auditLogService.log("UPDATE", "CATEGORIE", updated.getId(), "Mise a jour categorie: " + updated.getNom());
        return toResponseDTO(updated);
    }

    public void delete(UUID id) {
        if (!categorieRepository.existsById(id)) {
            throw new ResourceNotFoundException("Categorie introuvable avec id: " + id);
        }
        categorieRepository.deleteById(id);
        auditLogService.log("DELETE", "CATEGORIE", id, "Suppression categorie");
    }
}
