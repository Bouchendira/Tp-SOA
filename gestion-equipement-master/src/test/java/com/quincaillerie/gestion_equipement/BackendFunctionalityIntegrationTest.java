package com.quincaillerie.gestion_equipement;

import com.quincaillerie.gestion_equipement.entity.Client;
import com.quincaillerie.gestion_equipement.entity.Employe;
import com.quincaillerie.gestion_equipement.entity.Location;
import com.quincaillerie.gestion_equipement.entity.Machine;
import com.quincaillerie.gestion_equipement.enums.EtatEquipement;
import com.quincaillerie.gestion_equipement.enums.RoleEmploye;
import com.quincaillerie.gestion_equipement.enums.StatutLocation;
import com.quincaillerie.gestion_equipement.enums.TypeClient;
import com.quincaillerie.gestion_equipement.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
class BackendFunctionalityIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private AuditLogRepository auditLogRepository;
    @Autowired
    private VenteRepository venteRepository;
    @Autowired
    private LocationRepository locationRepository;
    @Autowired
    private ArticleQuincaillerieRepository articleRepository;
    @Autowired
    private MachineRepository machineRepository;
    @Autowired
    private CategorieRepository categorieRepository;
    @Autowired
    private ClientRepository clientRepository;
    @Autowired
    private EmployeRepository employeRepository;

    private MockMvc mockMvc;

    private String adminToken;
    private String magasinierToken;
    private String agentToken;
    private String comptableToken;
    private String readOnlyToken;

    @BeforeEach
    void setup() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();

        auditLogRepository.deleteAll();
        venteRepository.deleteAll();
        locationRepository.deleteAll();
        articleRepository.deleteAll();
        machineRepository.deleteAll();
        categorieRepository.deleteAll();
        clientRepository.deleteAll();
        employeRepository.deleteAll();

        createUser("Admin", "11111111", "admin@test.tn", RoleEmploye.ADMINISTRATEUR);
        createUser("Magasinier", "22222222", "magasinier@test.tn", RoleEmploye.MAGASINIER);
        createUser("Agent", "33333333", "agent@test.tn", RoleEmploye.AGENT);
        createUser("Comptable", "44444444", "comptable@test.tn", RoleEmploye.COMPTABLE);
        createUser("ReadOnly", "55555555", "ro@test.tn", RoleEmploye.LECTURE_SEULE);

        adminToken = login("admin@test.tn");
        magasinierToken = login("magasinier@test.tn");
        agentToken = login("agent@test.tn");
        comptableToken = login("comptable@test.tn");
        readOnlyToken = login("ro@test.tn");
    }

    private Employe createUser(String nom, String cin, String email, RoleEmploye role) {
        Employe e = new Employe();
        e.setNom(nom);
        e.setCin(cin);
        e.setEmail(email);
        e.setMotDePasse(passwordEncoder.encode("Password123!"));
        e.setRole(role);
        return employeRepository.save(e);
    }

    private String login(String email) throws Exception {
        String body = """
                {"email":"%s","motDePasse":"Password123!"}
                """.formatted(email);
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    void openApiAndCorsAreAccessible() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Gestion Equipement API"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth").exists());

        mockMvc.perform(options("/api/machines")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
    }

    @Test
    void roleRulesAreEnforcedPerEndpoint() throws Exception {
        // LECTURE_SEULE can read lists, cannot write or view employes/audit-logs
        mockMvc.perform(get("/api/machines")
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/employes")
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/audit-logs")
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/categories")
                        .header("Authorization", "Bearer " + readOnlyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Test\",\"description\":\"Desc\"}"))
                .andExpect(status().isForbidden());

        // AGENT cannot create categories, COMPTABLE can read audit-logs but cannot create clients
        mockMvc.perform(post("/api/categories")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Test\",\"description\":\"Desc\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/audit-logs")
                        .header("Authorization", "Bearer " + comptableToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/clients")
                        .header("Authorization", "Bearer " + comptableToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nom\":\"Client\",\"typeClient\":\"PARTICULIER\",\"cin\":\"99887766\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeEditAndFilteringWork() throws Exception {
        MvcResult createRes = mockMvc.perform(post("/api/employes")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nom":"Nadia Mansour","cin":"77777777","email":"nadia@test.tn","telephone":"20999999","motDePasse":"Password123!","role":"AGENT"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String empId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(put("/api/employes/" + empId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nom":"Nadia Updated","cin":"77777777","email":"nadia@test.tn","telephone":"20888888","role":"MAGASINIER"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom").value("Nadia Updated"))
                .andExpect(jsonPath("$.role").value("MAGASINIER"));

        mockMvc.perform(get("/api/employes?search=nadia&role=MAGASINIER")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].email").value("nadia@test.tn"));
    }

    @Test
    void inventoryFiltersPaginationAndMaintenanceWork() throws Exception {
        String catId = createCategorie("Outillage");

        // Create 2 articles: one low stock (3 <= 5), one healthy stock (20 > 5)
        mockMvc.perform(post("/api/articles-quincaillerie")
                        .header("Authorization", "Bearer " + magasinierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nom":"Vis M8","prixVenteHT":12.0,"tauxTVA":19.0,"categorieId":"%s","quantiteStock":3,"unite":"boite","seuilReappro":5,"codeBarre":"CB-001"}
                                """.formatted(catId)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/articles-quincaillerie")
                        .header("Authorization", "Bearer " + magasinierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nom":"Marteau","prixVenteHT":25.0,"tauxTVA":19.0,"categorieId":"%s","quantiteStock":20,"unite":"piece","seuilReappro":5,"codeBarre":"CB-002"}
                                """.formatted(catId)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/articles-quincaillerie/low-stock")
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].nom").value("Vis M8"));

        // Create 2 machines and test maintenance + pagination + filtering
        String mac1 = createMachine(catId, "Betonniere A", "SN-101", 80.0);
        createMachine(catId, "Compresseur B", "SN-102", 60.0);

        mockMvc.perform(post("/api/machines/" + mac1 + "/maintenance")
                        .header("Authorization", "Bearer " + magasinierToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etat").value("EN_MAINTENANCE"));

        mockMvc.perform(get("/api/machines?etat=DISPONIBLE&page=0&size=1")
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].nom").value("Compresseur B"));

        mockMvc.perform(post("/api/machines/" + mac1 + "/fin-maintenance")
                        .header("Authorization", "Bearer " + magasinierToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etat").value("DISPONIBLE"));
    }

    @Test
    void rentalDateOverlapPricingOverdueAndCancellationWork() throws Exception {
        String catId = createCategorie("Engins");
        String macId = createMachine(catId, "Compacteur", "SN-201", 100.0);
        String clientId = createClient("Ahmed Ben Salah", "12345678");

        // Search client
        mockMvc.perform(get("/api/clients?search=ahmed")
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        LocalDate today = LocalDate.now();
        LocalDate plus3 = today.plusDays(3);
        LocalDate nextWeekStart = today.plusDays(7);
        LocalDate nextWeekEnd = today.plusDays(9);

        // Rent today -> +3 days: 3 * 100 = 300 HT, 19% TVA = 57, transport 20 => 377 TTC
        MvcResult rentalRes = mockMvc.perform(post("/api/locations")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":"%s","machineId":"%s","dateDebut":"%s","dateFinPrevue":"%s","caution":500.0,"fraisTransport":20.0,"modeLivraison":"LIVRAISON"}
                                """.formatted(clientId, macId, today, plus3)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.montantLocationHT").value(300.0))
                .andExpect(jsonPath("$.montantTotalTTC").value(377.0))
                .andReturn();
        String loc1Id = objectMapper.readTree(rentalRes.getResponse().getContentAsString()).get("id").asText();

        // Availability check: overlapping fails, next week succeeds
        mockMvc.perform(get("/api/machines/%s/disponibilite?dateDebut=%s&dateFin=%s"
                        .formatted(macId, today.plusDays(1), today.plusDays(2)))
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disponible").value(false));

        mockMvc.perform(get("/api/machines/%s/disponibilite?dateDebut=%s&dateFin=%s"
                        .formatted(macId, nextWeekStart, nextWeekEnd))
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.disponible").value(true));

        mockMvc.perform(get("/api/machines?availableFrom=%s&availableTo=%s".formatted(nextWeekStart, nextWeekEnd))
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // Overlapping booking rejected with 409
        mockMvc.perform(post("/api/locations")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":"%s","machineId":"%s","dateDebut":"%s","dateFinPrevue":"%s"}
                                """.formatted(clientId, macId, today.plusDays(1), today.plusDays(4))))
                .andExpect(status().isConflict());

        // Future booking next week succeeds even while LOUE today!
        MvcResult futureRes = mockMvc.perform(post("/api/locations")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clientId":"%s","machineId":"%s","dateDebut":"%s","dateFinPrevue":"%s"}
                                """.formatted(clientId, macId, nextWeekStart, nextWeekEnd)))
                .andExpect(status().isCreated())
                .andReturn();
        String futureLocId = objectMapper.readTree(futureRes.getResponse().getContentAsString()).get("id").asText();

        // Cancel future rental -> machine remains LOUE because loc1 is active today
        mockMvc.perform(post("/api/locations/" + futureLocId + "/annuler")
                        .header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ANNULEE"));

        mockMvc.perform(get("/api/machines/" + macId)
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etat").value("LOUE"));

        // Return active rental -> machine becomes DISPONIBLE
        mockMvc.perform(post("/api/locations/" + loc1Id + "/retour")
                        .header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("TERMINEE"));

        mockMvc.perform(get("/api/machines/" + macId)
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etat").value("DISPONIBLE"));

        // Seed an overdue rental directly and test ?statut=EN_COURS&overdue=true and penalty
        Machine macEntity = machineRepository.findById(UUID.fromString(macId)).orElseThrow();
        Client cliEntity = clientRepository.findById(UUID.fromString(clientId)).orElseThrow();
        Employe empEntity = employeRepository.findByEmail("agent@test.tn").orElseThrow();

        Location overdueLoc = new Location();
        overdueLoc.setClient(cliEntity);
        overdueLoc.setMachine(macEntity);
        overdueLoc.setEmploye(empEntity);
        overdueLoc.setDateDebut(today.minusDays(5));
        overdueLoc.setDateFinPrevue(today.minusDays(2));
        overdueLoc.setStatut(StatutLocation.EN_COURS);
        overdueLoc.setMontantLocationHT(300.0);
        overdueLoc.setMontantTotalTTC(357.0);
        overdueLoc = locationRepository.save(overdueLoc);

        macEntity.setEtat(EtatEquipement.LOUE);
        machineRepository.save(macEntity);

        mockMvc.perform(get("/api/locations?statut=EN_COURS&overdue=true")
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(overdueLoc.getId().toString()));

        mockMvc.perform(post("/api/locations/" + overdueLoc.getId() + "/retour")
                        .header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.penaliteRetard").value(40.0))
                .andExpect(jsonPath("$.montantTotalTTC").value(397.0));
    }

    @Test
    void saleCancellationRestoresStockAndAuditLogsRecordActions() throws Exception {
        String catId = createCategorie("Quincaillerie");
        String macId = createMachine(catId, "Scie", "SN-301", 50.0);
        String clientId = createClient("Societe BTP", "MF-123", true);

        MvcResult artRes = mockMvc.perform(post("/api/articles-quincaillerie")
                        .header("Authorization", "Bearer " + magasinierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nom":"Gants","prixVenteHT":10.0,"tauxTVA":19.0,"categorieId":"%s","quantiteStock":5,"unite":"paire","seuilReappro":2,"codeBarre":"CB-999"}
                                """.formatted(catId)))
                .andExpect(status().isCreated())
                .andReturn();
        String artId = objectMapper.readTree(artRes.getResponse().getContentAsString()).get("id").asText();

        MvcResult venteRes = mockMvc.perform(post("/api/ventes")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "clientId":"%s",
                                  "modePaiement":"CARTE",
                                  "fraisTransport":10.0,
                                  "lignes":[
                                    {"equipementId":"%s","quantite":5},
                                    {"equipementId":"%s","quantite":1}
                                  ]
                                }
                                """.formatted(clientId, artId, macId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("VALIDEE"))
                .andReturn();
        String venteId = objectMapper.readTree(venteRes.getResponse().getContentAsString()).get("id").asText();

        // Stock hit 0 -> RETIRE, machine -> VENDU
        mockMvc.perform(get("/api/articles-quincaillerie/" + artId)
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(jsonPath("$.quantiteStock").value(0))
                .andExpect(jsonPath("$.etat").value("RETIRE"));
        mockMvc.perform(get("/api/machines/" + macId)
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(jsonPath("$.etat").value("VENDU"));

        // Filter sales by today's date range
        LocalDate today = LocalDate.now();
        mockMvc.perform(get("/api/ventes?from=%s&to=%s".formatted(today, today))
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // Cancel sale -> restores stock and machine state
        mockMvc.perform(post("/api/ventes/" + venteId + "/annuler")
                        .header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ANNULEE"));

        mockMvc.perform(get("/api/articles-quincaillerie/" + artId)
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(jsonPath("$.quantiteStock").value(5))
                .andExpect(jsonPath("$.etat").value("DISPONIBLE"));
        mockMvc.perform(get("/api/machines/" + macId)
                        .header("Authorization", "Bearer " + readOnlyToken))
                .andExpect(jsonPath("$.etat").value("DISPONIBLE"));

        // Audit logs captured CREATE and CANCEL for VENTE
        mockMvc.perform(get("/api/audit-logs?entityType=VENTE&action=CANCEL")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].actorEmail").value("agent@test.tn"));
    }

    private String createCategorie(String nom) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/categories")
                        .header("Authorization", "Bearer " + magasinierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nom":"%s","description":"Desc %s"}
                                """.formatted(nom, nom)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }

    private String createMachine(String catId, String nom, String serial, double prixLocationJour) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/machines")
                        .header("Authorization", "Bearer " + magasinierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nom":"%s","prixVenteHT":1000.0,"tauxTVA":19.0,"categorieId":"%s","numeroSerie":"%s","prixLocationJourHT":%s,"caution":500.0}
                                """.formatted(nom, catId, serial, prixLocationJour)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode node = objectMapper.readTree(res.getResponse().getContentAsString());
        return node.get("id").asText();
    }

    private String createClient(String nom, String cin) throws Exception {
        return createClient(nom, cin, false);
    }

    private String createClient(String nom, String identifier, boolean entreprise) throws Exception {
        String payload = entreprise
                ? """
                  {"nom":"%s","typeClient":"ENTREPRISE","matriculeFiscal":"%s","email":"%s@test.tn"}
                  """.formatted(nom, identifier, identifier.toLowerCase())
                : """
                  {"nom":"%s","typeClient":"PARTICULIER","cin":"%s","email":"%s@test.tn"}
                  """.formatted(nom, identifier, identifier.toLowerCase());

        MvcResult res = mockMvc.perform(post("/api/clients")
                        .header("Authorization", "Bearer " + agentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
    }
}
