package com.quincaillerie.gestion_equipement.repository;

import com.quincaillerie.gestion_equipement.entity.Categorie;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.UUID;

public interface CategorieRepository extends JpaRepository<Categorie, UUID>, JpaSpecificationExecutor<Categorie> {

    List<Categorie> findCategoriesByNom(String nom);

    List<Categorie> findCategoriesByDescriptionContainingIgnoreCase(String description);
}
