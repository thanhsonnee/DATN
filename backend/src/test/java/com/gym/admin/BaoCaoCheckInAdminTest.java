package com.gym.admin;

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
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;

/**
 * Admin xem được báo cáo check-in: số lượt vào, số lượt bị từ chối, và với lượt bị từ chối
 * thì biết hội viên nào, lý do gì, lễ tân nào xử lý.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BaoCaoCheckInAdminTest {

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

    private String tokenHoiVien, tokenLeTan, tokenAdmin;
    private int memberId, registrationId;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.basePath = "/api/v1";

        jdbc.execute("SET session_replication_role = replica");
        jdbc.execute("TRUNCATE persons, users, members, employees, registrations, "
                   + "session_credit_ledger, invoices, payments, cash_shifts, check_ins "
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

        dangKy("Quan Tri Vien", "0900000001");
        jdbc.update("UPDATE users SET primary_role = 'ADMIN' WHERE username = ?", "0900000001");
        tokenAdmin = dangNhap("0900000001");

        // Hội viên mua gói nhưng CHƯA thanh toán — dòng members chỉ có từ lúc này
        Long idGoi = jdbc.queryForObject(
                "SELECT id FROM memberships WHERE code = 'FIT-06M'", Long.class);
        registrationId = given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("membershipId", idGoi))
                .when().post("/registrations").then().statusCode(201)
                .extract().path("id");
        memberId = jdbc.queryForObject("SELECT id FROM members LIMIT 1", Integer.class);
    }

    @Test
    @DisplayName("Lượt bị từ chối hiện đủ tên hội viên, lý do và lễ tân xử lý; lượt cho vào chỉ được đếm")
    void baoCaoHienLuotBiTuChoiVaDemLuotChoVao() {
        // Hợp đồng chưa thanh toán → bị chặn
        quetVao().then().statusCode(200).body("result", equalTo("DENIED_UNPAID"));

        // Thanh toán xong thì vào được
        given().header(auth(tokenLeTan))
                .when().post("/billing/cash-shifts/open").then().statusCode(201);
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("method", "BANK_TRANSFER"))
                .when().post("/billing/registrations/" + registrationId + "/confirm")
                .then().statusCode(200);
        quetVao().then().statusCode(200).body("result", equalTo("ALLOWED"));

        String homNay = LocalDate.now().toString();
        given().header(auth(tokenAdmin))
                .when().get("/admin/check-ins?from=" + homNay + "&to=" + homNay)
                .then().statusCode(200)
                .body("totalCount", equalTo(2))
                .body("allowedCount", equalTo(1))
                .body("deniedCount", equalTo(1))
                .body("deniedByResult", hasSize(1))
                .body("deniedByResult[0].result", equalTo("DENIED_UNPAID"))
                .body("deniedByResult[0].count", equalTo(1))
                .body("deniedItems", hasSize(1))
                .body("deniedItems[0].memberName", equalTo("Nguyen Van An"))
                .body("deniedItems[0].memberCode", equalTo("MB-000001"))
                .body("deniedItems[0].result", equalTo("DENIED_UNPAID"))
                .body("deniedItems[0].incidentNote", startsWith("Hợp đồng chưa thanh toán"))
                .body("deniedItems[0].handledByName", equalTo("Vu Thi Mai"))
                .body("deniedItems[0].handledByRole", equalTo("RECEPTIONIST"))
                .body("deniedItemsTruncated", equalTo(false));
    }

    @Test
    @DisplayName("Lễ tân từ chối thủ công thì báo cáo ghi đúng lý do lễ tân nhập")
    void tuChoiThuCongGhiDungLyDo() {
        given().header(auth(tokenHoiVien))
                .when().post("/check-ins/self-request").then().statusCode(200);
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("lyDo", "Khong dung nguoi trong anh"))
                .when().post("/check-ins/pending-requests/" + memberId + "/reject")
                .then().statusCode(200);

        given().header(auth(tokenAdmin))
                .when().get("/admin/check-ins")
                .then().statusCode(200)
                .body("deniedCount", equalTo(1))
                .body("deniedItems[0].result", equalTo("DENIED_MANUAL"))
                .body("deniedItems[0].incidentNote", equalTo("Khong dung nguoi trong anh"))
                .body("deniedItems[0].handledByName", equalTo("Vu Thi Mai"));
    }

    @Test
    @DisplayName("Khoảng ngày không có lượt nào thì trả về rỗng, không lỗi")
    void khoangNgayTrongTraVeRong() {
        given().header(auth(tokenAdmin))
                .when().get("/admin/check-ins?from=2020-01-01&to=2020-01-31")
                .then().statusCode(200)
                .body("totalCount", equalTo(0))
                .body("deniedItems", hasSize(0))
                .body("deniedByResult", hasSize(0));
    }

    @Test
    @DisplayName("Ngày kết thúc trước ngày bắt đầu thì bị từ chối 400")
    void khoangNgayNguocBiTuChoi() {
        given().header(auth(tokenAdmin))
                .when().get("/admin/check-ins?from=2026-02-10&to=2026-02-01")
                .then().statusCode(400);
    }

    @Test
    @DisplayName("Chỉ Admin được xem báo cáo — lễ tân và hội viên bị chặn")
    void chiAdminDuocXem() {
        given().header(auth(tokenLeTan)).when().get("/admin/check-ins").then().statusCode(403);
        given().header(auth(tokenHoiVien)).when().get("/admin/check-ins").then().statusCode(403);
        given().when().get("/admin/check-ins").then().statusCode(401);
    }

    // ==================================================== tiện ích

    private io.restassured.response.Response quetVao() {
        return given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("memberId", memberId))
                .when().post("/check-ins");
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
