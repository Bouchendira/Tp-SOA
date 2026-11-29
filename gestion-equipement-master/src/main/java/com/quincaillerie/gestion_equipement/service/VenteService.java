package com.quincaillerie.gestion_equipement.service;

import com.quincaillerie.gestion_equipement.dto.*;
import com.quincaillerie.gestion_equipement.entity.*;
import com.quincaillerie.gestion_equipement.enums.EtatEquipement;
import com.quincaillerie.gestion_equipement.enums.ModePaiement;
import com.quincaillerie.gestion_equipement.enums.StatutVente;
import com.quincaillerie.gestion_equipement.exception.BusinessRuleException;
import com.quincaillerie.gestion_equipement.exception.ConflictException;
import com.quincaillerie.gestion_equipement.exception.ResourceNotFoundException;
import com.quincaillerie.gestion_equipement.exception.VenteInvalideException;
import com.quincaillerie.gestion_equipement.repository.*;
import com.quincaillerie.gestion_equipement.util.PaginationUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class VenteService {

    private final VenteRepository venteRepository;
    private final ClientRepository clientRepository;
    private final EquipementRepository equipementRepository;
    private final EmployeRepository employeRepository;
    private final AuditLogService auditLogService;

    public PageResponseDTO<VenteResponseDTO> getAll(
            LocalDate from,
            LocalDate to,
            UUID clientId,
            ModePaiement modePaiement,
            StatutVente statut,
            Integer page,
            Integer size) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new BusinessRuleException("La date 'to' doit etre posterieure ou egale a 'from'");
        }

        Specification<Vente> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("date"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("date"), to));
            }
            if (clientId != null) {
                predicates.add(cb.equal(root.get("client").get("id"), clientId));
            }
            if (modePaiement != null) {
                predicates.add(cb.equal(root.get("modePaiement"), modePaiement));
            }
            if (statut != null) {
                if (statut == StatutVente.VALIDEE) {
                    predicates.add(cb.or(
                            cb.equal(root.get("statut"), StatutVente.VALIDEE),
                            cb.isNull(root.get("statut"))
                    ));
                } else {
                    predicates.add(cb.equal(root.get("statut"), statut));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PaginationUtils.toPageable(page, size, Sort.by(Sort.Direction.DESC, "date"));
        Page<Vente> result = venteRepository.findAll(spec, pageable);
        return PaginationUtils.toPageResponse(result, this::toResponseDTO);
    }

    public VenteResponseDTO getById(UUID id) {
        Vente vente = venteRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Vente introuvable avec id: " + id));
        return toResponseDTO(vente);
    }

    @Transactional
    public VenteResponseDTO create(VenteRequestDTO dto) {
        Client client = clientRepository.findById(dto.getClientId())
                .orElseThrow(() -> new ResourceNotFoundException("Client introuvable avec id: " + dto.getClientId()));

        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        Employe employe = employeRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Employe introuvable: " + email));

        Vente vente = new Vente();
        vente.setDate(LocalDate.now());
        vente.setModePaiement(dto.getModePaiement());
        vente.setStatut(StatutVente.VALIDEE);
        vente.setFraisTransport(dto.getFraisTransport() != null ? dto.getFraisTransport() : 0.0);
        vente.setClient(client);
        vente.setEmploye(employe);

        double totalHT = 0;
        double totalTVA = 0;

        for (LigneVenteRequestDTO ligneDto : dto.getLignes()) {
            Equipement equipement = equipementRepository.findById(ligneDto.getEquipementId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Equipement introuvable avec id: " + ligneDto.getEquipementId()));

            if (equipement.getEtat() != EtatEquipement.DISPONIBLE) {
                throw new VenteInvalideException(
                        "L'equipement '" + equipement.getNom() + "' n'est pas disponible a la vente (etat: "
                                + equipement.getEtat() + ")");
            }

            // Prix et TVA toujours pris depuis l'equipement, jamais depuis la requete client.
            LigneVente ligne = new LigneVente();
            ligne.setEquipement(equipement);
            ligne.setQuantite(ligneDto.getQuantite());
            ligne.setPrixUnitaireHT(equipement.getPrixVenteHT());
            ligne.setTauxTVA(equipement.getTauxTVA());
            ligne.setVente(vente);
            vente.getLignes().add(ligne);

            totalHT += ligne.getQuantite() * ligne.getPrixUnitaireHT();
            totalTVA += ligne.getQuantite() * ligne.getPrixUnitaireHT() * (ligne.getTauxTVA() / 100);

            appliquerImpactStock(equipement, ligneDto.getQuantite());
        }

        vente.setMontantTotalHT(round2(totalHT));
        vente.setMontantTotalTVA(round2(totalTVA));
        vente.setMontantTotalTTC(round2(totalHT + totalTVA + vente.getFraisTransport()));

        Vente saved = venteRepository.save(vente);
        auditLogService.log("CREATE", "VENTE", saved.getId(),
                "Vente pour client " + client.getNom() + " (TTC=" + saved.getMontantTotalTTC() + ")");
        return toResponseDTO(saved);
    }

    @Transactional
    public VenteResponseDTO annulerVente(UUID id) {
        Vente vente = venteRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Vente introuvable avec id: " + id));

        StatutVente statutActuel = vente.getStatut() != null ? vente.getStatut() : StatutVente.VALIDEE;
        if (statutActuel == StatutVente.ANNULEE) {
            throw new ConflictException("Cette vente est deja annulee");
        }

        for (LigneVente ligne : vente.getLignes()) {
            Equipement equipement = (Equipement) Hibernate.unproxy(ligne.getEquipement());
            if (equipement instanceof Machine machine) {
                if (machine.getEtat() == EtatEquipement.VENDU) {
                    machine.setEtat(EtatEquipement.DISPONIBLE);
                }
            } else if (equipement instanceof ArticleQuincaillerie article) {
                int nouveauStock = article.getQuantiteStock() + ligne.getQuantite();
                article.setQuantiteStock(nouveauStock);
                article.setEtat(nouveauStock > 0 ? EtatEquipement.DISPONIBLE : EtatEquipement.RETIRE);
            }
            equipementRepository.save(equipement);
        }

        vente.setStatut(StatutVente.ANNULEE);
        Vente updated = venteRepository.save(vente);
        auditLogService.log("CANCEL", "VENTE", updated.getId(),
                "Annulation et remboursement vente (TTC=" + updated.getMontantTotalTTC() + ")");
        return toResponseDTO(updated);
    }

    /**
     * Une Machine vendue passe a VENDU (elle n'est plus un bien de
     * location). Un ArticleQuincaillerie voit son stock decremente, et
     * repasse a RETIRE si le stock atteint zero.
     */
    private void appliquerImpactStock(Equipement equipement, int quantiteVendue) {
        if (equipement instanceof Machine machine) {
            if (quantiteVendue != 1) {
                throw new VenteInvalideException("Une machine unitaire ne peut etre vendue qu'en quantite 1");
            }
            machine.setEtat(EtatEquipement.VENDU);
        } else if (equipement instanceof ArticleQuincaillerie article) {
            int nouveauStock = article.getQuantiteStock() - quantiteVendue;
            if (nouveauStock < 0) {
                throw new VenteInvalideException(
                        "Stock insuffisant pour '" + article.getNom() + "' (disponible: "
                                + article.getQuantiteStock() + ")");
            }
            article.setQuantiteStock(nouveauStock);
            article.setEtat(nouveauStock > 0 ? EtatEquipement.DISPONIBLE : EtatEquipement.RETIRE);
        }
        equipementRepository.save(equipement);
    }

    private VenteResponseDTO toResponseDTO(Vente vente) {
        List<LigneVenteResponseDTO> lignes = vente.getLignes().stream()
                .map(l -> new LigneVenteResponseDTO(
                        l.getId(),
                        l.getEquipement().getId(),
                        l.getEquipement().getNom(),
                        l.getQuantite(),
                        l.getPrixUnitaireHT(),
                        l.getTauxTVA()
                ))
                .toList();

        return new VenteResponseDTO(
                vente.getId(),
                vente.getDate(),
                vente.getStatut() != null ? vente.getStatut() : StatutVente.VALIDEE,
                vente.getClient().getId(),
                vente.getClient().getNom(),
                vente.getEmploye().getId(),
                vente.getEmploye().getNom(),
                vente.getModePaiement(),
                vente.getFraisTransport(),
                lignes,
                vente.getMontantTotalHT(),
                vente.getMontantTotalTVA(),
                vente.getMontantTotalTTC()
        );
    }

    private double round2(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
