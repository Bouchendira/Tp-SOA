package com.quincaillerie.gestion_equipement.service;

import com.quincaillerie.gestion_equipement.dto.LocationRequestDTO;
import com.quincaillerie.gestion_equipement.dto.LocationResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.entity.Client;
import com.quincaillerie.gestion_equipement.entity.Employe;
import com.quincaillerie.gestion_equipement.entity.Location;
import com.quincaillerie.gestion_equipement.entity.Machine;
import com.quincaillerie.gestion_equipement.enums.EtatEquipement;
import com.quincaillerie.gestion_equipement.enums.StatutLocation;
import com.quincaillerie.gestion_equipement.exception.ConflictException;
import com.quincaillerie.gestion_equipement.exception.InvalidClientDataException;
import com.quincaillerie.gestion_equipement.exception.MachineIndisponibleException;
import com.quincaillerie.gestion_equipement.exception.ResourceNotFoundException;
import com.quincaillerie.gestion_equipement.repository.ClientRepository;
import com.quincaillerie.gestion_equipement.repository.EmployeRepository;
import com.quincaillerie.gestion_equipement.repository.LocationRepository;
import com.quincaillerie.gestion_equipement.repository.MachineRepository;
import com.quincaillerie.gestion_equipement.util.PaginationUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class LocationService {

    private final LocationRepository locationRepository;
    private final ClientRepository clientRepository;
    private final MachineRepository machineRepository;
    private final EmployeRepository employeRepository;
    private final AuditLogService auditLogService;

    @Value("${app.location.penalite-jour:20.0}")
    private double penaliteParJour;

    public PageResponseDTO<LocationResponseDTO> getAll(
            StatutLocation statut,
            Boolean overdue,
            UUID clientId,
            UUID machineId,
            Integer page,
            Integer size) {
        LocalDate today = LocalDate.now();
        Specification<Location> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (statut != null) {
                predicates.add(cb.equal(root.get("statut"), statut));
            }
            if (Boolean.TRUE.equals(overdue)) {
                predicates.add(cb.equal(root.get("statut"), StatutLocation.EN_COURS));
                predicates.add(cb.lessThan(root.get("dateFinPrevue"), today));
            } else if (Boolean.FALSE.equals(overdue)) {
                predicates.add(cb.or(
                        cb.notEqual(root.get("statut"), StatutLocation.EN_COURS),
                        cb.greaterThanOrEqualTo(root.get("dateFinPrevue"), today)
                ));
            }
            if (clientId != null) {
                predicates.add(cb.equal(root.get("client").get("id"), clientId));
            }
            if (machineId != null) {
                predicates.add(cb.equal(root.get("machine").get("id"), machineId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PaginationUtils.toPageable(page, size, Sort.by(Sort.Direction.DESC, "dateDebut"));
        Page<Location> result = locationRepository.findAll(spec, pageable);
        return PaginationUtils.toPageResponse(result, this::toResponseDTO);
    }

    public LocationResponseDTO getById(UUID id) {
        Location location = locationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Location introuvable avec id: " + id));
        return toResponseDTO(location);
    }

    @Transactional
    public LocationResponseDTO create(LocationRequestDTO dto) {
        // 1. Dates coherentes
        if (!dto.getDateFinPrevue().isAfter(dto.getDateDebut())) {
            throw new InvalidClientDataException(
                    "La date de fin prevue doit etre posterieure a la date de debut");
        }

        // 2. Client existe
        Client client = clientRepository.findById(dto.getClientId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Client introuvable avec id: " + dto.getClientId()));

        // 3. Machine existe
        Machine machine = machineRepository.findById(dto.getMachineId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Machine introuvable avec id: " + dto.getMachineId()));

        // 4. Etat incompatible ou chevauchement de dates
        if (machine.getEtat() == EtatEquipement.VENDU
                || machine.getEtat() == EtatEquipement.RETIRE
                || machine.getEtat() == EtatEquipement.EN_MAINTENANCE) {
            throw new MachineIndisponibleException(
                    "La machine '" + machine.getNom() + "' n'est pas disponible (etat actuel: "
                            + machine.getEtat() + ")");
        }

        LocalDate today = LocalDate.now();
        boolean overlap = locationRepository.existsOverlappingActiveRental(
                machine.getId(), dto.getDateDebut(), dto.getDateFinPrevue(), today);
        if (overlap) {
            throw new MachineIndisponibleException(
                    "La machine '" + machine.getNom() + "' est deja reservee ou louee sur la periode demandee");
        }

        // 5. Agent courant (recupere depuis le contexte de securite)
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        Employe employe = employeRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Employe introuvable: " + email));

        // 6. Calcul du tarif de location depuis prixLocationJourHT
        long jours = Math.max(1, ChronoUnit.DAYS.between(dto.getDateDebut(), dto.getDateFinPrevue()));
        double prixJour = machine.getPrixLocationJourHT() != null ? machine.getPrixLocationJourHT() : 0.0;
        double montantHT = round2(jours * prixJour);
        double tauxTva = machine.getTauxTVA() != null ? machine.getTauxTVA() : 0.0;
        double montantTVA = round2(montantHT * (tauxTva / 100.0));
        double transport = dto.getFraisTransport() != null ? dto.getFraisTransport() : 0.0;
        double montantTTC = round2(montantHT + montantTVA + transport);

        // 7. Creation de la location + mise a jour de l'etat de la machine si debut immediat
        Location location = new Location();
        location.setDateDebut(dto.getDateDebut());
        location.setDateFinPrevue(dto.getDateFinPrevue());
        location.setStatut(StatutLocation.EN_COURS);
        location.setCaution(dto.getCaution() != null ? dto.getCaution() : machine.getCaution());
        location.setFraisTransport(transport);
        location.setMontantLocationHT(montantHT);
        location.setMontantTotalTTC(montantTTC);
        location.setPenaliteRetard(0.0);
        location.setModeLivraison(dto.getModeLivraison());
        location.setClient(client);
        location.setMachine(machine);
        location.setEmploye(employe);

        if (!dto.getDateDebut().isAfter(today)) {
            machine.setEtat(EtatEquipement.LOUE);
            machineRepository.save(machine);
        }

        Location saved = locationRepository.save(location);
        auditLogService.log("CREATE", "LOCATION", saved.getId(),
                "Location machine " + machine.getNom() + " pour client " + client.getNom()
                        + " (" + dto.getDateDebut() + " -> " + dto.getDateFinPrevue() + ")");
        return toResponseDTO(saved);
    }

    @Transactional
    public LocationResponseDTO terminerLocation(UUID id) {
        Location location = locationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Location introuvable avec id: " + id));

        if (location.getStatut() != StatutLocation.EN_COURS) {
            throw new ConflictException("Seule une location EN_COURS peut etre terminee (statut actuel: "
                    + location.getStatut() + ")");
        }

        LocalDate today = LocalDate.now();
        location.setDateRetour(today);
        location.setStatut(StatutLocation.TERMINEE);

        double penalite = 0.0;
        if (today.isAfter(location.getDateFinPrevue())) {
            long joursRetard = ChronoUnit.DAYS.between(location.getDateFinPrevue(), today);
            penalite = round2(joursRetard * penaliteParJour);
        }
        location.setPenaliteRetard(penalite);

        Machine machine = location.getMachine();
        double montantHT = location.getMontantLocationHT() != null ? location.getMontantLocationHT() : 0.0;
        double tauxTva = machine.getTauxTVA() != null ? machine.getTauxTVA() : 0.0;
        double transport = location.getFraisTransport() != null ? location.getFraisTransport() : 0.0;
        location.setMontantTotalTTC(round2(montantHT * (1 + tauxTva / 100.0) + transport + penalite));

        boolean stillActive = locationRepository.existsOtherOngoingRentalCoveringToday(
                machine.getId(), location.getId(), today);
        if (!stillActive && machine.getEtat() == EtatEquipement.LOUE) {
            machine.setEtat(EtatEquipement.DISPONIBLE);
            machineRepository.save(machine);
        }

        Location updated = locationRepository.save(location);
        auditLogService.log("RETURN", "LOCATION", updated.getId(),
                "Retour machine " + machine.getNom() + " (penalite=" + penalite + ")");
        return toResponseDTO(updated);
    }

    @Transactional
    public LocationResponseDTO annulerLocation(UUID id) {
        Location location = locationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Location introuvable avec id: " + id));

        if (location.getStatut() != StatutLocation.EN_COURS) {
            throw new ConflictException("Seule une location EN_COURS peut etre annulee (statut actuel: "
                    + location.getStatut() + ")");
        }

        location.setStatut(StatutLocation.ANNULEE);

        Machine machine = location.getMachine();
        boolean stillActive = locationRepository.existsOtherOngoingRentalCoveringToday(
                machine.getId(), location.getId(), LocalDate.now());
        if (!stillActive && machine.getEtat() == EtatEquipement.LOUE) {
            machine.setEtat(EtatEquipement.DISPONIBLE);
            machineRepository.save(machine);
        }

        Location updated = locationRepository.save(location);
        auditLogService.log("CANCEL", "LOCATION", updated.getId(),
                "Annulation location machine " + machine.getNom());
        return toResponseDTO(updated);
    }

    private LocationResponseDTO toResponseDTO(Location location) {
        return new LocationResponseDTO(
                location.getId(),
                location.getDateDebut(),
                location.getDateFinPrevue(),
                location.getDateRetour(),
                location.getStatut(),
                location.getCaution(),
                location.getPenaliteRetard(),
                location.getFraisTransport(),
                location.getMontantLocationHT(),
                location.getMontantTotalTTC(),
                location.getModeLivraison(),
                location.getClient().getId(),
                location.getClient().getNom(),
                location.getMachine().getId(),
                location.getMachine().getNom(),
                location.getEmploye().getId(),
                location.getEmploye().getNom()
        );
    }

    private double round2(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
