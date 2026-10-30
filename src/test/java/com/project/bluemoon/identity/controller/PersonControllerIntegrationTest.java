package com.project.bluemoon.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.CreatePersonRequest;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.*;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class PersonControllerIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private Filter springSecurityFilterChain;

    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private AccountVerificationRequestRepository verificationRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PersonRepository personRepository;

    @Autowired
    private AppRoleRepository appRoleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String managerToken;
    private String userToken;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        auditLogRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        verificationRepository.deleteAll();
        accountRepository.deleteAll();
        personRepository.deleteAll();
        appRoleRepository.deleteAll();

        AppRole managerRole = appRoleRepository.save(new AppRole(RoleCode.MANAGER, "Ban quản lý"));
        AppRole userRole = appRoleRepository.save(new AppRole(RoleCode.USER, "Cư dân"));

        Person mgrPerson = personRepository.save(new Person("Manager Person"));
        UserAccount manager = new UserAccount("mgr", passwordEncoder.encode("mgr123"), AccountStatus.ACTIVE);
        manager.setPerson(mgrPerson);
        manager.addRole(managerRole, null);
        accountRepository.save(manager);

        Person userPerson = personRepository.save(new Person("Resident Person"));
        UserAccount regularUser = new UserAccount("user", passwordEncoder.encode("user123"), AccountStatus.ACTIVE);
        regularUser.setPerson(userPerson);
        regularUser.addRole(userRole, null);
        accountRepository.save(regularUser);

        managerToken = loginAndGetToken("mgr", "mgr123");
        userToken = loginAndGetToken("user", "user123");
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        LoginRequest req = new LoginRequest(username, password);
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test
    @DisplayName("MANAGER tạo hồ sơ Person mới thành công qua POST /api/v1/persons")
    void testManagerCreatePerson_Success() throws Exception {
        CreatePersonRequest request = new CreatePersonRequest(
                "Đỗ Thị Mai", LocalDate.of(1995, 8, 20), Gender.FEMALE,
                "079195000123", "0912345678", "mai@example.com"
        );

        mockMvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.fullName", is("Đỗ Thị Mai")))
                .andExpect(jsonPath("$.identityNumber", is("079195000123")));
    }

    @Test
    @DisplayName("USER thường tạo hồ sơ Person bị từ chối 403 Forbidden")
    void testUserCreatePerson_Returns403() throws Exception {
        CreatePersonRequest request = new CreatePersonRequest(
                "Đỗ Thị Mai", null, null, null, null, null
        );

        mockMvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").doesNotExist())
                .andExpect(jsonPath("$.status", is(403)));
    }

    @Test
    @DisplayName("MANAGER tra cứu danh sách Person qua GET /api/v1/persons")
    void testSearchPersons_Success() throws Exception {
        mockMvc.perform(get("/api/v1/persons")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }
}
