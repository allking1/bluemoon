package com.project.bluemoon.property;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.shared.time.TimeConstants;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MyUnitIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    void enforcesOwnerVisibilityRulesForCoOwnersFormerOwnersAndSubtenants() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String managerToken = createAccountAndLogin("MANAGER", null, suffix);

        LocalDate today = LocalDate.now(TimeConstants.BUSINESS_ZONE);
        LocalDate oldStart = today.minusMonths(6);
        LocalDate transferDate = today.minusMonths(2);

        long oldOwnerId = createPerson(managerToken, "Chu Cu " + suffix);
        long ownerAId = createPerson(managerToken, "Chu Moi A " + suffix);
        long ownerBId = createPerson(managerToken, "Chu Moi B " + suffix);
        long tenantId = createPerson(managerToken, "Nguoi Thue Lai " + suffix);
        long outsiderId = createPerson(managerToken, "Nguoi Khac " + suffix);

        String oldOwnerToken = createAccountAndLogin("USER", oldOwnerId, suffix + "O");
        String ownerAToken = createAccountAndLogin("USER", ownerAId, suffix + "A");
        String tenantToken = createAccountAndLogin("USER", tenantId, suffix + "T");
        String outsiderToken = createAccountAndLogin("USER", outsiderId, suffix + "X");

        long unitId = createActiveUnit(managerToken, "MU-" + suffix, (short) 5, "APARTMENT", "82.50");

        // Record old owner, then transfer to co-owners A (60%) and B (40%), billing representative A
        mvc.perform(post("/api/v1/units/{id}/ownerships", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "ownerPersonId", oldOwnerId,
                                "sharePercentage", 100,
                                "validFrom", oldStart.toString()))))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/v1/units/{id}/ownerships/transfer", unitId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "transferDate", transferDate.toString(),
                                "newOwners", List.of(
                                        Map.of("ownerPersonId", ownerAId, "sharePercentage", 60),
                                        Map.of("ownerPersonId", ownerBId, "sharePercentage", 40)),
                                "billingResponsiblePersonId", ownerAId))))
                .andExpect(status().isOk());

        // Subtenant household lives in the unit (NOT owner, NOT billing responsible)
        long householdId = createHousehold(managerToken, "HH-" + suffix, tenantId, transferDate.toString());
        mvc.perform(post("/api/v1/households/{id}/occupancies", householdId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitId", unitId,
                                "validFrom", transferDate.toString()))))
                .andExpect(status().isCreated());

        // 1. Current co-owner A sees unit + both CURRENT co-owners (A & B), NOT old owner
        mvc.perform(get("/api/v1/units/my")
                        .header("Authorization", "Bearer " + ownerAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(unitId))
                .andExpect(jsonPath("$[0].isBillingResponsible").value(true))
                .andExpect(jsonPath("$[0].canViewOwners").value(true))
                .andExpect(jsonPath("$[0].owners", hasSize(2)))
                .andExpect(jsonPath("$[0].owners[*].ownerFullName", hasItem("Chu Moi A " + suffix)))
                .andExpect(jsonPath("$[0].owners[*].ownerFullName", hasItem("Chu Moi B " + suffix)))
                .andExpect(jsonPath("$[0].relations", hasItem("OWNER")))
                .andExpect(jsonPath("$[0].relations", hasItem("BILLING_RESPONSIBLE")));

        // 2. Subtenant sees unit info, but canViewOwners=false, owners=null, isBillingResponsible=false
        mvc.perform(get("/api/v1/units/my/{unitId}", unitId)
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(unitId))
                .andExpect(jsonPath("$.unitCode").value("MU-" + suffix))
                .andExpect(jsonPath("$.isBillingResponsible").value(false))
                .andExpect(jsonPath("$.canViewOwners").value(false))
                .andExpect(jsonPath("$.owners").value(nullValue()))
                .andExpect(jsonPath("$.relations", hasItem("RESIDENT")));

        // 3. Former owner no longer owns/lives in unit -> empty list and 404 on direct lookup
        mvc.perform(get("/api/v1/units/my")
                        .header("Authorization", "Bearer " + oldOwnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/units/my/{unitId}", unitId)
                        .header("Authorization", "Bearer " + oldOwnerToken))
                .andExpect(status().isNotFound());

        // 4. Outsider gets 404; manager gets 403 on resident-only /units/my
        mvc.perform(get("/api/v1/units/my/{unitId}", unitId)
                        .header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/units/my")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isForbidden());
    }

    private long createPerson(String token, String fullName) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("fullName", fullName))))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(res.getResponse().getContentAsString()).path("id").asLong();
    }

    private long createActiveUnit(String token, String code, short floor, String type, String area) throws Exception {
        MvcResult createRes = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "unitCode", code,
                                "floorNumber", floor,
                                "unitType", type,
                                "billableAreaM2", area))))
                .andExpect(status().isCreated())
                .andReturn();
        long id = mapper.readTree(createRes.getResponse().getContentAsString()).path("id").asLong();
        mvc.perform(post("/api/v1/units/{id}/activate", id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        return id;
    }

    private long createHousehold(String token, String code, long headPersonId, String validFrom) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "householdCode", code,
                                "headPersonId", headPersonId,
                                "validFrom", validFrom))))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(res.getResponse().getContentAsString()).path("householdId").asLong();
    }

    private String createAccountAndLogin(String roleCode, Long personId, String suffix) throws Exception {
        String username = "mu_" + roleCode.toLowerCase() + "_" + suffix.toLowerCase();
        String rawPw = "TestPass@123";
        String hash = passwordEncoder.encode(rawPw);

        long resolvedPersonId;
        if (personId == null) {
            GeneratedKeyHolder pkh = new GeneratedKeyHolder();
            jdbc.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO person (full_name, version, created_at) VALUES (?, 0, UTC_TIMESTAMP(6))",
                        Statement.RETURN_GENERATED_KEYS);
                ps.setString(1, "Staff " + roleCode + " " + suffix);
                return ps;
            }, pkh);
            resolvedPersonId = Objects.requireNonNull(pkh.getKey()).longValue();
        } else {
            resolvedPersonId = personId;
        }

        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO user_account (username, password, person_id, status, failed_login_count, credentials_version, version, created_at) "
                            + "VALUES (?, ?, ?, 'ACTIVE', 0, 0, 0, UTC_TIMESTAMP(6))",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, username);
            ps.setString(2, hash);
            ps.setLong(3, resolvedPersonId);
            return ps;
        }, kh);
        long accountId = Objects.requireNonNull(kh.getKey()).longValue();
        jdbc.update(
                "INSERT INTO user_role (account_id, role_id, assigned_by_account_id, assigned_at) "
                        + "SELECT ?, role_id, NULL, UTC_TIMESTAMP(6) FROM app_role WHERE role_code = ?",
                accountId, roleCode);

        MvcResult loginRes = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("username", username, "password", rawPw))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = mapper.readTree(loginRes.getResponse().getContentAsString());
        return json.path("accessToken").asText();
    }
}
