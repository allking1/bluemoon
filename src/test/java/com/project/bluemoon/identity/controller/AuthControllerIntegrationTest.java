package com.project.bluemoon.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.ChangePasswordRequest;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.request.RefreshTokenRequest;
import com.project.bluemoon.identity.dto.request.RegisterRequest;
import com.project.bluemoon.identity.entity.*;
import com.project.bluemoon.identity.repository.*;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class AuthControllerIntegrationTest {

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
    private AppRoleRepository appRoleRepository;

    @Autowired
    private PersonRepository personRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilter(springSecurityFilterChain)
                .build();

        auditLogRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        verificationRepository.deleteAll();
        accountRepository.deleteAll();
        personRepository.deleteAll();

        // Ensure user role exists
        AppRole userRole = appRoleRepository.findByRoleCode(RoleCode.USER)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.USER, "Cư dân")));

        // Seed active test user
        Person person = new Person("Test User Real");
        Person savedPerson = personRepository.save(person);

        UserAccount user = new UserAccount("testuser", passwordEncoder.encode("password123"), AccountStatus.ACTIVE);
        user.setPerson(savedPerson);
        user.addRole(userRole, null);
        accountRepository.save(user);
    }

    @Test
    @DisplayName("API POST /api/v1/auth/login thành công trả về access token và user profile")
    void testLogin_Success() throws Exception {
        LoginRequest request = new LoginRequest("testuser", "password123");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.tokenType").doesNotExist())
                .andExpect(jsonPath("$.user.accountId").doesNotExist())
                .andExpect(jsonPath("$.user.createdAt").doesNotExist())
                .andExpect(jsonPath("$.user.username", is("testuser")))
                .andExpect(jsonPath("$.user.status", is("ACTIVE")))
                .andExpect(jsonPath("$.user.person.fullName", is("Test User Real")))
                .andExpect(jsonPath("$.user.person.personId").doesNotExist())
                .andExpect(cookie().exists("refresh_token"))
                .andExpect(cookie().httpOnly("refresh_token", true))
                .andExpect(cookie().path("refresh_token", "/api/v1/auth"));
    }

    @Test
    @DisplayName("API POST /api/v1/auth/login sai mật khẩu trả về 401 ProblemDetail")
    void testLogin_WrongPassword_Returns401() throws Exception {
        LoginRequest request = new LoginRequest("testuser", "wrongpassword");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").doesNotExist())
                .andExpect(jsonPath("$.title", is("Unauthorized")))
                .andExpect(jsonPath("$.status", is(401)));
    }

    @Test
    @DisplayName("API POST /api/v1/auth/register thành công tạo tài khoản PENDING_VERIFICATION")
    void testRegister_Success() throws Exception {
        RegisterRequest request = new RegisterRequest("newresident", "pass123456", "Phan Văn E", "E-1002");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username", is("newresident")))
                .andExpect(jsonPath("$.status", is("PENDING_VERIFICATION")))
                .andExpect(jsonPath("$.accountId").doesNotExist())
                .andExpect(jsonPath("$.createdAt").doesNotExist());
    }

    @Test
    @DisplayName("API GET /api/v1/auth/me với Bearer token trả về thông tin danh tính")
    void testGetMe_WithValidToken_Returns200() throws Exception {
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();

        String responseBody = loginResult.getResponse().getContentAsString();
        String accessToken = objectMapper.readTree(responseBody).get("accessToken").asText();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username", is("testuser")))
                .andExpect(jsonPath("$.status", is("ACTIVE")));
    }

    @Test
    @DisplayName("Truy cập protected API không có Authorization header trả về 401 ProblemDetail kèm code UNAUTHORIZED")
    void testProtectedEndpoint_WithoutToken_Returns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").doesNotExist())
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.title", is("Unauthorized")))
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")))
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));
    }

    @Test
    @DisplayName("Đăng nhập sai 5 lần liên tiếp từ một IP - IP đó bị khóa, IP khác vẫn đăng nhập được")
    void testLogin_LockoutAfter5FailedAttempts() throws Exception {
        LoginRequest wrongRequest = new LoginRequest("testuser", "wrongpassword");

        // Thử đăng nhập sai 5 lần liên tiếp
        for (int i = 1; i <= 5; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(wrongRequest)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.title", is("Unauthorized")));
        }

        // failed_login_count được commit vào DB thật, nhưng chưa khóa toàn tài khoản
        UserAccount account = accountRepository.findByUsername("testuser").orElseThrow();
        assertEquals(5, account.getFailedLoginCount());
        assertNull(account.getLockedUntil());

        // Lần thứ 6 từ cùng IP dù nhập đúng mật khẩu vẫn bị từ chối
        LoginRequest correctRequest = new LoginRequest("testuser", "password123");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(correctRequest)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title", is("Account Locked")))
                .andExpect(jsonPath("$.detail", is("Tài khoản tạm thời bị khóa do đăng nhập sai nhiều lần")));

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(request -> {
                            request.setRemoteAddr("10.9.8.7");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(correctRequest)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Đăng nhập sai rồi đăng nhập đúng sẽ reset failedLoginCount về 0")
    void testLogin_ResetFailedCountOnSuccessfulLogin() throws Exception {
        LoginRequest wrongRequest = new LoginRequest("testuser", "wrongpassword");

        // Thử đăng nhập sai 2 lần
        for (int i = 1; i <= 2; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(wrongRequest)))
                    .andExpect(status().isUnauthorized());
        }

        UserAccount accountAfterFailures = accountRepository.findByUsername("testuser").orElseThrow();
        assertEquals(2, accountAfterFailures.getFailedLoginCount());

        // Đăng nhập đúng mật khẩu
        LoginRequest correctRequest = new LoginRequest("testuser", "password123");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(correctRequest)))
                .andExpect(status().isOk());

        // Kiểm tra failedLoginCount đã được reset về 0 và lockedUntil là null
        UserAccount accountAfterSuccess = accountRepository.findByUsername("testuser").orElseThrow();
        assertEquals(0, accountAfterSuccess.getFailedLoginCount());
        assertNull(accountAfterSuccess.getLockedUntil());
    }

    @Test
    @DisplayName("Đăng nhập sai đồng thời 5 luồng không gây 409 và vẫn khóa đúng sau 5 lần")
    void testLogin_ConcurrentWrongPasswords_SerializesAndLocksWithout409() throws Exception {
        int threads = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        String payload = objectMapper.writeValueAsString(new LoginRequest("testuser", "wrongpassword"));

        try {
            for (int i = 0; i < threads; i++) {
                Callable<Integer> task = () -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return mockMvc.perform(post("/api/v1/auth/login")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(payload))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                };
                futures.add(executor.submit(task));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            for (Future<Integer> future : futures) {
                assertEquals(401, future.get(10, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }

        UserAccount account = accountRepository.findByUsername("testuser").orElseThrow();
        assertEquals(5, account.getFailedLoginCount());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title", is("Account Locked")));
    }

    @Test
    @DisplayName("Tái sử dụng refresh token cũ bị phát hiện: thu hồi toàn bộ family, xóa cookie và từ chối token mới")
    void testRefresh_ReuseDetected_RevokesFamilyAndRejectsNewToken() throws Exception {
        // 1. Đăng nhập để lấy cookie refresh_token đầu tiên
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        Cookie cookie1 = loginResult.getResponse().getCookie("refresh_token");
        assertNotNull(cookie1);
        String token1 = cookie1.getValue();

        // 2. Refresh lần 1 hợp lệ -> token1 chuyển thành used, nhận cookie token2
        MvcResult refresh1Result = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", token1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(cookie().exists("refresh_token"))
                .andReturn();

        Cookie cookie2 = refresh1Result.getResponse().getCookie("refresh_token");
        assertNotNull(cookie2);
        String token2 = cookie2.getValue();

        // 3. Tái sử dụng token1 đã qua sử dụng -> bị phát hiện reuse, trả về 401 và xóa cookie
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", token1)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")))
                .andExpect(jsonPath("$.detail", containsString("đã qua sử dụng")))
                .andExpect(jsonPath("$.detail", not(containsString("mật khẩu"))))
                .andExpect(cookie().maxAge("refresh_token", 0));

        // Kiểm tra DB: toàn bộ token trong family đã được cập nhật revoked_at và revoke_reason = REUSE_DETECTED
        var allTokens = refreshTokenRepository.findAll();
        assertEquals(2, allTokens.size());
        for (RefreshToken t : allTokens) {
            assertNotNull(t.getRevokedAt(), "Token trong family phải bị thu hồi");
            assertEquals("REUSE_DETECTED", t.getRevokeReason());
        }

        // Kiểm tra DB: audit log REFRESH_REUSE_DETECTED đã được ghi nhận
        boolean hasReuseAudit = auditLogRepository.findAll().stream()
                .anyMatch(a -> "REFRESH_REUSE_DETECTED".equals(a.getActionCode()));
        assertTrue(hasReuseAudit, "Phải có audit log ghi nhận REFRESH_REUSE_DETECTED");

        // 4. Token mới nhất (token2) lúc này cũng phải bị từ chối vì cả family đã bị thu hồi
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", token2)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title", is("Unauthorized")));
    }

    @Test
    @DisplayName("Xoay vòng refresh token nhiều lần qua HttpOnly cookie: token cũ chuyển used, chỉ có 1 token mở")
    void testRefresh_MultipleRotations_Success() throws Exception {
        // 1. Đăng nhập lấy token1 qua cookie
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        String token1 = loginResult.getResponse().getCookie("refresh_token").getValue();

        // 2. Refresh lần 1 (token1 -> token2)
        MvcResult refresh1Result = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", token1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(cookie().exists("refresh_token"))
                .andReturn();

        String token2 = refresh1Result.getResponse().getCookie("refresh_token").getValue();

        // 3. Refresh lần 2 (token2 -> token3)
        MvcResult refresh2Result = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", token2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(cookie().exists("refresh_token"))
                .andReturn();

        String token3 = refresh2Result.getResponse().getCookie("refresh_token").getValue();
        assertNotNull(token3);

        // Kiểm tra tính bất biến: 3 token cùng family, đúng 1 token mở (usedAt == null && revokedAt == null)
        var allTokens = refreshTokenRepository.findAll();
        assertEquals(3, allTokens.size());

        String familyId = allTokens.get(0).getFamilyId();
        assertTrue(allTokens.stream().allMatch(t -> familyId.equals(t.getFamilyId())),
                "Tất cả token sau xoay vòng phải thuộc cùng một familyId");

        long openCount = allTokens.stream()
                .filter(t -> t.getUsedAt() == null && t.getRevokedAt() == null)
                .count();
        assertEquals(1, openCount, "Chỉ được phép có duy nhất 1 token mở trong family");

        long usedCount = allTokens.stream()
                .filter(t -> t.getUsedAt() != null && t.getRevokedAt() == null)
                .count();
        assertEquals(2, usedCount, "2 token trước đó phải được đánh dấu đã dùng (usedAt != null)");
    }

    @Test
    @DisplayName("Đăng ký tài khoản với mật khẩu dài hơn 20 ký tự trả về 400 Bad Request")
    void testRegister_PasswordExceeds20Chars_Returns400() throws Exception {
        RegisterRequest request = new RegisterRequest("longpassuser", "123456789012345678901", "User Name", "A-101");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errors.password", containsString("Mật khẩu phải từ 6 đến 20 ký tự")));
    }

    @Test
    @DisplayName("Đăng ký tài khoản với mật khẩu đúng 20 ký tự thành công 201 Created")
    void testRegister_PasswordExactly20Chars_Success() throws Exception {
        RegisterRequest request = new RegisterRequest("exact20passuser", "12345678901234567890", "User Name", "A-101");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username", is("exact20passuser")));
    }

    @Test
    @DisplayName("Đổi mật khẩu với mật khẩu mới dài hơn 20 ký tự trả về 400 Bad Request")
    void testChangePassword_PasswordExceeds20Chars_Returns400() throws Exception {
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();
        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();

        ChangePasswordRequest changeReq = new ChangePasswordRequest("password123", "123456789012345678901");

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(changeReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)))
                .andExpect(jsonPath("$.errors.newPassword", containsString("Mật khẩu mới phải từ 6 đến 20 ký tự")));
    }

    @Test
    @DisplayName("Đổi mật khẩu với mật khẩu mới đúng 20 ký tự thành công 200 OK")
    void testChangePassword_PasswordExactly20Chars_Success() throws Exception {
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();
        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();

        ChangePasswordRequest changeReq = new ChangePasswordRequest("password123", "12345678901234567890");

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(changeReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message", is("Đổi mật khẩu thành công. Vui lòng đăng nhập lại")));
    }

    @Test
    @DisplayName("API POST /api/v1/auth/logout với cookie thu hồi token family và xóa cookie")
    void testLogout_WithCookie_RevokesFamilyAndClearsCookie() throws Exception {
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();

        String rawCookie = loginResult.getResponse().getCookie("refresh_token").getValue();
        assertNotNull(rawCookie);

        // Gọi logout kèm cookie
        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(new Cookie("refresh_token", rawCookie)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message", is("Đăng xuất thành công")))
                .andExpect(cookie().maxAge("refresh_token", 0));

        // Token trong DB đã có revokedAt và revokeReason = LOGOUT
        var allTokens = refreshTokenRepository.findAll();
        assertEquals(1, allTokens.size());
        assertNotNull(allTokens.get(0).getRevokedAt());
        assertEquals("LOGOUT", allTokens.get(0).getRevokeReason());

        // Sử dụng lại token đó để refresh bị từ chối 401
        RefreshTokenRequest refreshReq = new RefreshTokenRequest(rawCookie);
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(refreshReq)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("API POST /api/v1/auth/logout-all tăng credentialsVersion và làm vô hiệu hóa token hiện tại")
    void testLogoutAll_IncrementsCredentialsVersion_InvalidatesAccessToken() throws Exception {
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();

        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();
        String refreshToken = loginResult.getResponse().getCookie("refresh_token").getValue();

        // Gọi logout-all với Bearer token
        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message", is("Đã đăng xuất khỏi tất cả thiết bị")))
                .andExpect(cookie().maxAge("refresh_token", 0));

        // Kiểm tra DB: credentialsVersion tăng lên 1
        UserAccount account = accountRepository.findByUsername("testuser").orElseThrow();
        assertEquals(1, account.getCredentialsVersion());

        // Kiểm tra DB: tất cả refresh tokens bị thu hồi với LOGOUT_ALL
        var tokens = refreshTokenRepository.findAll();
        for (RefreshToken t : tokens) {
            assertNotNull(t.getRevokedAt());
            assertEquals("LOGOUT_ALL", t.getRevokeReason());
        }

        // Access token cũ không còn gọi được /me nữa (bị trả 401 do credentialsVersion cũ)
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());

        // Refresh token cũ cũng không dùng được nữa
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", refreshToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Đổi mật khẩu sai mật khẩu cũ trả về 401 Unauthorized")
    void testChangePassword_WrongOldPassword_Returns401() throws Exception {
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();
        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();

        ChangePasswordRequest changeReq = new ChangePasswordRequest("wrongpass", "newpass123");
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(changeReq)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.detail", containsString("không chính xác")));
    }

    @Test
    @DisplayName("Đổi mật khẩu thành công làm vô hiệu access token cũ và đăng nhập được bằng mật khẩu mới")
    void testChangePassword_Success_InvalidatesOldTokenAndAllowsNewLogin() throws Exception {
        LoginRequest loginRequest = new LoginRequest("testuser", "password123");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();
        String accessToken = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("accessToken").asText();

        ChangePasswordRequest changeReq = new ChangePasswordRequest("password123", "newsecurepass");
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(changeReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message", is("Đổi mật khẩu thành công. Vui lòng đăng nhập lại")));

        // Access token cũ gọi /me bị từ chối 401
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());

        // Đăng nhập bằng mật khẩu cũ bị từ chối 401
        LoginRequest oldLogin = new LoginRequest("testuser", "password123");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(oldLogin)))
                .andExpect(status().isUnauthorized());

        // Đăng nhập bằng mật khẩu mới thành công 200
        LoginRequest newLogin = new LoginRequest("testuser", "newsecurepass");
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newLogin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", notNullValue()));
    }

    @Test
    @DisplayName("API GET /api/v1/auth/me/capabilities chưa đăng nhập trả về 401 UNAUTHORIZED")
    void testGetCapabilities_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me/capabilities"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")))
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));
    }

    @Test
    @DisplayName("API GET /api/v1/auth/me/capabilities trả về đúng danh sách view theo trạng thái và vai trò")
    void testGetCapabilities_ByStatusAndRole() throws Exception {
        // 1. USER (ACTIVE) -> HOME, PROFILE
        String userToken = loginAndGetToken("testuser", "password123");
        mockMvc.perform(get("/api/v1/auth/me/capabilities")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username", is("testuser")))
                .andExpect(jsonPath("$.status", is("ACTIVE")))
                .andExpect(jsonPath("$.defaultView", is("HOME")))
                .andExpect(jsonPath("$.views", contains("HOME", "PROFILE")));

        // 2. PENDING_VERIFICATION -> chỉ PENDING_VERIFICATION
        UserAccount pendingUser = new UserAccount("pending_cap", passwordEncoder.encode("pass123"), AccountStatus.PENDING_VERIFICATION);
        accountRepository.save(pendingUser);
        String pendingToken = loginAndGetToken("pending_cap", "pass123");
        mockMvc.perform(get("/api/v1/auth/me/capabilities")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PENDING_VERIFICATION")))
                .andExpect(jsonPath("$.defaultView", is("PENDING_VERIFICATION")))
                .andExpect(jsonPath("$.views", contains("PENDING_VERIFICATION")));

        // 3. MANAGER -> HOME, PROFILE, UNITS, HOUSEHOLDS, PERSONS
        AppRole managerRole = appRoleRepository.findByRoleCode(RoleCode.MANAGER)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.MANAGER, "Ban quản lý")));
        Person mgrPerson = personRepository.save(new Person("Manager Cap"));
        UserAccount manager = new UserAccount("mgr_cap", passwordEncoder.encode("pass123"), AccountStatus.ACTIVE);
        manager.setPerson(mgrPerson);
        manager.addRole(managerRole, null);
        accountRepository.save(manager);
        String mgrToken = loginAndGetToken("mgr_cap", "pass123");
        mockMvc.perform(get("/api/v1/auth/me/capabilities")
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultView", is("HOME")))
                .andExpect(jsonPath("$.views", contains("HOME", "PROFILE", "UNITS", "HOUSEHOLDS", "PERSONS")))
                .andExpect(jsonPath("$.viewCapabilities[2].view", is("UNITS")))
                .andExpect(jsonPath("$.viewCapabilities[2].write", is(true)));

        // 4. ACCOUNTANT -> HOME, PROFILE, UNITS(read-only), HOUSEHOLDS(read-only), PERSONS(read-only)
        AppRole accountantRole = appRoleRepository.findByRoleCode(RoleCode.ACCOUNTANT)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.ACCOUNTANT, "Kế toán")));
        Person accPerson = personRepository.save(new Person("Accountant Cap"));
        UserAccount accountant = new UserAccount("acc_cap", passwordEncoder.encode("pass123"), AccountStatus.ACTIVE);
        accountant.setPerson(accPerson);
        accountant.addRole(accountantRole, null);
        accountRepository.save(accountant);
        String accToken = loginAndGetToken("acc_cap", "pass123");
        mockMvc.perform(get("/api/v1/auth/me/capabilities")
                        .header("Authorization", "Bearer " + accToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.views", contains("HOME", "PROFILE", "UNITS", "HOUSEHOLDS", "PERSONS")))
                .andExpect(jsonPath("$.viewCapabilities[2].write", is(false)))
                .andExpect(jsonPath("$.viewCapabilities[4].view", is("PERSONS")))
                .andExpect(jsonPath("$.viewCapabilities[4].write", is(false)));

        // 5. ADMIN -> HOME, PROFILE, PERSONS, VERIFICATIONS, ACCOUNTS
        AppRole adminRole = appRoleRepository.findByRoleCode(RoleCode.ADMIN)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.ADMIN, "Quản trị viên")));
        Person adminPerson = personRepository.save(new Person("Admin Cap"));
        UserAccount admin = new UserAccount("admin_cap", passwordEncoder.encode("pass123"), AccountStatus.ACTIVE);
        admin.setPerson(adminPerson);
        admin.addRole(adminRole, null);
        accountRepository.save(admin);
        String adminToken = loginAndGetToken("admin_cap", "pass123");
        mockMvc.perform(get("/api/v1/auth/me/capabilities")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.views", contains("HOME", "PROFILE", "PERSONS", "VERIFICATIONS", "ACCOUNTS")));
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
}
