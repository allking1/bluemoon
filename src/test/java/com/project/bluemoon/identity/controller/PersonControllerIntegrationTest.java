package com.project.bluemoon.identity.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.dto.request.CreatePersonRequest;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.request.UpdatePersonRequest;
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
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
    private String accountantToken;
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

        AppRole managerRole = appRoleRepository.findByRoleCode(RoleCode.MANAGER)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.MANAGER, "Ban quản lý")));
        AppRole accountantRole = appRoleRepository.findByRoleCode(RoleCode.ACCOUNTANT)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.ACCOUNTANT, "Kế toán")));
        AppRole userRole = appRoleRepository.findByRoleCode(RoleCode.USER)
                .orElseGet(() -> appRoleRepository.save(new AppRole(RoleCode.USER, "Cư dân")));

        Person mgrPerson = personRepository.save(new Person("Manager Person"));
        UserAccount manager = new UserAccount("mgr", passwordEncoder.encode("mgr123"), AccountStatus.ACTIVE);
        manager.setPerson(mgrPerson);
        manager.addRole(managerRole, null);
        accountRepository.save(manager);

        Person accPerson = personRepository.save(new Person("Accountant Person"));
        UserAccount accountant = new UserAccount("acc", passwordEncoder.encode("acc123"), AccountStatus.ACTIVE);
        accountant.setPerson(accPerson);
        accountant.addRole(accountantRole, null);
        accountRepository.save(accountant);

        Person userPerson = personRepository.save(new Person("Resident Person"));
        UserAccount regularUser = new UserAccount("user", passwordEncoder.encode("user123"), AccountStatus.ACTIVE);
        regularUser.setPerson(userPerson);
        regularUser.addRole(userRole, null);
        accountRepository.save(regularUser);

        managerToken = loginAndGetToken("mgr", "mgr123");
        accountantToken = loginAndGetToken("acc", "acc123");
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
                .andExpect(header().string("Location", startsWith("/api/v1/persons/")))
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.fullName", is("Đỗ Thị Mai")))
                .andExpect(jsonPath("$.identityNumber", is("079195000123")));
    }

    @Test
    @DisplayName("Tạo Person với ngày sinh ở tương lai bị từ chối 422 INVALID_DATE_OF_BIRTH")
    void testCreatePerson_FutureDateOfBirth_Returns422() throws Exception {
        CreatePersonRequest request = new CreatePersonRequest(
                "Future Person", LocalDate.now().plusDays(2), Gender.OTHER, null, null, null
        );

        mockMvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code", is("INVALID_DATE_OF_BIRTH")))
                .andExpect(jsonPath("$.errorCode", is("INVALID_DATE_OF_BIRTH")));
    }

    @Test
    @DisplayName("USER thường tạo hồ sơ Person bị từ chối 403 Forbidden kèm code FORBIDDEN")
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
                .andExpect(jsonPath("$.status", is(403)))
                .andExpect(jsonPath("$.code", is("FORBIDDEN")))
                .andExpect(jsonPath("$.errorCode", is("FORBIDDEN")));
    }

    @Test
    @DisplayName("MANAGER tra cứu danh sách Person qua GET /api/v1/persons theo PageResponse")
    void testSearchPersons_Success() throws Exception {
        mockMvc.perform(get("/api/v1/persons")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.page", is(0)))
                .andExpect(jsonPath("$.size", is(20)));
    }

    @Test
    @DisplayName("MANAGER tra cứu Person chỉ theo identityNumber trả về đúng người")
    void testSearchPersons_ByIdentityNumberOnly() throws Exception {
        Person p1 = new Person("Nguyen Van A");
        p1.setIdentityNumber("079195000111");
        personRepository.save(p1);

        Person p2 = new Person("Tran Thi B");
        p2.setIdentityNumber("079195000222");
        personRepository.save(p2);

        mockMvc.perform(get("/api/v1/persons")
                        .param("identityNumber", "079195000111")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()", is(1)))
                .andExpect(jsonPath("$.items[0].fullName", is("Nguyen Van A")))
                .andExpect(jsonPath("$.items[0].identityNumber", is("079195000111")))
                .andExpect(jsonPath("$.totalElements", is(1)));

        // Tìm theo tiền tố CCCD (như PersonPicker của frontend) phải trả về cả 2 bản ghi
        mockMvc.perform(get("/api/v1/persons")
                        .param("identityNumber", "079195")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()", is(2)))
                .andExpect(jsonPath("$.totalElements", is(2)));
    }

    @Test
    @DisplayName("ACCOUNTANT ACTIVE xem danh sách và chi tiết Person thành công, nhưng bị chặn POST/PUT 403")
    void testAccountantCanReadPersonsButCannotWrite() throws Exception {
        Person person = personRepository.save(new Person("Nguyen Thi Ke Toan"));

        mockMvc.perform(get("/api/v1/persons")
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());

        mockMvc.perform(get("/api/v1/persons/" + person.getId())
                        .header("Authorization", "Bearer " + accountantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName", is("Nguyen Thi Ke Toan")));

        CreatePersonRequest createReq = new CreatePersonRequest("New Person", null, null, null, null, null);
        mockMvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));

        UpdatePersonRequest updateReq = new UpdatePersonRequest(
                "Updated Name", null, null, null, null, null, person.getVersion());
        mockMvc.perform(put("/api/v1/persons/" + person.getId())
                        .header("Authorization", "Bearer " + accountantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
    }

    @Test
    @DisplayName("Cập nhật Person với số điện thoại tối đa 32 ký tự thành công, quá 32 ký tự trả về 400")
    void testUpdatePerson_PhoneNumberMax32() throws Exception {
        String phone32 = "01234567890123456789012345678901";
        Person person = new Person("Phone Test");
        person.setPhoneNumber(phone32);
        Person saved = personRepository.save(person);

        UpdatePersonRequest validReq = new UpdatePersonRequest(
                "Phone Test Updated", null, null, null, phone32, null, saved.getVersion());
        mockMvc.perform(put("/api/v1/persons/" + saved.getId())
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phoneNumber", is(phone32)));

        UpdatePersonRequest tooLongReq = new UpdatePersonRequest(
                "Phone Test Updated", null, null, null, phone32 + "9", null, saved.getVersion() + 1);
        mockMvc.perform(put("/api/v1/persons/" + saved.getId())
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tooLongReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("VALIDATION_FAILED")));
    }

    @Test
    @DisplayName("MANAGER cập nhật Person thành công khi version khớp")
    void testUpdatePerson_Success() throws Exception {
        Person person = new Person("Original Name");
        person.setIdentityNumber("079195000333");
        Person saved = personRepository.save(person);

        UpdatePersonRequest updateReq = new UpdatePersonRequest(
                "Updated Name", LocalDate.of(1990, 1, 1), Gender.FEMALE,
                "079195000333", "0901112223", "updated@example.com", saved.getVersion()
        );

        mockMvc.perform(put("/api/v1/persons/" + saved.getId())
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName", is("Updated Name")))
                .andExpect(jsonPath("$.version", is(saved.getVersion().intValue() + 1)));
    }

    @Test
    @DisplayName("MANAGER cập nhật Person thất bại 409 Conflict khi version không khớp")
    void testUpdatePerson_VersionConflict_Returns409() throws Exception {
        Person person = new Person("Original Name");
        person.setIdentityNumber("079195000444");
        Person saved = personRepository.save(person);

        UpdatePersonRequest updateReq = new UpdatePersonRequest(
                "Updated Name", LocalDate.of(1990, 1, 1), Gender.FEMALE,
                "079195000444", "0901112223", "updated@example.com", saved.getVersion() + 99L
        );

        mockMvc.perform(put("/api/v1/persons/" + saved.getId())
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.code", is("CONCURRENCY_CONFLICT")))
                .andExpect(jsonPath("$.errorCode", is("PERSON_VERSION_CONFLICT")));
    }

    @Test
    @DisplayName("Tài khoản PENDING dù có role MANAGER vẫn bị từ chối 403 Forbidden khi gọi API persons")
    void testPendingManagerAccessPersonEndpoint_Returns403() throws Exception {
        AppRole managerRole = appRoleRepository.findByRoleCode(RoleCode.MANAGER).orElseThrow();
        UserAccount pendingManager = new UserAccount("pending_mgr", passwordEncoder.encode("mgr123"), AccountStatus.PENDING_VERIFICATION);
        pendingManager.addRole(managerRole, null);
        accountRepository.save(pendingManager);

        String pendingToken = loginAndGetToken("pending_mgr", "mgr123");

        mockMvc.perform(get("/api/v1/persons")
                        .header("Authorization", "Bearer " + pendingToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Tạo nhân khẩu với tên rỗng trả về 400 Bad Request")
    void testCreatePerson_EmptyFullName_Returns400() throws Exception {
        CreatePersonRequest request = new CreatePersonRequest("", null, null, null, null, null);

        mockMvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is(400)));
    }

    @Test
    @DisplayName("Lấy chi tiết nhân khẩu không tồn tại trả về 404 Not Found")
    void testGetPerson_NotFound_Returns404() throws Exception {
        mockMvc.perform(get("/api/v1/persons/999999")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status", is(404)));
    }

    @Test
    @DisplayName("Tạo nhân khẩu trùng số CCCD trả về 409 Conflict")
    void testCreatePerson_DuplicateIdentityNumber_Returns409() throws Exception {
        CreatePersonRequest request1 = new CreatePersonRequest("Person A", null, null, "012345678901", null, null);
        mockMvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request1)))
                .andExpect(status().isCreated());

        CreatePersonRequest request2 = new CreatePersonRequest("Person B", null, null, "012345678901", null, null);
        mockMvc.perform(post("/api/v1/persons")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status", is(409)))
                .andExpect(jsonPath("$.code", is("DUPLICATE_RESOURCE")))
                .andExpect(jsonPath("$.errorCode", is("IDENTITY_NUMBER_EXISTS")));
    }
}
