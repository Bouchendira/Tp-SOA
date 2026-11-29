package com.quincaillerie.gestion_equipement.service;

import com.quincaillerie.gestion_equipement.dto.ArticleQuincaillerieRequestDTO;
import com.quincaillerie.gestion_equipement.dto.ArticleQuincaillerieResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.entity.ArticleQuincaillerie;
import com.quincaillerie.gestion_equipement.entity.Categorie;
import com.quincaillerie.gestion_equipement.enums.EtatEquipement;
import com.quincaillerie.gestion_equipement.exception.ResourceNotFoundException;
import com.quincaillerie.gestion_equipement.repository.ArticleQuincaillerieRepository;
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
public class ArticleQuincaillerieService {

    private final ArticleQuincaillerieRepository articleRepository;
    private final CategorieRepository categorieRepository;
    private final AuditLogService auditLogService;

    public PageResponseDTO<ArticleQuincaillerieResponseDTO> getAll(
            String search, UUID categorieId, Boolean lowStock, Integer page, Integer size) {
        Specification<ArticleQuincaillerie> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("nom")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("marque"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("codeBarre"), "")), pattern),
                        cb.like(cb.lower(root.get("categorie").get("nom")), pattern)
                ));
            }
            if (categorieId != null) {
                predicates.add(cb.equal(root.get("categorie").get("id"), categorieId));
            }
            if (Boolean.TRUE.equals(lowStock)) {
                predicates.add(cb.lessThanOrEqualTo(
                        root.get("quantiteStock"),
                        cb.coalesce(root.get("seuilReappro"), 0)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PaginationUtils.toPageable(page, size, Sort.by("nom").ascending());
        Page<ArticleQuincaillerie> result = articleRepository.findAll(spec, pageable);
        return PaginationUtils.toPageResponse(result, this::toResponseDTO);
    }

    public PageResponseDTO<ArticleQuincaillerieResponseDTO> getLowStock(Integer page, Integer size) {
        return getAll(null, null, true, page, size);
    }

    public ArticleQuincaillerieResponseDTO getById(UUID id) {
        ArticleQuincaillerie article = articleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Article introuvable avec id: " + id));
        return toResponseDTO(article);
    }

    public ArticleQuincaillerieResponseDTO create(ArticleQuincaillerieRequestDTO dto) {
        Categorie categorie = categorieRepository.findById(dto.getCategorieId())
                .orElseThrow(() -> new ResourceNotFoundException("Categorie introuvable avec id: " + dto.getCategorieId()));

        ArticleQuincaillerie article = new ArticleQuincaillerie();
        applyDtoToEntity(dto, article);
        article.setCategorie(categorie);
        article.setEtat(dto.getQuantiteStock() > 0 ? EtatEquipement.DISPONIBLE : EtatEquipement.RETIRE);

        ArticleQuincaillerie saved = articleRepository.save(article);
        auditLogService.log("CREATE", "ARTICLE", saved.getId(),
                "Creation article: " + saved.getNom() + " (stock=" + saved.getQuantiteStock() + ")");
        return toResponseDTO(saved);
    }

    public ArticleQuincaillerieResponseDTO update(UUID id, ArticleQuincaillerieRequestDTO dto) {
        ArticleQuincaillerie article = articleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Article introuvable avec id: " + id));

        Categorie categorie = categorieRepository.findById(dto.getCategorieId())
                .orElseThrow(() -> new ResourceNotFoundException("Categorie introuvable avec id: " + dto.getCategorieId()));

        applyDtoToEntity(dto, article);
        article.setCategorie(categorie);
        article.setEtat(dto.getQuantiteStock() > 0 ? EtatEquipement.DISPONIBLE : EtatEquipement.RETIRE);

        ArticleQuincaillerie updated = articleRepository.save(article);
        auditLogService.log("UPDATE", "ARTICLE", updated.getId(),
                "Mise a jour article: " + updated.getNom() + " (stock=" + updated.getQuantiteStock() + ")");
        return toResponseDTO(updated);
    }

    public void delete(UUID id) {
        if (!articleRepository.existsById(id)) {
            throw new ResourceNotFoundException("Article introuvable avec id: " + id);
        }
        articleRepository.deleteById(id);
        auditLogService.log("DELETE", "ARTICLE", id, "Suppression article");
    }

    private void applyDtoToEntity(ArticleQuincaillerieRequestDTO dto, ArticleQuincaillerie article) {
        article.setNom(dto.getNom());
        article.setDescription(dto.getDescription());
        article.setMarque(dto.getMarque());
        article.setModele(dto.getModele());
        article.setPrixVenteHT(dto.getPrixVenteHT());
        article.setTauxTVA(dto.getTauxTVA());
        article.setQuantiteStock(dto.getQuantiteStock());
        article.setUnite(dto.getUnite());
        article.setSeuilReappro(dto.getSeuilReappro());
        article.setCodeBarre(dto.getCodeBarre());
    }

    private ArticleQuincaillerieResponseDTO toResponseDTO(ArticleQuincaillerie article) {
        return new ArticleQuincaillerieResponseDTO(
                article.getId(),
                article.getNom(),
                article.getDescription(),
                article.getMarque(),
                article.getModele(),
                article.getPrixVenteHT(),
                article.getTauxTVA(),
                article.getEtat(),
                article.getCategorie().getId(),
                article.getCategorie().getNom(),
                article.getQuantiteStock(),
                article.getUnite(),
                article.getSeuilReappro(),
                article.getCodeBarre()
        );
    }
}
