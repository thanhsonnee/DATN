package com.gym.billing;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.http.Header;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bảo lưu hợp đồng: duyệt thì ngày hết hạn lùi đúng số ngày bảo lưu, từ chối thì giữ nguyên.
 * Số tiền hội viên đã trả không đổi nên bảo lưu không đụng tới hóa đơn hay khoản thu.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BaoLuuKeoDaiHopDongTest {

    @Container
    @SuppressWarnings("resource")
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("gymdb_test").withUsername("gym").withPassword("test");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("app.jwt.secret", () -> "chuoi-bi-mat-danh-rieng-cho-kiem-thu-du-32-ky-tu");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;

    private String tokenHoiVien, tokenLeTan;
    private int registrationId;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.basePath = "/api/v1";

        jdbc.execute("SET session_replication_role = replica");
        jdbc.execute("TRUNCATE persons, users, members, employees, registrations, "
                   + "session_credit_ledger, invoices, payments, cash_shifts "
                   + "RESTART IDENTITY CASCADE");
        jdbc.execute("SET session_replication_role = DEFAULT");
        for (String seq : new String[]{"member_code_seq", "registration_code_seq",
                                       "invoice_no_seq", "payment_no_seq"}) {
            jdbc.execute("ALTER SEQUENCE " + seq + " RESTART 1");
        }

        tokenHoiVien = dangKy("Nguyen Van An", "0912345678");

        dangKy("Vu Thi Mai", "0987654321");
        jdbc.update("UPDATE users SET primary_role = 'RECEPTIONIST' WHERE username = ?", "0987654321");
        Long personId = jdbc.queryForObject(
                "SELECT person_id FROM users WHERE username = ?", Long.class, "0987654321");
        jdbc.update("INSERT INTO employees(person_id, employee_code, department, start_date) "
                  + "VALUES (?, 'EM-018', 'FRONT_DESK', CURRENT_DATE)", personId);
        tokenLeTan = dangNhap("0987654321");

        Long idGoi = jdbc.queryForObject(
                "SELECT id FROM memberships WHERE code = 'FIT-06M'", Long.class);
        registrationId = given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("membershipId", idGoi))
                .when().post("/registrations").then().statusCode(201)
                .extract().path("id");

        // Mọi khoản thu (kể cả chuyển khoản) phải thuộc một ca nên lễ tân mở ca trước
        given().header(auth(tokenLeTan))
                .when().post("/billing/cash-shifts/open").then().statusCode(201);
        // Thu đủ tiền bằng BANK_TRANSFER → hợp đồng ACTIVE, có ngày hết hạn
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("method", "BANK_TRANSFER"))
                .when().post("/billing/registrations/" + registrationId + "/confirm")
                .then().statusCode(200);
    }

    @Test
    @DisplayName("Duyệt bảo lưu lùi ngày hết hạn đúng số ngày bảo lưu")
    void duyetBaoLuuLuiNgayHetHan() {
        LocalDate hetHanTruoc = ngayHetHan();
        assertThat(hetHanTruoc).as("Hợp đồng đã kích hoạt nên có ngày hết hạn").isNotNull();

        xinBaoLuu(LocalDate.now().plusDays(10), 20);
        duyetBaoLuu(true);

        assertThat(ngayHetHan()).isEqualTo(hetHanTruoc.plusDays(20));
        assertThat(trangThaiBaoLuu()).as("Chưa tới ngày bảo lưu nên chờ job đêm khóa")
                .isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("Từ chối bảo lưu thì ngày hết hạn giữ nguyên")
    void tuChoiBaoLuuGiuNguyenNgayHetHan() {
        LocalDate hetHanTruoc = ngayHetHan();

        xinBaoLuu(LocalDate.now().plusDays(10), 20);
        duyetBaoLuu(false);

        assertThat(ngayHetHan()).isEqualTo(hetHanTruoc);
        assertThat(trangThaiBaoLuu()).isEqualTo("REJECTED");
    }

    // ==================================================== tiện ích

    private LocalDate ngayHetHan() {
        return jdbc.queryForObject("SELECT end_date FROM registrations WHERE id = ?",
                java.sql.Date.class, registrationId).toLocalDate();
    }

    private String trangThaiBaoLuu() {
        return jdbc.queryForObject("SELECT freeze_status FROM registrations WHERE id = ?",
                String.class, registrationId);
    }

    private void xinBaoLuu(LocalDate tu, int soNgay) {
        given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("fromDate", tu.toString(),
                             "toDate", tu.plusDays(soNgay - 1L).toString(),
                             "reason", "Ly do bao luu", "reasonType", "PERSONAL"))
                .when().post("/registrations/" + registrationId + "/freeze")
                .then().statusCode(200);
    }

    private void duyetBaoLuu(boolean duyet) {
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("approved", duyet, "reason", "Quyet dinh cua le tan"))
                .when().post("/registrations/" + registrationId + "/freeze/decision")
                .then().statusCode(200);
    }

    private String dangKy(String hoTen, String sdt) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("fullName", hoTen, "phone", sdt, "password", "MatKhau@2026"))
                .when().post("/auth/register").then().statusCode(201)
                .extract().path("accessToken");
    }

    private String dangNhap(String sdt) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("username", sdt, "password", "MatKhau@2026"))
                .when().post("/auth/login").then().statusCode(200)
                .extract().path("accessToken");
    }

    private Header auth(String token) {
        return new Header("Authorization", "Bearer " + token);
    }
}
