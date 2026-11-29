package com.quincaillerie.gestion_equipement.service;

import com.quincaillerie.gestion_equipement.dto.EmployeRequestDTO;
import com.quincaillerie.gestion_equipement.dto.EmployeResponseDTO;
import com.quincaillerie.gestion_equipement.dto.EmployeUpdateRequestDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.entity.Employe;
import com.quincaillerie.gestion_equipement.enums.RoleEmploye;
import com.quincaillerie.gestion_equipement.exception.ConflictException;
import com.quincaillerie.gestion_equipement.exception.ResourceNotFoundException;
import com.quincaillerie.gestion_equipement.repository.EmployeRepository;
import com.quincaillerie.gestion_equipement.util.PaginationUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EmployeService {

    private final EmployeRepository employeRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    public PageResponseDTO<EmployeResponseDTO> getAll(
            String search, RoleEmploye role, Integer page, Integer size) {
        Specification<Employe> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("nom")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern),
                        cb.like(cb.lower(root.get("cin")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PaginationUtils.toPageable(page, size, Sort.by("nom").ascending());
        Page<Employe> result = employeRepository.findAll(spec, pageable);
        return PaginationUtils.toPageResponse(result, this::toResponseDTO);
    }

    public EmployeResponseDTO getById(UUID id) {
        Employe employe = employeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employe introuvable avec id: " + id));
        return toResponseDTO(employe);
    }

    public EmployeResponseDTO create(EmployeRequestDTO dto) {
        if (employeRepository.existsEmployeByCinOrEmail(dto.getCin(), dto.getEmail())) {
            throw new ConflictException("Un employe avec ce CIN ou email existe deja.");
        }

        Employe employe = new Employe();
        employe.setNom(dto.getNom());
        employe.setCin(dto.getCin());
        employe.setEmail(dto.getEmail());
        employe.setTelephone(dto.getTelephone());
        employe.setMotDePasse(passwordEncoder.encode(dto.getMotDePasse()));
        employe.setRole(RoleEmploye.valueOf(dto.getRole().trim().toUpperCase()));

        Employe saved = employeRepository.save(employe);
        auditLogService.log("CREATE", "EMPLOYE", saved.getId(),
                "Creation employe: " + saved.getEmail() + " (" + saved.getRole() + ")");
        return toResponseDTO(saved);
    }

    public EmployeResponseDTO update(UUID id, EmployeUpdateRequestDTO dto) {
        Employe employe = employeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employe introuvable avec id: " + id));

        if (employeRepository.existsByCinAndIdNot(dto.getCin(), id)
                || employeRepository.existsByEmailAndIdNot(dto.getEmail(), id)) {
            throw new ConflictException("Un autre employe utilise deja ce CIN ou cet email.");
        }

        employe.setNom(dto.getNom());
        employe.setCin(dto.getCin());
        employe.setEmail(dto.getEmail());
        employe.setTelephone(dto.getTelephone());
        employe.setRole(RoleEmploye.valueOf(dto.getRole().trim().toUpperCase()));
        if (dto.getMotDePasse() != null && !dto.getMotDePasse().isBlank()) {
            employe.setMotDePasse(passwordEncoder.encode(dto.getMotDePasse()));
        }

        Employe updated = employeRepository.save(employe);
        auditLogService.log("UPDATE", "EMPLOYE", updated.getId(),
                "Mise a jour employe: " + updated.getEmail() + " (" + updated.getRole() + ")");
        return toResponseDTO(updated);
    }

    public void delete(UUID id) {
        if (!employeRepository.existsById(id)) {
            throw new ResourceNotFoundException("Employe introuvable avec id: " + id);
        }
        employeRepository.deleteById(id);
        auditLogService.log("DELETE", "EMPLOYE", id, "Suppression employe");
    }

    private EmployeResponseDTO toResponseDTO(Employe employe) {
        return new EmployeResponseDTO(
                employe.getId(),
                employe.getNom(),
                employe.getCin(),
                employe.getEmail(),
                employe.getTelephone(),
                employe.getRole()
        );
    }
}
