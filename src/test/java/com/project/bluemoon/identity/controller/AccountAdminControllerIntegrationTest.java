package com.project.bluemoon.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.AssignRoleRequest;
import com.project.bluemoon.identity.dto.request.DisableAccountRequest;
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
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

        AppRole adminRole = appRoleRepository.findByRoleCode(RoleCode.ADMIN)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.ADMIN, "Quản trị viên")));
        AppRole userRole = appRoleRepository.findByRoleCode(RoleCode.USER)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.USER, "Cư dân")));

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
    @DisplayName("ADMIN gán role cho tài khoản PENDING_VERIFICATION bị từ chối 409 Conflict")
    void testAssignRole_TargetAccountNotActive_Returns409() throws Exception {
        UserAccount pendingAcc = new UserAccount("pending_user", passwordEncoder.encode("pass"), AccountStatus.PENDING_VERIFICATION);
        Long pendingId = accountRepository.save(pendingAcc).getId();

        AssignRoleRequest request = new AssignRoleRequest(RoleCode.MANAGER);

        mockMvc.perform(post("/api/v1/admin/accounts/" + pendingId + "/roles")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.errorCode", is("ACCOUNT_NOT_ACTIVE")));
    }

    @Test
    @DisplayName("ADMIN vô hiệu hóa tài khoản khác thành công qua query param (tương thích ngược)")
    void testDisableAccount_Success() throws Exception {
        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/disable")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("reason", "Tạm đình chỉ tài khoản"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DISABLED")));
    }

    @Test
    @DisplayName("ADMIN vô hiệu hóa tài khoản khác thành công qua JSON body DisableAccountRequest")
    void testDisableAccount_WithJsonBody_Success() throws Exception {
        DisableAccountRequest body = new DisableAccountRequest("Vi phạm nội quy chung cư");

        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/disable")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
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

    @Test
    @DisplayName("Tài khoản bị vô hiệu hóa khi dùng token gọi API trả về 401 Unauthorized do token bị từ chối")
    void testDisableAccount_DisabledUserTokenReturns401OnProtectedApi() throws Exception {
        // Staff user đăng nhập lấy token
        LoginRequest req = new LoginRequest("staffuser", "staffpass");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();
        String staffToken = objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();

        // Ban đầu staffuser gọi /me thành công 200
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk());

        // Admin vô hiệu hóa tài khoản staffuser
        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/disable")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("reason", "Tạm khóa kiểm tra"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DISABLED")));

        // Staffuser dùng token cũ gọi lại /me trả về 401 Unauthorized do filter chặn account DISABLED
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)));
    }

    @Test
    @DisplayName("User không có quyền ADMIN gọi API /api/v1/admin/** bị từ chối 403 Forbidden")
    void testNonAdminAccessAdminEndpoints_Returns403() throws Exception {
        LoginRequest req = new LoginRequest("staffuser", "staffpass");
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();
        String staffToken = objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();

        // Thử disable account khác
        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/disable")
                        .header("Authorization", "Bearer " + staffToken)
                        .param("reason", "Hacking attempt"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")))
                .andExpect(jsonPath("$.errorCode", is("FORBIDDEN")));

        // Thử gán role
        AssignRoleRequest roleReq = new AssignRoleRequest(RoleCode.ADMIN);
        mockMvc.perform(post("/api/v1/admin/accounts/" + targetUserId + "/roles")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(roleReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));

        // Thử xem danh sách hoặc chi tiết tài khoản
        mockMvc.perform(get("/api/v1/admin/accounts")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
    }

    @Test
    @DisplayName("ADMIN liệt kê, lọc và xem chi tiết tài khoản thành công qua GET /api/v1/admin/accounts")
    void testListAndGetAccounts_Success() throws Exception {
        UserAccount pending = new UserAccount("pending_acc", passwordEncoder.encode("pass"), AccountStatus.PENDING_VERIFICATION);
        accountRepository.save(pending);

        // Liệt kê tất cả theo PageResponse
        mockMvc.perform(get("/api/v1/admin/accounts")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.totalElements", is(3)));

        // Lọc theo username + status + role
        mockMvc.perform(get("/api/v1/admin/accounts")
                        .param("username", "STAFF")
                        .param("status", "ACTIVE")
                        .param("role", "USER")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].accountId", is(targetUserId.intValue())))
                .andExpect(jsonPath("$.items[0].username", is("staffuser")))
                .andExpect(jsonPath("$.items[0].person.fullName", is("Staff Member")));

        // Xem chi tiết theo ID
        mockMvc.perform(get("/api/v1/admin/accounts/" + targetUserId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId", is(targetUserId.intValue())))
                .andExpect(jsonPath("$.username", is("staffuser")))
                .andExpect(jsonPath("$.roles", hasItem("USER")));

        // Xem chi tiết ID không tồn tại -> 404
        mockMvc.perform(get("/api/v1/admin/accounts/999999")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));
    }

    @Test
    @DisplayName("ADMIN thao tác trên tài khoản không tồn tại trả về 404 Not Found")
    void testAdminActions_NonExistentAccount_Returns404() throws Exception {
        Long nonExistentId = 999999L;

        // Vô hiệu hóa tài khoản không tồn tại
        mockMvc.perform(post("/api/v1/admin/accounts/" + nonExistentId + "/disable")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("reason", "Not found check"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)));

        // Gán role cho tài khoản không tồn tại
        AssignRoleRequest roleReq = new AssignRoleRequest(RoleCode.MANAGER);
        mockMvc.perform(post("/api/v1/admin/accounts/" + nonExistentId + "/roles")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(roleReq)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)));
    }
}
