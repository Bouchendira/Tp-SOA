package com.quincaillerie.gestion_equipement.dto;

import com.quincaillerie.gestion_equipement.enums.EtatEquipement;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDate;
import java.util.UUID;

@Data
@AllArgsConstructor
public class MachineDisponibiliteDTO {
    private UUID machineId;
    private String machineNom;
    private EtatEquipement etatActuel;
    private LocalDate dateDebut;
    private LocalDate dateFin;
    private boolean disponible;
    private String raison;
}
