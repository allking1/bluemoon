package com.project.bluemoon.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.AssignRoleRequest;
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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class AccountAdminControllerIntegrationTest {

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
    private Long targetUserId;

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
        appRoleRepository.save(new AppRole(RoleCode.MANAGER, "Ban quản lý"));
        appRoleRepository.save(new AppRole(RoleCode.ACCOUNTANT, "Kế toán"));
        AppRole userRole = appRoleRepository.save(new AppRole(RoleCode.USER, "Cư dân"));

        Person adminPerson = personRepository.save(new Person("Admin Boss"));
        UserAccount admin = new UserAccount("sysadmin", passwordEncoder.encode("adminpass"), AccountStatus.ACTIVE);
        admin.setPerson(adminPerson);
        admin.addRole(adminRole, null);
        accountRepository.save(admin);

        Person staffPerson = personRepository.save(new Person("Staff Member"));
        UserAccount staff = new UserAccount("staffuser", passwordEncoder.encode("staffpass"), AccountStatus.ACTIVE);
        staff.setPerson(staffPerson);
        staff.addRole(userRole, null);
        targetUserId = accountRepository.save(staff).getId();

        LoginRequest req = new LoginRequest("sysadmin", "adminpass");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();
        adminToken = objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    @Test
    @DisplayName("ADMIN gán role MANAGER cho tài khoản khác thành công")
    void testAssignRole_Success() throws Exception {
        AssignRoleRequest request = new AssignRoleRequest(RoleCode.MANAGER);

        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/roles")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", hasItem("MANAGER")));
    }

    @Test
    @DisplayName("ADMIN vô hiệu hóa tài khoản khác thành công")
    void testDisableAccount_Success() throws Exception {
        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/disable")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("reason", "Tạm đình chỉ tài khoản"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DISABLED")));
    }

    @Test
    @DisplayName("ADMIN kích hoạt lại tài khoản thành công")
    void testEnableAccount_Success() throws Exception {
        // Disable first
        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/disable")
                .header("Authorization", "Bearer " + adminToken));

        // Enable
        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/enable")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ACTIVE")));
    }
}
