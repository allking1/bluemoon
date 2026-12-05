package com.project.bluemoon.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.request.VerificationReviewRequest;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@TestPropertySource(properties = "bluemoon.notification.events.enabled=false")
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
    private String pendingUserToken;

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

        UserAccount pendingUser = new UserAccount("pendinguser", passwordEncoder.encode("pending123"), AccountStatus.PENDING_VERIFICATION);
        accountRepository.save(pendingUser);

        adminToken = loginAndGetToken("admin", "admin123");
        userToken = loginAndGetToken("reguser", "user123");
        pendingUserToken = loginAndGetToken("pendinguser", "pending123");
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
    @DisplayName("Cư dân PENDING submit yêu cầu xác minh thành công")
    void testSubmitVerificationRequest() throws Exception {
        VerificationSubmitRequest request = new VerificationSubmitRequest("Resident Claim", "R-101");

        mockMvc.perform(post("/api/v1/verification-requests")
                        .header("Authorization", "Bearer " + pendingUserToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$.claimedFullName", is("Resident Claim")));
    }

    @Test
    @DisplayName("Tài khoản đã ACTIVE submit yêu cầu xác minh bị từ chối 409 Conflict")
    void testSubmitVerificationRequest_ActiveAccount_Returns409() throws Exception {
        VerificationSubmitRequest request = new VerificationSubmitRequest("Resident Claim", "R-101");

        mockMvc.perform(post("/api/v1/verification-requests")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.errorCode", is("ACCOUNT_NOT_ELIGIBLE")));
    }

    @Test
    @DisplayName("USER thường gọi API pending queue bị từ chối 403 Forbidden")
    void testUserAccessPendingQueue_Returns403() throws Exception {
        mockMvc.perform(get("/api/v1/verification-requests/pending")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status", is(403)))
                .andExpect(jsonPath("$.code", is("FORBIDDEN")))
                .andExpect(jsonPath("$.errorCode", is("FORBIDDEN")));
    }

    @Test
    @DisplayName("ADMIN xem hàng đợi pending queue thành công theo PageResponse")
    void testAdminAccessPendingQueue_Returns200() throws Exception {
        mockMvc.perform(get("/api/v1/verification-requests/pending")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(20)));
    }

    @Test
    @DisplayName("ADMIN duyệt đơn xác minh thành công: liên kết Person, kích hoạt ACTIVE và gán role USER")
    void testApproveVerificationRequest_FullFlow_Success() throws Exception {
        // 1. Pending user submit request
        VerificationSubmitRequest submitReq = new VerificationSubmitRequest("Resident Claim", "R-101");
        MvcResult submitRes = mockMvc.perform(post("/api/v1/verification-requests")
                        .header("Authorization", "Bearer " + pendingUserToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitReq)))
                .andExpect(status().isCreated())
                .andReturn();
        Long requestId = objectMapper.readTree(submitRes.getResponse().getContentAsString()).get("requestId").asLong();

        // 2. Tạo Person để liên kết
        Person person = personRepository.save(new Person("Resident Claim"));

        // 3. Admin duyệt đơn
        VerificationReviewRequest reviewReq = new VerificationReviewRequest(person.getId(), "DOC-REF-999", "Đã đối chiếu sổ cư dân");
        mockMvc.perform(post("/api/v1/verification-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reviewReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("APPROVED")))
                .andExpect(jsonPath("$.matchedPerson.personId", is(person.getId().intValue())));

        // 4. Kiểm tra DB: request, account và role
        AccountVerificationRequest reqInDb = verificationRepository.findById(requestId).orElseThrow();
        assertEquals(VerificationStatus.APPROVED, reqInDb.getStatus());
        assertEquals(person.getId(), reqInDb.getMatchedPerson().getId());
        assertNotNull(reqInDb.getReviewedAt());
        assertNotNull(reqInDb.getReviewedBy());

        UserAccount accInDb = accountRepository.findWithRolesByUsername("pendinguser").orElseThrow();
        assertEquals(AccountStatus.ACTIVE, accInDb.getStatus());
        assertNotNull(accInDb.getPerson());
        assertEquals(person.getId(), accInDb.getPerson().getId());
        assertTrue(accInDb.hasRole(RoleCode.USER), "Account sau khi duyệt phải có role USER");

        // 5. Duyệt lại đơn đã APPROVED phải trả về 422 Unprocessable Entity
        mockMvc.perform(post("/api/v1/verification-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reviewReq)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status", is(422)));
    }

    @Test
    @DisplayName("ADMIN từ chối đơn xác minh thành công: cập nhật REJECTED và giữ nguyên tài khoản PENDING")
    void testRejectVerificationRequest_FullFlow_Success() throws Exception {
        // 1. Pending user submit request
        VerificationSubmitRequest submitReq = new VerificationSubmitRequest("Fake Resident", "F-999");
        MvcResult submitRes = mockMvc.perform(post("/api/v1/verification-requests")
                        .header("Authorization", "Bearer " + pendingUserToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitReq)))
                .andExpect(status().isCreated())
                .andReturn();
        Long requestId = objectMapper.readTree(submitRes.getResponse().getContentAsString()).get("requestId").asLong();

        // 2. Admin từ chối đơn
        VerificationReviewRequest reviewReq = new VerificationReviewRequest(null, null, "Không tìm thấy hồ sơ cư dân");
        mockMvc.perform(post("/api/v1/verification-requests/" + requestId + "/reject")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reviewReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("REJECTED")))
                .andExpect(jsonPath("$.reviewReason", is("Không tìm thấy hồ sơ cư dân")));

        // 3. Kiểm tra DB
        AccountVerificationRequest reqInDb = verificationRepository.findById(requestId).orElseThrow();
        assertEquals(VerificationStatus.REJECTED, reqInDb.getStatus());
        assertNull(reqInDb.getMatchedPerson());
        assertNotNull(reqInDb.getReviewedAt());

        UserAccount accInDb = accountRepository.findByUsername("pendinguser").orElseThrow();
        assertEquals(AccountStatus.PENDING_VERIFICATION, accInDb.getStatus());
        assertNull(accInDb.getPerson());
    }

    @Test
    @DisplayName("User không có quyền ADMIN gọi API approve/reject bị từ chối 403 Forbidden")
    void testNonAdminApproveOrReject_Returns403() throws Exception {
        // Pending user submit request
        VerificationSubmitRequest submitReq = new VerificationSubmitRequest("Resident Claim", "R-101");
        MvcResult submitRes = mockMvc.perform(post("/api/v1/verification-requests")
                        .header("Authorization", "Bearer " + pendingUserToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitReq)))
                .andExpect(status().isCreated())
                .andReturn();
        Long requestId = objectMapper.readTree(submitRes.getResponse().getContentAsString()).get("requestId").asLong();

        VerificationReviewRequest reviewReq = new VerificationReviewRequest(1L, "REF", "Reason");

        // User thường gọi approve
        mockMvc.perform(post("/api/v1/verification-requests/" + requestId + "/approve")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reviewReq)))
                .andExpect(status().isForbidden());

        // User thường gọi reject
        mockMvc.perform(post("/api/v1/verification-requests/" + requestId + "/reject")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reviewReq)))
                .andExpect(status().isForbidden());
    }
}
