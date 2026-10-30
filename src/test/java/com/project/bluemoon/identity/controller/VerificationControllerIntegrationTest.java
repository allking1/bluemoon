package com.project.bluemoon.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.request.VerificationSubmitRequest;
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

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class VerificationControllerIntegrationTest {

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

    private String adminToken;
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

        AppRole adminRole = appRoleRepository.save(new AppRole(RoleCode.ADMIN, "Quản trị viên"));
        AppRole userRole = appRoleRepository.save(new AppRole(RoleCode.USER, "Cư dân"));

        Person adminPerson = personRepository.save(new Person("Admin Name"));
        UserAccount admin = new UserAccount("admin", passwordEncoder.encode("admin123"), AccountStatus.ACTIVE);
        admin.setPerson(adminPerson);
        admin.addRole(adminRole, null);
        accountRepository.save(admin);

        Person userPerson = personRepository.save(new Person("Regular Resident"));
        UserAccount regularUser = new UserAccount("reguser", passwordEncoder.encode("user123"), AccountStatus.ACTIVE);
        regularUser.setPerson(userPerson);
        regularUser.addRole(userRole, null);
        accountRepository.save(regularUser);

        adminToken = loginAndGetToken("admin", "admin123");
        userToken = loginAndGetToken("reguser", "user123");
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
    @DisplayName("Cư dân submit yêu cầu xác minh thành công")
    void testSubmitVerificationRequest() throws Exception {
        VerificationSubmitRequest request = new VerificationSubmitRequest("Resident Claim", "R-101");

        mockMvc.perform(post("/api/v1/verification-requests")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$.claimedFullName", is("Resident Claim")));
    }

    @Test
    @DisplayName("USER thường gọi API pending queue bị từ chối 403 Forbidden")
    void testUserAccessPendingQueue_Returns403() throws Exception {
        mockMvc.perform(get("/api/v1/verification-requests/pending")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)));
    }

    @Test
    @DisplayName("ADMIN xem hàng đợi pending queue thành công")
    void testAdminAccessPendingQueue_Returns200() throws Exception {
        mockMvc.perform(get("/api/v1/verification-requests/pending")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }
}
