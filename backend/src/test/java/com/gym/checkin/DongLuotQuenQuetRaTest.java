package com.gym.checkin;

import com.gym.checkin.service.CheckInService;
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
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Job 23:00 tự đóng lượt quên Checkout: phải đóng cả lượt vào TRONG HÔM NAY, không chỉ lượt
 * của các ngày trước. Lượt hôm nay mà bỏ sót thì hội viên bị tính "đang trong phòng" suốt đêm.
 *
 * <p>Giờ vào được chỉnh thẳng trong CSDL về đầu ngày để test chạy đúng ở mọi giờ trong ngày
 * (kể cả sau 22:30, giờ đóng cửa mặc định) mà không vướng ràng buộc giờ ra không nhỏ hơn giờ vào.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DongLuotQuenQuetRaTest {

    private static final ZoneId MUI_GIO = ZoneId.of("Asia/Ho_Chi_Minh");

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
    @Autowired CheckInService checkInService;

    private String tokenHoiVien, tokenLeTan;
    private int memberId;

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

        Long idGoi = jdbc.queryForObject(
                "SELECT id FROM memberships WHERE code = 'FIT-06M'", Long.class);
        int registrationId = given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("membershipId", idGoi))
                .when().post("/registrations").then().statusCode(201)
                .extract().path("id");
        // Mọi khoản thu (kể cả chuyển khoản) phải thuộc một ca nên lễ tân mở ca trước
        given().header(auth(tokenLeTan))
                .when().post("/billing/cash-shifts/open").then().statusCode(201);
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("method", "BANK_TRANSFER"))
                .when().post("/billing/registrations/" + registrationId + "/confirm")
                .then().statusCode(200);
        memberId = jdbc.queryForObject("SELECT id FROM members LIMIT 1", Integer.class);
    }

    @Test
    @DisplayName("Job 23:00 đóng cả lượt vào trong HÔM NAY mà hội viên quên quét ra")
    void jobDongLuotCuaHomNay() {
        quetVao().then().statusCode(200).body("result", equalTo("ALLOWED"));
        daiGioVaoVeDauNgay(0);

        assertThat(checkInService.tuDongDongLuotQuenQuetRa()).isEqualTo(1);

        OffsetDateTime gioRa = gioRa();
        assertThat(gioRa).as("Lượt đã có giờ ra").isNotNull();
        assertThat(gioRa.atZoneSameInstant(MUI_GIO).toLocalDate()).isEqualTo(LocalDate.now(MUI_GIO));
        assertThat(gioRa.atZoneSameInstant(MUI_GIO).toLocalTime()).isEqualTo(LocalTime.of(22, 30));

        // Đã ra rồi nên hôm sau (hoặc lúc quét lại) không còn bị chặn "đang trong phòng"
        quetVao().then().statusCode(200).body("result", equalTo("ALLOWED"));
    }

    @Test
    @DisplayName("Job 23:00 vẫn đóng lượt quên quét ra của ngày hôm qua như trước")
    void jobVanDongLuotCuaHomQua() {
        quetVao().then().statusCode(200).body("result", equalTo("ALLOWED"));
        daiGioVaoVeDauNgay(1);

        assertThat(checkInService.tuDongDongLuotQuenQuetRa()).isEqualTo(1);

        assertThat(gioRa().atZoneSameInstant(MUI_GIO).toLocalDate())
                .isEqualTo(LocalDate.now(MUI_GIO).minusDays(1));
    }

    @Test
    @DisplayName("Lượt đã Checkout đúng thì job không đụng tới")
    void jobKhongDongLuotDaRa() {
        quetVao().then().statusCode(200);
        given().header(auth(tokenLeTan))
                .when().post("/check-ins/" + memberId + "/check-out").then().statusCode(200);

        assertThat(checkInService.tuDongDongLuotQuenQuetRa()).isZero();
        // Giờ ra vẫn là giờ quét thật (vừa xong), không bị job ghi đè bằng giờ đóng cửa
        assertThat(gioRa()).isAfter(OffsetDateTime.now().minusMinutes(1));
    }

    // ==================================================== tiện ích

    /** Lùi giờ vào về 00:00:01 của (hôm nay - soNgayTruoc) theo giờ Việt Nam. */
    private void daiGioVaoVeDauNgay(int soNgayTruoc) {
        OffsetDateTime gioVao = LocalDate.now(MUI_GIO).minusDays(soNgayTruoc)
                .atStartOfDay(MUI_GIO).plusSeconds(1).toOffsetDateTime();
        jdbc.update("UPDATE check_ins SET checked_in_at = ? WHERE member_id = ?", gioVao, memberId);
    }

    private OffsetDateTime gioRa() {
        return jdbc.queryForObject(
                "SELECT checked_out_at FROM check_ins WHERE member_id = ? ORDER BY id DESC LIMIT 1",
                OffsetDateTime.class, memberId);
    }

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
