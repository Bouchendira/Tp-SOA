package com.quincaillerie.gestion_equipement.service;

import com.quincaillerie.gestion_equipement.dto.ClientRequestDTO;
import com.quincaillerie.gestion_equipement.dto.ClientResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.entity.Client;
import com.quincaillerie.gestion_equipement.enums.TypeClient;
import com.quincaillerie.gestion_equipement.exception.InvalidClientDataException;
import com.quincaillerie.gestion_equipement.exception.ResourceNotFoundException;
import com.quincaillerie.gestion_equipement.repository.ClientRepository;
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
public class ClientService {

    private final ClientRepository clientRepository;
    private final AuditLogService auditLogService;

    public PageResponseDTO<ClientResponseDTO> getAll(
            String search, TypeClient typeClient, Integer page, Integer size) {
        Specification<Client> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (typeClient != null) {
                predicates.add(cb.equal(root.get("typeClient"), typeClient));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("nom")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("email"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("cin"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("matriculeFiscal"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("telephone"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PaginationUtils.toPageable(page, size, Sort.by("nom").ascending());
        Page<Client> result = clientRepository.findAll(spec, pageable);
        return PaginationUtils.toPageResponse(result, this::toResponseDTO);
    }

    public ClientResponseDTO getById(UUID id) {
        Client client = clientRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Client introuvable avec id: " + id));
        return toResponseDTO(client);
    }

    public ClientResponseDTO create(ClientRequestDTO dto) {
        validateBusinessRules(dto);

        Client client = new Client();
        applyDtoToEntity(dto, client);

        Client saved = clientRepository.save(client);
        auditLogService.log("CREATE", "CLIENT", saved.getId(), "Creation client: " + saved.getNom());
        return toResponseDTO(saved);
    }

    public ClientResponseDTO update(UUID id, ClientRequestDTO dto) {
        Client client = clientRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Client introuvable avec id: " + id));

        validateBusinessRules(dto);
        applyDtoToEntity(dto, client);

        Client updated = clientRepository.save(client);
        auditLogService.log("UPDATE", "CLIENT", updated.getId(), "Mise a jour client: " + updated.getNom());
        return toResponseDTO(updated);
    }

    public void delete(UUID id) {
        if (!clientRepository.existsById(id)) {
            throw new ResourceNotFoundException("Client introuvable avec id: " + id);
        }
        clientRepository.deleteById(id);
        auditLogService.log("DELETE", "CLIENT", id, "Suppression client");
    }

    private void validateBusinessRules(ClientRequestDTO dto) {
        if (dto.getTypeClient() == TypeClient.ENTREPRISE
                && (dto.getMatriculeFiscal() == null || dto.getMatriculeFiscal().isBlank())) {
            throw new InvalidClientDataException(
                    "Le matricule fiscal est obligatoire pour un client de type ENTREPRISE");
        }
        if (dto.getTypeClient() == TypeClient.PARTICULIER
                && (dto.getCin() == null || dto.getCin().isBlank())) {
            throw new InvalidClientDataException(
                    "Le CIN est obligatoire pour un client de type PARTICULIER");
        }
    }

    private void applyDtoToEntity(ClientRequestDTO dto, Client client) {
        client.setNom(dto.getNom());
        client.setTypeClient(dto.getTypeClient());
        client.setMatriculeFiscal(dto.getMatriculeFiscal());
        client.setCin(dto.getCin());
        client.setTelephone(dto.getTelephone());
        client.setEmail(dto.getEmail());
    }

    private ClientResponseDTO toResponseDTO(Client client) {
        return new ClientResponseDTO(
                client.getId(),
                client.getNom(),
                client.getTypeClient(),
                client.getMatriculeFiscal(),
                client.getCin(),
                client.getTelephone(),
                client.getEmail()
        );
    }
}
