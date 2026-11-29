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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bảo lưu hợp đồng và lịch ghi nhận doanh thu dồn tích.
 *
 * <p>Bảo lưu chỉ dời thời điểm ghi nhận các kỳ CHƯA ghi nhận. Kỳ đã vào sổ phải giữ nguyên
 * và tổng tiền các kỳ vẫn bằng giá hợp đồng.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BaoLuuVaLichDoanhThuTest {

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
                   + "session_credit_ledger, invoices, payments, cash_shifts, revenue_schedules "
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

        // Thu đủ tiền (VIETQR không cần mở ca) → hợp đồng ACTIVE và sinh lịch doanh thu
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("method", "VIETQR"))
                .when().post("/billing/registrations/" + registrationId + "/confirm")
                .then().statusCode(200);
    }

    @Test
    @DisplayName("Duyệt bảo lưu dời các kỳ CHƯA ghi nhận đúng số ngày, kỳ đã ghi nhận giữ nguyên")
    void baoLuuDoiKyChuaGhiNhanVaGiuKyDaGhiNhan() {
        List<Map<String, Object>> truoc = lichDoanhThu();
        assertThat(truoc).hasSizeGreaterThan(1);
        assertThat(truoc.get(0).get("status")).as("Kỳ đầu đến hạn ngay hôm nay").isEqualTo("RECOGNIZED");
        BigDecimal tongTruoc = tong(truoc);

        LocalDate tu = LocalDate.now().plusDays(10);
        xinBaoLuu(tu, 20);
        duyetBaoLuu();

        List<Map<String, Object>> sau = lichDoanhThu();
        assertThat(sau).hasSameSizeAs(truoc);

        // Kỳ đã ghi nhận: nguyên vẹn
        assertThat(sau.get(0).get("schedule_date")).isEqualTo(truoc.get(0).get("schedule_date"));
        assertThat(sau.get(0).get("status")).isEqualTo("RECOGNIZED");

        // Các kỳ còn lại (đều rơi sau ngày bắt đầu bảo lưu): lùi đúng 20 ngày, vẫn PENDING
        for (int i = 1; i < truoc.size(); i++) {
            LocalDate cu = ((java.sql.Date) truoc.get(i).get("schedule_date")).toLocalDate();
            LocalDate moi = ((java.sql.Date) sau.get(i).get("schedule_date")).toLocalDate();
            assertThat(moi).as("Kỳ " + (i + 1)).isEqualTo(cu.plusDays(20));
            assertThat(sau.get(i).get("status")).isEqualTo("PENDING");
            assertThat((String) sau.get(i).get("note")).contains("bảo lưu");
        }

        assertThat(tong(sau)).as("Bảo lưu không đổi tổng doanh thu phải ghi nhận")
                .isEqualByComparingTo(tongTruoc);
    }

    @Test
    @DisplayName("Kỳ PENDING nằm TRƯỚC ngày bắt đầu bảo lưu thì không bị dời")
    void kyTruocNgayBaoLuuKhongDoi() {
        List<Map<String, Object>> truoc = lichDoanhThu();

        // Bảo lưu bắt đầu rất muộn (sau kỳ thứ 2) nên kỳ 2 phải nguyên vẹn
        LocalDate kyHai = ((java.sql.Date) truoc.get(1).get("schedule_date")).toLocalDate();
        xinBaoLuu(kyHai.plusDays(5), 10);
        duyetBaoLuu();

        List<Map<String, Object>> sau = lichDoanhThu();
        assertThat(sau.get(1).get("schedule_date")).isEqualTo(truoc.get(1).get("schedule_date"));
        LocalDate kyBa = ((java.sql.Date) truoc.get(2).get("schedule_date")).toLocalDate();
        assertThat(((java.sql.Date) sau.get(2).get("schedule_date")).toLocalDate())
                .isEqualTo(kyBa.plusDays(10));
    }

    // ==================================================== tiện ích

    private List<Map<String, Object>> lichDoanhThu() {
        return jdbc.queryForList("SELECT schedule_date, amount, status, note FROM revenue_schedules "
                               + "WHERE registration_id = ? ORDER BY schedule_date", registrationId);
    }

    private BigDecimal tong(List<Map<String, Object>> lich) {
        return lich.stream().map(m -> (BigDecimal) m.get("amount")).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void xinBaoLuu(LocalDate tu, int soNgay) {
        given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("fromDate", tu.toString(),
                             "toDate", tu.plusDays(soNgay - 1L).toString(),
                             "reason", "Ly do bao luu", "reasonType", "PERSONAL"))
                .when().post("/registrations/" + registrationId + "/freeze")
                .then().statusCode(200);
    }

    private void duyetBaoLuu() {
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("approved", true))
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
