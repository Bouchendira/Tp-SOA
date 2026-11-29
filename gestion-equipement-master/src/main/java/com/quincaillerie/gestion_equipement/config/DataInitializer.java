package com.quincaillerie.gestion_equipement.config;

import com.quincaillerie.gestion_equipement.entity.Employe;
import com.quincaillerie.gestion_equipement.enums.RoleEmploye;
import com.quincaillerie.gestion_equipement.repository.EmployeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final EmployeRepository employeRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (employeRepository.count() > 0) {
            return;
        }

        List<Employe> defaults = List.of(
                buildEmploye("Ahmed Ben Ali", "10000001", "admin@quincaillerie.tn", "20111111", RoleEmploye.ADMINISTRATEUR),
                buildEmploye("Sami Trabelsi", "10000002", "magasinier@quincaillerie.tn", "20222222", RoleEmploye.MAGASINIER),
                buildEmploye("Yosra Chaabane", "10000003", "agent@quincaillerie.tn", "20333333", RoleEmploye.AGENT),
                buildEmploye("Mehdi Gharbi", "10000004", "comptable@quincaillerie.tn", "20444444", RoleEmploye.COMPTABLE),
                buildEmploye("Agent Lecture Seule", "10000005", "agent-ro@quincaillerie.tn", "20555555", RoleEmploye.LECTURE_SEULE)
        );
        employeRepository.saveAll(defaults);
    }

    private Employe buildEmploye(String nom, String cin, String email, String tel, RoleEmploye role) {
        Employe e = new Employe();
        e.setNom(nom);
        e.setCin(cin);
        e.setEmail(email);
        e.setTelephone(tel);
        e.setMotDePasse(passwordEncoder.encode("Password123!"));
        e.setRole(role);
        return e;
    }
}
