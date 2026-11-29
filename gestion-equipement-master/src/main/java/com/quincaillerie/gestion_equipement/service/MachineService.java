package com.quincaillerie.gestion_equipement.service;

import com.quincaillerie.gestion_equipement.dto.MachineDisponibiliteDTO;
import com.quincaillerie.gestion_equipement.dto.MachineRequestDTO;
import com.quincaillerie.gestion_equipement.dto.MachineResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.entity.Categorie;
import com.quincaillerie.gestion_equipement.entity.Machine;
import com.quincaillerie.gestion_equipement.enums.EtatEquipement;
import com.quincaillerie.gestion_equipement.exception.BusinessRuleException;
import com.quincaillerie.gestion_equipement.exception.ConflictException;
import com.quincaillerie.gestion_equipement.exception.ResourceNotFoundException;
import com.quincaillerie.gestion_equipement.repository.CategorieRepository;
import com.quincaillerie.gestion_equipement.repository.LocationRepository;
import com.quincaillerie.gestion_equipement.repository.MachineRepository;
import com.quincaillerie.gestion_equipement.util.PaginationUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MachineService {

    private final MachineRepository machineRepository;
    private final CategorieRepository categorieRepository;
    private final LocationRepository locationRepository;
    private final AuditLogService auditLogService;

    public PageResponseDTO<MachineResponseDTO> getAll(
            EtatEquipement etat,
            String search,
            UUID categorieId,
            LocalDate availableFrom,
            LocalDate availableTo,
            Integer page,
            Integer size) {

        if ((availableFrom != null) != (availableTo != null)) {
            throw new BusinessRuleException("availableFrom et availableTo doivent etre fournis ensemble");
        }
        if (availableFrom != null && availableTo.isBefore(availableFrom)) {
            throw new BusinessRuleException("availableTo doit etre posterieur ou egal a availableFrom");
        }

        List<UUID> bookedMachineIds = availableFrom != null
                ? locationRepository.findMachineIdsWithOverlappingActiveRental(availableFrom, availableTo, LocalDate.now())
                : List.of();

        Specification<Machine> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (etat != null) {
                predicates.add(cb.equal(root.get("etat"), etat));
            }
            if (categorieId != null) {
                predicates.add(cb.equal(root.get("categorie").get("id"), categorieId));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("nom")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("marque"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("modele"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("numeroSerie"), "")), pattern),
                        cb.like(cb.lower(root.get("categorie").get("nom")), pattern)
                ));
            }
            if (availableFrom != null) {
                predicates.add(root.get("etat").in(EtatEquipement.DISPONIBLE, EtatEquipement.LOUE));
                if (!bookedMachineIds.isEmpty()) {
                    predicates.add(cb.not(root.get("id").in(bookedMachineIds)));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PaginationUtils.toPageable(page, size, Sort.by("nom").ascending());
        Page<Machine> result = machineRepository.findAll(spec, pageable);
        return PaginationUtils.toPageResponse(result, this::toResponseDTO);
    }

    public MachineResponseDTO getById(UUID id) {
        Machine machine = machineRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Machine introuvable avec id: " + id));
        return toResponseDTO(machine);
    }

    public MachineDisponibiliteDTO checkAvailability(UUID id, LocalDate dateDebut, LocalDate dateFin) {
        if (dateFin.isBefore(dateDebut)) {
            throw new BusinessRuleException("dateFin doit etre posterieure ou egale a dateDebut");
        }
        Machine machine = machineRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Machine introuvable avec id: " + id));

        if (machine.getEtat() == EtatEquipement.VENDU
                || machine.getEtat() == EtatEquipement.RETIRE
                || machine.getEtat() == EtatEquipement.EN_MAINTENANCE) {
            return new MachineDisponibiliteDTO(
                    machine.getId(), machine.getNom(), machine.getEtat(),
                    dateDebut, dateFin, false,
                    "Machine indisponible (etat: " + machine.getEtat() + ")"
            );
        }

        boolean hasOverlap = locationRepository.existsOverlappingActiveRental(
                machine.getId(), dateDebut, dateFin, LocalDate.now());
        if (hasOverlap) {
            return new MachineDisponibiliteDTO(
                    machine.getId(), machine.getNom(), machine.getEtat(),
                    dateDebut, dateFin, false,
                    "Machine deja louee ou reservee sur cette periode"
            );
        }

        return new MachineDisponibiliteDTO(
                machine.getId(), machine.getNom(), machine.getEtat(),
                dateDebut, dateFin, true,
                "Machine disponible sur la periode demandee"
        );
    }

    public MachineResponseDTO create(MachineRequestDTO dto) {
        Categorie categorie = categorieRepository.findById(dto.getCategorieId())
                .orElseThrow(() -> new ResourceNotFoundException("Categorie introuvable avec id: " + dto.getCategorieId()));

        Machine machine = new Machine();
        applyDtoToEntity(dto, machine);
        machine.setCategorie(categorie);
        machine.setEtat(EtatEquipement.DISPONIBLE);

        Machine saved = machineRepository.save(machine);
        auditLogService.log("CREATE", "MACHINE", saved.getId(), "Creation machine: " + saved.getNom());
        return toResponseDTO(saved);
    }

    public MachineResponseDTO update(UUID id, MachineRequestDTO dto) {
        Machine machine = machineRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Machine introuvable avec id: " + id));

        Categorie categorie = categorieRepository.findById(dto.getCategorieId())
                .orElseThrow(() -> new ResourceNotFoundException("Categorie introuvable avec id: " + dto.getCategorieId()));

        applyDtoToEntity(dto, machine);
        machine.setCategorie(categorie);

        Machine updated = machineRepository.save(machine);
        auditLogService.log("UPDATE", "MACHINE", updated.getId(), "Mise a jour machine: " + updated.getNom());
        return toResponseDTO(updated);
    }

    @Transactional
    public MachineResponseDTO setEnMaintenance(UUID id) {
        Machine machine = machineRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Machine introuvable avec id: " + id));
        if (machine.getEtat() != EtatEquipement.DISPONIBLE) {
            throw new ConflictException(
                    "Impossible de passer la machine en maintenance depuis l'etat " + machine.getEtat());
        }
        machine.setEtat(EtatEquipement.EN_MAINTENANCE);
        Machine updated = machineRepository.save(machine);
        auditLogService.log("MAINTENANCE", "MACHINE", updated.getId(), "Mise en maintenance: " + updated.getNom());
        return toResponseDTO(updated);
    }

    @Transactional
    public MachineResponseDTO finMaintenance(UUID id) {
        Machine machine = machineRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Machine introuvable avec id: " + id));
        if (machine.getEtat() != EtatEquipement.EN_MAINTENANCE) {
            throw new ConflictException(
                    "La machine n'est pas en maintenance (etat actuel: " + machine.getEtat() + ")");
        }
        machine.setEtat(EtatEquipement.DISPONIBLE);
        Machine updated = machineRepository.save(machine);
        auditLogService.log("END_MAINTENANCE", "MACHINE", updated.getId(), "Fin de maintenance: " + updated.getNom());
        return toResponseDTO(updated);
    }

    public void delete(UUID id) {
        if (!machineRepository.existsById(id)) {
            throw new ResourceNotFoundException("Machine introuvable avec id: " + id);
        }
        machineRepository.deleteById(id);
        auditLogService.log("DELETE", "MACHINE", id, "Suppression machine");
    }

    private void applyDtoToEntity(MachineRequestDTO dto, Machine machine) {
        machine.setNom(dto.getNom());
        machine.setDescription(dto.getDescription());
        machine.setMarque(dto.getMarque());
        machine.setModele(dto.getModele());
        machine.setPrixVenteHT(dto.getPrixVenteHT());
        machine.setTauxTVA(dto.getTauxTVA());
        machine.setNumeroSerie(dto.getNumeroSerie());
        machine.setPrixLocationJourHT(dto.getPrixLocationJourHT());
        machine.setDateAcquisition(dto.getDateAcquisition());
        machine.setIntervalleMaintenanceJours(dto.getIntervalleMaintenanceJours());
        machine.setCaution(dto.getCaution());
    }

    private MachineResponseDTO toResponseDTO(Machine machine) {
        return new MachineResponseDTO(
                machine.getId(),
                machine.getNom(),
                machine.getDescription(),
                machine.getMarque(),
                machine.getModele(),
                machine.getPrixVenteHT(),
                machine.getTauxTVA(),
                machine.getEtat(),
                machine.getCategorie().getId(),
                machine.getCategorie().getNom(),
                machine.getNumeroSerie(),
                machine.getPrixLocationJourHT(),
                machine.getDateAcquisition(),
                machine.getIntervalleMaintenanceJours(),
                machine.getCaution()
        );
    }
}
