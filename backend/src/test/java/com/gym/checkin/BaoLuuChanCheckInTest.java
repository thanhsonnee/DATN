package com.gym.checkin;

import com.gym.membership.service.RegistrationService;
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
import static org.hamcrest.Matchers.equalTo;

/**
 * Trong kỳ bảo lưu hội viên KHÔNG được vào tập; hết bảo lưu thì vào lại bình thường.
 *
 * <p>Ngày bảo lưu được chỉnh thẳng trong CSDL để mô phỏng "hôm nay nằm trong kỳ bảo lưu"
 * mà không phải chờ thời gian trôi qua.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BaoLuuChanCheckInTest {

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
    @Autowired RegistrationService registrationService;

    private String tokenHoiVien, tokenLeTan;
    private int registrationId, memberId;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.basePath = "/api/v1";

        jdbc.execute("SET session_replication_role = replica");
        jdbc.execute("TRUNCATE persons, users, members, employees, registrations, "
                   + "session_credit_ledger, invoices, payments, cash_shifts, check_ins, revenue_schedules "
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
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("method", "VIETQR"))
                .when().post("/billing/registrations/" + registrationId + "/confirm")
                .then().statusCode(200);
        memberId = jdbc.queryForObject("SELECT id FROM members LIMIT 1", Integer.class);

        // Hội viên xin bảo lưu 20 ngày bắt đầu sau 10 ngày, lễ tân duyệt
        LocalDate tu = LocalDate.now().plusDays(10);
        given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("fromDate", tu.toString(), "toDate", tu.plusDays(19).toString(),
                             "reason", "Ly do bao luu", "reasonType", "PERSONAL"))
                .when().post("/registrations/" + registrationId + "/freeze").then().statusCode(200);
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("approved", true))
                .when().post("/registrations/" + registrationId + "/freeze/decision").then().statusCode(200);
    }

    @Test
    @DisplayName("Chưa tới ngày bảo lưu thì vẫn vào tập bình thường")
    void truocKyBaoLuuVanVaoDuoc() {
        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        quetVao().then().statusCode(200).body("result", equalTo("ALLOWED"));
    }

    @Test
    @DisplayName("Hôm nay nằm trong kỳ bảo lưu thì BỊ CHẶN, kể cả khi job đêm chưa chạy")
    void trongKyBaoLuuBiChanKhiJobChuaChay() {
        datKyBaoLuu(-1, 5);          // hôm qua → 5 ngày nữa, nhưng job chưa đổi status

        assertThat(trangThaiHopDong()).as("Job chưa chạy nên status còn ACTIVE").isEqualTo("ACTIVE");
        quetVao().then().statusCode(200)
                .body("result", equalTo("DENIED_FROZEN"))
                .body("choPhepVao", equalTo(false));
    }

    @Test
    @DisplayName("Job đêm khóa hợp đồng khi tới ngày bảo lưu và mở lại khi hết bảo lưu")
    void jobDemKhoaVaMoLaiHopDong() {
        datKyBaoLuu(-1, 5);
        assertThat(registrationService.capNhatTrangThaiBaoLuu()).isEqualTo(1);

        assertThat(trangThaiHopDong()).isEqualTo("FROZEN");
        assertThat(trangThaiBaoLuu()).isEqualTo("ACTIVE");
        quetVao().then().body("result", equalTo("DENIED_FROZEN"));

        // Hết bảo lưu: hôm qua là ngày cuối
        datKyBaoLuu(-10, -1);
        assertThat(registrationService.capNhatTrangThaiBaoLuu()).isEqualTo(1);

        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(trangThaiBaoLuu()).isEqualTo("ENDED");
        quetVao().then().body("result", equalTo("ALLOWED"));
    }

    @Test
    @DisplayName("Bảo lưu bị từ chối thì không chặn check-in")
    void baoLuuBiTuChoiKhongChan() {
        datKyBaoLuu(-1, 5);
        jdbc.update("UPDATE registrations SET freeze_status = 'REJECTED' WHERE id = ?", registrationId);

        quetVao().then().body("result", equalTo("ALLOWED"));
    }

    // ==================================================== tiện ích

    /** Đặt kỳ bảo lưu quanh hôm nay: từ (hôm nay + tuNgay) đến (hôm nay + denNgay). */
    private void datKyBaoLuu(int tuNgay, int denNgay) {
        jdbc.update("UPDATE registrations SET freeze_from_date = CURRENT_DATE + ?, "
                  + "freeze_to_date = CURRENT_DATE + ? WHERE id = ?", tuNgay, denNgay, registrationId);
    }

    private io.restassured.response.Response quetVao() {
        return given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("memberId", memberId))
                .when().post("/check-ins");
    }

    private String trangThaiHopDong() {
        return jdbc.queryForObject("SELECT status FROM registrations WHERE id = ?", String.class, registrationId);
    }

    private String trangThaiBaoLuu() {
        return jdbc.queryForObject("SELECT freeze_status FROM registrations WHERE id = ?", String.class, registrationId);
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
