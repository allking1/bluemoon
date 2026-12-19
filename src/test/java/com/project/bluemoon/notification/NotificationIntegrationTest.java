package com.project.bluemoon.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.AccountVerificationRequest;
import com.project.bluemoon.identity.entity.AppRole;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AccountVerificationRequestRepository;
import com.project.bluemoon.identity.repository.AppRoleRepository;
import com.project.bluemoon.identity.repository.AuditLogRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.RefreshTokenRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.notification.api.NotificationApiCategory;
import com.project.bluemoon.notification.api.NotificationApiPriority;
import com.project.bluemoon.notification.api.NotificationPublisher;
import com.project.bluemoon.notification.api.SystemNotificationCommand;
import com.project.bluemoon.notification.dto.request.CreateNotificationRequest;
import com.project.bluemoon.notification.dto.request.UpdateNotificationRequest;
import com.project.bluemoon.notification.entity.NotificationCategory;
import com.project.bluemoon.notification.entity.NotificationPriority;
import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.entity.NotificationUnitAudience;
import com.project.bluemoon.notification.service.NotificationErrors;
import com.project.bluemoon.notification.service.NotificationManageService;
import com.project.bluemoon.property.dto.request.RecordOwnershipRequest;
import com.project.bluemoon.property.dto.request.SaveDraftUnitRequest;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.security.JwtTokenProvider;
import com.project.bluemoon.security.UserPrincipal;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.time.TimeConstants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class NotificationIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private Clock clock;
    @Autowired private JwtTokenProvider jwtTokenProvider;

    @Autowired private AppRoleRepository appRoleRepository;
    @Autowired private PersonRepository personRepository;
    @Autowired private UserAccountRepository accountRepository;
    @Autowired private AccountVerificationRequestRepository verificationRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @Autowired private NotificationManageService manageService;
    @Autowired private NotificationPublisher notificationPublisher;

    private LocalDate today;

    private UserAccount adminAccount;
    private UserAccount managerAccount;
    private UserAccount accountantAccount;
    private UserAccount residentFloor5Account;
    private UserAccount ownerFloor5Account;
    private UserAccount residentFloor6Account;
    private UserAccount pendingAccount;
    private UserAccount disabledAccount;

    private Person residentFloor5Person;
    private Person ownerFloor5Person;
    private Person residentFloor6Person;

    private String adminToken;
    private String managerToken;
    private String accountantToken;
    private String residentFloor5Token;
    private String ownerFloor5Token;
    private String residentFloor6Token;
    private String pendingToken;

    private Long unitFloor5ActiveId;
    private Long unitFloor5DraftId;
    private Long unitFloor6ActiveId;
    private Long householdFloor5Id;

    @BeforeEach
    void setUp() throws Exception {
        cleanupAll();
        today = LocalDate.now(clock.withZone(TimeConstants.BUSINESS_ZONE));

        AppRole adminRole = ensureRole(RoleCode.ADMIN, "Quản trị viên");
        AppRole managerRole = ensureRole(RoleCode.MANAGER, "Ban quản lý");
        AppRole accountantRole = ensureRole(RoleCode.ACCOUNTANT, "Kế toán");
        AppRole userRole = ensureRole(RoleCode.USER, "Cư dân");

        adminAccount = createAccount("notif_admin", "Admin Notif", AccountStatus.ACTIVE, adminRole);
        managerAccount = createAccount("notif_manager", "Manager Notif", AccountStatus.ACTIVE, managerRole);
        accountantAccount = createAccount("notif_accountant", "Accountant Notif", AccountStatus.ACTIVE, accountantRole);

        residentFloor5Account = createAccount("notif_res5", "Resident Floor 5", AccountStatus.ACTIVE, userRole);
        residentFloor5Person = residentFloor5Account.getPerson();

        ownerFloor5Account = createAccount("notif_own5", "Owner Floor 5", AccountStatus.ACTIVE, userRole);
        ownerFloor5Person = ownerFloor5Account.getPerson();

        residentFloor6Account = createAccount("notif_res6", "Resident Floor 6", AccountStatus.ACTIVE, userRole);
        residentFloor6Person = residentFloor6Account.getPerson();

        pendingAccount = createPendingAccount("notif_pending");
        disabledAccount = createAccount("notif_disabled", "Disabled User", AccountStatus.DISABLED, userRole);

        adminToken = login("notif_admin");
        managerToken = login("notif_manager");
        accountantToken = login("notif_accountant");
        residentFloor5Token = login("notif_res5");
        ownerFloor5Token = login("notif_own5");
        residentFloor6Token = login("notif_res6");
        pendingToken = login("notif_pending");

        // Tạo căn hộ Tầng 5 (ACTIVE), Tầng 5 (DRAFT), Tầng 6 (ACTIVE)
        unitFloor5ActiveId = createAndActivateUnit("N-501", 5, new BigDecimal("75.00"));
        unitFloor5DraftId = createDraftUnit("N-502", 5);
        unitFloor6ActiveId = createAndActivateUnit("N-601", 6, new BigDecimal("80.00"));

        // Gán sở hữu Tầng 5 cho ownerFloor5Person (không cư trú trực tiếp)
        recordOwnership(unitFloor5ActiveId, ownerFloor5Person.getId(), today.minusDays(10));

        // Tạo hộ ở Tầng 5 cho residentFloor5Person và gắn cư trú
        householdFloor5Id = createHousehold("HH-N501", residentFloor5Person.getId(), today.minusDays(10));
        moveIn(householdFloor5Id, unitFloor5ActiveId, today.minusDays(5));

        // Tạo hộ ở Tầng 6 cho residentFloor6Person
        Long householdFloor6Id = createHousehold("HH-N601", residentFloor6Person.getId(), today.minusDays(10));
        moveIn(householdFloor6Id, unitFloor6ActiveId, today.minusDays(5));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        cleanupAll();
    }

    @Test
    @DisplayName("Kiểm tra phân quyền HTTP 401 và 403 trên Inbox và Manage API")
    void authorizationBoundaries_enforced() throws Exception {
        mvc.perform(get("/api/v1/notifications/my"))
                .andExpect(status().isUnauthorized());

        // PENDING_VERIFICATION không được phép gọi /my/**
        mvc.perform(get("/api/v1/notifications/my")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/notifications/my/unread-count")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/notifications/my/1/read")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/notifications/my/read-all")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());

        // DISABLED bị JwtAuthenticationFilter từ chối token -> 401
        UserAccount loadedDisabled = accountRepository.findWithRolesById(disabledAccount.getId()).orElseThrow();
        String forgedDisabledJwt = jwtTokenProvider.generateAccessToken(
                loadedDisabled, UUID.randomUUID().toString());
        mvc.perform(get("/api/v1/notifications/my")
                        .header("Authorization", "Bearer " + forgedDisabledJwt))
                .andExpect(status().isUnauthorized());

        // Validation DTO sai -> 400 VALIDATION_FAILED; page/size sai -> 422 INVALID_PAGE
        CreateNotificationRequest blankTitleReq = new CreateNotificationRequest(
                " ", "Body", NotificationCategory.GENERAL, NotificationPriority.NORMAL,
                NotificationTargetType.ALL_ACTIVE_ACCOUNTS, null, null, null, null, false);
        mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(blankTitleReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_FAILED")));

        mvc.perform(get("/api/v1/notifications/my?page=-1&size=20")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode", is(NotificationErrors.INVALID_PAGE)));

        // USER không được phép quản lý/tạo thông báo
        CreateNotificationRequest req = new CreateNotificationRequest(
                "Test", "Body", NotificationCategory.GENERAL, NotificationPriority.NORMAL,
                NotificationTargetType.ALL_ACTIVE_ACCOUNTS, null, null, null, null, false);
        mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + residentFloor5Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("MANAGER/ADMIN/ACCOUNTANT tạo nháp, sửa version, xóa nháp và phát hành hợp lệ")
    void draftLifecycle_updateOptimisticLock_deleteAndPublish() throws Exception {
        // ACCOUNTANT tạo DRAFT
        CreateNotificationRequest createReq = new CreateNotificationRequest(
                "Nháp thông báo phí",
                "Nội dung nháp ban đầu",
                NotificationCategory.BILLING,
                NotificationPriority.NORMAL,
                NotificationTargetType.BY_ROLE,
                null,
                List.of("USER"),
                null,
                null,
                false
        );
        MvcResult createdRes = mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("DRAFT")))
                .andExpect(jsonPath("$.version", is(0)))
                .andReturn();
        long draftId = mapper.readTree(createdRes.getResponse().getContentAsString()).get("messageId").asLong();

        // MANAGER cập nhật DRAFT với version=0
        UpdateNotificationRequest updateReq = new UpdateNotificationRequest(
                0L,
                "Thông báo bảo trì đã sửa",
                "Nội dung cập nhật",
                NotificationCategory.MAINTENANCE,
                NotificationPriority.IMPORTANT,
                NotificationTargetType.BY_HOUSEHOLD,
                null,
                List.of(householdFloor5Id.toString()),
                null,
                null
        );
        mvc.perform(put("/api/v1/notifications/" + draftId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title", is("Thông báo bảo trì đã sửa")))
                .andExpect(jsonPath("$.version", is(1)))
                .andExpect(jsonPath("$.targetType", is("BY_HOUSEHOLD")));

        // Gửi lại version cũ 0 -> 409 NOTIFICATION_VERSION_CONFLICT
        mvc.perform(put("/api/v1/notifications/" + draftId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(updateReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is(NotificationErrors.NOTIFICATION_VERSION_CONFLICT)));

        // ADMIN phát hành bản nháp
        mvc.perform(post("/api/v1/notifications/" + draftId + "/publish")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PUBLISHED")))
                .andExpect(jsonPath("$.recipientCount", is(1)))
                .andExpect(jsonPath("$.publishedAt", notNullValue()));

        // Sửa / xóa / phát hành lại bản đã PUBLISHED -> 409 NOTIFICATION_ALREADY_PUBLISHED
        mvc.perform(post("/api/v1/notifications/" + draftId + "/publish")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is(NotificationErrors.NOTIFICATION_ALREADY_PUBLISHED)));

        mvc.perform(delete("/api/v1/notifications/" + draftId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is(NotificationErrors.NOTIFICATION_ALREADY_PUBLISHED)));

        // Tạo thêm nháp khác rồi xóa thành công
        MvcResult deletableRes = mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn();
        long deletableId = mapper.readTree(deletableRes.getResponse().getContentAsString()).get("messageId").asLong();

        mvc.perform(delete("/api/v1/notifications/" + deletableId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/notifications/" + deletableId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Lọc gửi theo Tầng, Căn, Hộ phân tách đúng cư dân vs chủ sở hữu và bỏ qua DRAFT/DISABLED")
    void targetFiltering_floorUnitHousehold_resolvesExactActiveRecipients() throws Exception {
        // 1. BY_FLOOR [5] với RESIDENTS_ONLY -> chỉ residentFloor5Account nhận được
        CreateNotificationRequest floor5Residents = new CreateNotificationRequest(
                "Thông báo cư dân tầng 5",
                "Chỉ cư dân tầng 5",
                NotificationCategory.MAINTENANCE,
                NotificationPriority.NORMAL,
                NotificationTargetType.BY_FLOOR,
                NotificationUnitAudience.RESIDENTS_ONLY,
                List.of("5"),
                null,
                null,
                true
        );
        mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(floor5Residents)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recipientCount", is(1)));

        mvc.perform(get("/api/v1/notifications/my/unread-count")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount", is(1)));
        mvc.perform(get("/api/v1/notifications/my/unread-count")
                        .header("Authorization", "Bearer " + ownerFloor5Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount", is(0)));
        mvc.perform(get("/api/v1/notifications/my/unread-count")
                        .header("Authorization", "Bearer " + residentFloor6Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount", is(0)));

        // 2. BY_UNIT [unitFloor5ActiveId] với ALL_RELATED -> cả residentFloor5 và ownerFloor5 đều nhận
        CreateNotificationRequest unit5All = new CreateNotificationRequest(
                "Thông báo căn N-501",
                "Cả chủ sở hữu và cư dân",
                NotificationCategory.GENERAL,
                NotificationPriority.IMPORTANT,
                NotificationTargetType.BY_UNIT,
                NotificationUnitAudience.ALL_RELATED,
                List.of(unitFloor5ActiveId.toString()),
                null,
                null,
                true
        );
        mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(unit5All)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recipientCount", is(2)));

        mvc.perform(get("/api/v1/notifications/my/unread-count")
                        .header("Authorization", "Bearer " + ownerFloor5Token))
                .andExpect(jsonPath("$.unreadCount", is(1)));
        mvc.perform(get("/api/v1/notifications/my/unread-count")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(jsonPath("$.unreadCount", is(2)));

        // 3. Căn DRAFT hoặc người nhận chỉ là PENDING/DISABLED -> 409 NOTIFICATION_EMPTY_RECIPIENTS
        CreateNotificationRequest emptyTarget = new CreateNotificationRequest(
                "Căn nháp",
                "Không có người nhận",
                NotificationCategory.GENERAL,
                NotificationPriority.NORMAL,
                NotificationTargetType.BY_UNIT,
                NotificationUnitAudience.ALL_RELATED,
                List.of(unitFloor5DraftId.toString()),
                null,
                null,
                true
        );
        mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(emptyTarget)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is(NotificationErrors.NOTIFICATION_EMPTY_RECIPIENTS)));
    }

    @Test
    @DisplayName("Hộp thư cá nhân hỗ trợ lọc, đếm chưa đọc, đánh dấu đọc idempotent, read-all và chống IDOR")
    void inboxOperations_readIdempotentReadAllAndAntiIdor() throws Exception {
        CreateNotificationRequest req1 = new CreateNotificationRequest(
                "Tin chung", "Nội dung 1", NotificationCategory.GENERAL, NotificationPriority.NORMAL,
                NotificationTargetType.SPECIFIC_ACCOUNTS, null,
                List.of(residentFloor5Account.getId().toString(), ownerFloor5Account.getId().toString()),
                null, null, true);
        CreateNotificationRequest req2 = new CreateNotificationRequest(
                "Tin bảo trì", "Nội dung 2", NotificationCategory.MAINTENANCE, NotificationPriority.URGENT,
                NotificationTargetType.SPECIFIC_ACCOUNTS, null,
                List.of(residentFloor5Account.getId().toString()),
                null, null, true);

        mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req1)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req2)))
                .andExpect(status().isCreated());

        MvcResult inboxRes = mvc.perform(get("/api/v1/notifications/my?unreadOnly=true&category=MAINTENANCE")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].title", is("Tin bảo trì")))
                .andReturn();
        long res5MaintRecipientId = mapper.readTree(inboxRes.getResponse().getContentAsString())
                .get("items").get(0).get("recipientId").asLong();

        // Owner Floor 5 cố đọc recipientId của Resident Floor 5 -> 404
        mvc.perform(post("/api/v1/notifications/my/" + res5MaintRecipientId + "/read")
                        .header("Authorization", "Bearer " + ownerFloor5Token))
                .andExpect(status().isNotFound());

        // Resident Floor 5 đánh dấu đọc 2 lần -> idempotent giữ nguyên readAt
        MvcResult firstRead = mvc.perform(post("/api/v1/notifications/my/" + res5MaintRecipientId + "/read")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read", is(true)))
                .andExpect(jsonPath("$.readAt", notNullValue()))
                .andReturn();
        String firstReadAt = mapper.readTree(firstRead.getResponse().getContentAsString()).get("readAt").asText();

        mvc.perform(post("/api/v1/notifications/my/" + res5MaintRecipientId + "/read")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read", is(true)))
                .andExpect(jsonPath("$.readAt", is(firstReadAt)));

        // read-all chỉ đánh dấu phần còn lại của residentFloor5 (1 bản ghi), ownerFloor5 vẫn còn 1 chưa đọc
        mvc.perform(post("/api/v1/notifications/my/read-all")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.markedCount", is(1)));

        mvc.perform(get("/api/v1/notifications/my/unread-count")
                        .header("Authorization", "Bearer " + residentFloor5Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount", is(0)));

        mvc.perform(get("/api/v1/notifications/my/unread-count")
                        .header("Authorization", "Bearer " + ownerFloor5Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount", is(1)));

        // Kiểm tra readCount trong API quản lý tăng lên đúng
        mvc.perform(get("/api/v1/notifications?category=MAINTENANCE")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].recipientCount", is(1)))
                .andExpect(jsonPath("$.items[0].readCount", is(1)));
    }

    @Test
    @DisplayName("Hai luồng đồng thời phát hành cùng DRAFT chỉ 1 thành công, luồng còn lại nhận 409")
    void concurrentPublish_sameDraft_onlyOneSucceeds() throws Exception {
        CreateNotificationRequest draftReq = new CreateNotificationRequest(
                "Phát hành đồng thời",
                "Test concurrency",
                NotificationCategory.GENERAL,
                NotificationPriority.NORMAL,
                NotificationTargetType.BY_ROLE,
                null,
                List.of("USER"),
                null,
                null,
                false
        );
        MvcResult created = mvc.perform(post("/api/v1/notifications")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(draftReq)))
                .andExpect(status().isCreated())
                .andReturn();
        long draftId = mapper.readTree(created.getResponse().getContentAsString()).get("messageId").asLong();

        UserAccount loadedManager = accountRepository.findWithRolesById(managerAccount.getId()).orElseThrow();
        UserPrincipal managerPrincipal = UserPrincipal.create(loadedManager);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            futures.add(pool.submit(() -> {
                Authentication auth = new UsernamePasswordAuthenticationToken(
                        managerPrincipal, null, managerPrincipal.getAuthorities());
                SecurityContextHolder.getContext().setAuthentication(auth);
                try {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    manageService.publish(draftId);
                    return true;
                } catch (ConflictException ex) {
                    assertEquals(NotificationErrors.NOTIFICATION_ALREADY_PUBLISHED, ex.getCode());
                    return false;
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        int successes = 0;
        int conflicts = 0;
        for (Future<Boolean> f : futures) {
            if (Boolean.TRUE.equals(f.get(10, TimeUnit.SECONDS))) {
                successes++;
            } else {
                conflicts++;
            }
        }
        pool.shutdown();

        assertEquals(1, successes);
        assertEquals(1, conflicts);
    }

    @Test
    @DisplayName("BM-022c: Duyệt xác minh tự động gửi thông báo sau commit và dedupKey chặn trùng lặp")
    void verificationApprovalEvent_andDedupKey() throws Exception {
        Person candidatePerson = personRepository.saveAndFlush(new Person("Candidate Person"));
        AccountVerificationRequest vr = new AccountVerificationRequest(pendingAccount, "Candidate Person", "N-501");
        vr.setSubmittedAt(Instant.now(clock));
        vr = verificationRepository.saveAndFlush(vr);

        String approvePayload = """
                {
                  "matchedPersonId": %d,
                  "evidenceRef": "CCCD-TEST-001",
                  "reviewReason": "Đối chiếu khớp thông tin"
                }
                """.formatted(candidatePerson.getId());

        mvc.perform(post("/api/v1/verification-requests/" + vr.getId() + "/approve")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approvePayload))
                .andExpect(status().isOk());

        // Đăng nhập lại bằng tài khoản vừa được duyệt (bây giờ đã ACTIVE) và kiểm tra Inbox
        String approvedToken = login("notif_pending");
        mvc.perform(get("/api/v1/notifications/my")
                        .header("Authorization", "Bearer " + approvedToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].category", hasItem("VERIFICATION")))
                .andExpect(jsonPath("$.items[0].title", is("Tài khoản đã được xác minh")));

        // Kiểm tra NotificationPublisher với dedupKey chống gửi trùng
        int first = notificationPublisher.publishSystemNotification(new SystemNotificationCommand(
                NotificationApiCategory.BILLING,
                NotificationApiPriority.IMPORTANT,
                "Hóa đơn tháng 12",
                "Chi tiết hóa đơn",
                List.of(residentFloor5Account.getId(), disabledAccount.getId()),
                "INVOICE",
                555L,
                "BILLING_TEST:555"
        ));
        int second = notificationPublisher.publishSystemNotification(new SystemNotificationCommand(
                NotificationApiCategory.BILLING,
                NotificationApiPriority.IMPORTANT,
                "Hóa đơn tháng 12",
                "Chi tiết hóa đơn",
                List.of(residentFloor5Account.getId()),
                "INVOICE",
                555L,
                "BILLING_TEST:555"
        ));
        assertEquals(1, first);
        assertEquals(0, second);
    }

    @Test
    @DisplayName("Đăng ký tài khoản mới qua POST /api/v1/auth/register tự động gửi thông báo xác minh cho ADMIN")
    void registrationPublishesVerificationSubmittedNotificationToAdmin() throws Exception {
        String registerJson = """
                {
                  "username": "brand_new_resident",
                  "password": "Password123",
                  "claimedFullName": "Nguyễn Cư Dân Mới",
                  "claimedUnitCode": "A-101"
                }
                """;
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/notifications/my")
                        .param("category", "VERIFICATION")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.items[0].sourceType", is("SYSTEM")))
                .andExpect(jsonPath("$.items[0].referenceType", is("VERIFICATION_REQUEST")));
    }

    private AppRole ensureRole(RoleCode code, String name) {
        return appRoleRepository.findByRoleCode(code)
                .orElseGet(() -> appRoleRepository.saveAndFlush(new AppRole(code, name)));
    }

    private UserAccount createAccount(String username, String fullName, AccountStatus status, AppRole role) {
        Person person = personRepository.saveAndFlush(new Person(fullName));
        UserAccount account = new UserAccount(username, passwordEncoder.encode("Secret123!"), status);
        account.setPerson(person);
        account.addRole(role, null);
        return accountRepository.saveAndFlush(account);
    }

    private UserAccount createPendingAccount(String username) {
        UserAccount account = new UserAccount(username, passwordEncoder.encode("Secret123!"), AccountStatus.PENDING_VERIFICATION);
        return accountRepository.saveAndFlush(account);
    }

    private String login(String username) throws Exception {
        MvcResult res = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LoginRequest(username, "Secret123!"))))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private Long createDraftUnit(String unitCode, int floorNumber) throws Exception {
        SaveDraftUnitRequest req = new SaveDraftUnitRequest(unitCode, (short) floorNumber, UnitType.APARTMENT, new BigDecimal("70.00"));
        MvcResult res = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    private Long createAndActivateUnit(String unitCode, int floorNumber, BigDecimal area) throws Exception {
        SaveDraftUnitRequest req = new SaveDraftUnitRequest(unitCode, (short) floorNumber, UnitType.APARTMENT, area);
        MvcResult res = mvc.perform(post("/api/v1/units")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode created = mapper.readTree(res.getResponse().getContentAsString());
        long unitId = created.get("id").asLong();
        mvc.perform(post("/api/v1/units/" + unitId + "/activate")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk());
        return unitId;
    }

    private void recordOwnership(Long unitId, Long personId, LocalDate validFrom) throws Exception {
        RecordOwnershipRequest req = new RecordOwnershipRequest(personId, new BigDecimal("100.00"), validFrom, null);
        mvc.perform(post("/api/v1/units/" + unitId + "/ownerships")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isCreated());
    }

    private Long createHousehold(String code, Long headPersonId, LocalDate validFrom) throws Exception {
        CreateHouseholdRequest req = new CreateHouseholdRequest(code, headPersonId, validFrom);
        MvcResult res = mvc.perform(post("/api/v1/households")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(res.getResponse().getContentAsString()).get("householdId").asLong();
    }

    private void moveIn(Long householdId, Long unitId, LocalDate validFrom) throws Exception {
        MoveInRequest req = new MoveInRequest(unitId, validFrom);
        mvc.perform(post("/api/v1/households/" + householdId + "/occupancies")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isCreated());
    }

    private void cleanupAll() {
        jdbcTemplate.execute("DELETE FROM notification_recipient");
        jdbcTemplate.execute("DELETE FROM notification_message_target");
        jdbcTemplate.execute("DELETE FROM notification_message");
        jdbcTemplate.execute("DELETE FROM parking_card");
        jdbcTemplate.execute("DELETE FROM household_occupancy");
        jdbcTemplate.execute("DELETE FROM household_occupancy_change");
        jdbcTemplate.execute("DELETE FROM household_membership");
        jdbcTemplate.execute("DELETE FROM household_change");
        jdbcTemplate.execute("DELETE FROM household");
        jdbcTemplate.execute("DELETE FROM residency_lock");
        jdbcTemplate.execute("DELETE FROM billing_responsibility");
        jdbcTemplate.execute("DELETE FROM unit_ownership");
        jdbcTemplate.execute("DELETE FROM unit");
        auditLogRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        verificationRepository.deleteAll();
        accountRepository.deleteAll();
        personRepository.deleteAll();
    }
}
