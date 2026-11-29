package com.gym.membership;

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
import java.time.OffsetDateTime;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/**
 * ID hợp đồng là số tự tăng, nên hội viên này đổi số trong đường dẫn là có thể động vào
 * hợp đồng của hội viên khác. Hội viên CHỈ được xem / đặt lịch / xin bảo lưu trên hợp đồng
 * của CHÍNH MÌNH; nhân viên không bị chặn bởi kiểm tra này.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HoiVienChiTruyCapHopDongCuaMinhTest {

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

    private String tokenAn;      // hội viên A — kẻ tò mò
    private String tokenBinh;    // hội viên B — chủ hợp đồng
    private String tokenLeTan;
    private int hopDongCuaBinh;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.basePath = "/api/v1";

        jdbc.execute("TRUNCATE persons, users, members, registrations RESTART IDENTITY CASCADE");
        jdbc.execute("ALTER SEQUENCE member_code_seq RESTART 1");
        jdbc.execute("ALTER SEQUENCE registration_code_seq RESTART 1");

        tokenAn = dangKy("Nguyen Van An", "0912345678");
        tokenBinh = dangKy("Tran Thi Binh", "0911111111");

        dangKy("Vu Thi Mai", "0987654321");
        jdbc.update("UPDATE users SET primary_role = 'RECEPTIONIST' WHERE username = ?", "0987654321");
        tokenLeTan = dangNhap("0987654321");

        // Binh mua gói PT (có sổ cái buổi tập); An cũng mua một gói để là hội viên thật
        hopDongCuaBinh = muaGoi(tokenBinh, "PT-12");
        muaGoi(tokenAn, "FIT-06M");
    }

    @Test
    @DisplayName("Hội viên KHÔNG xem được sổ cái buổi tập của hợp đồng người khác -> 403")
    void soCai_hoiVienKhacBiChan() {
        given().header(auth(tokenAn))
                .when().get("/registrations/" + hopDongCuaBinh + "/credit-ledger")
                .then().statusCode(403)
                .body("code", equalTo("NOT_YOUR_REGISTRATION"));
    }

    @Test
    @DisplayName("Chủ hợp đồng và nhân viên đều xem được sổ cái buổi tập")
    void soCai_chuHopDongVaNhanVienXemDuoc() {
        given().header(auth(tokenBinh))
                .when().get("/registrations/" + hopDongCuaBinh + "/credit-ledger")
                .then().statusCode(200);

        given().header(auth(tokenLeTan))
                .when().get("/registrations/" + hopDongCuaBinh + "/credit-ledger")
                .then().statusCode(200);
    }

    @Test
    @DisplayName("Sổ cái của hợp đồng không tồn tại -> 404, không trả sổ rỗng như trước")
    void soCai_hopDongKhongTonTai() {
        given().header(auth(tokenBinh))
                .when().get("/registrations/99999/credit-ledger")
                .then().statusCode(404);
    }

    @Test
    @DisplayName("Hội viên KHÔNG xem được chi tiết hợp đồng người khác -> 403; chủ hợp đồng và lễ tân thì được")
    void chiTietHopDong_hoiVienKhacBiChan() {
        given().header(auth(tokenAn))
                .when().get("/registrations/" + hopDongCuaBinh)
                .then().statusCode(403)
                .body("code", equalTo("NOT_YOUR_REGISTRATION"));

        given().header(auth(tokenBinh))
                .when().get("/registrations/" + hopDongCuaBinh)
                .then().statusCode(200);

        given().header(auth(tokenLeTan))
                .when().get("/registrations/" + hopDongCuaBinh)
                .then().statusCode(200);
    }

    @Test
    @DisplayName("Hội viên KHÔNG xin bảo lưu hộ hợp đồng người khác được -> 403, hợp đồng không bị đụng tới")
    void baoLuu_hoiVienKhacBiChan() {
        LocalDate tu = LocalDate.now().plusDays(10);

        given().contentType(ContentType.JSON).header(auth(tokenAn))
                .body(Map.of("fromDate", tu.toString(),
                             "toDate", tu.plusDays(4).toString(),
                             "reason", "Muon bao luu ho nguoi khac", "reasonType", "PERSONAL"))
                .when().post("/registrations/" + hopDongCuaBinh + "/freeze")
                .then().statusCode(403)
                .body("code", equalTo("NOT_YOUR_REGISTRATION"));

        Integer soHopDongBiBaoLuu = jdbc.queryForObject(
                "SELECT count(*) FROM registrations WHERE id = ? AND freeze_status IS NOT NULL",
                Integer.class, hopDongCuaBinh);
        org.assertj.core.api.Assertions.assertThat(soHopDongBiBaoLuu).isZero();
    }

    @Test
    @DisplayName("Hội viên KHÔNG đặt lịch PT trên hợp đồng người khác được -> 403, không tạo buổi tập nào")
    void datLich_hoiVienKhacBiChan() {
        OffsetDateTime batDau = OffsetDateTime.now().plusDays(2);

        given().contentType(ContentType.JSON).header(auth(tokenAn))
                .body(Map.of("registrationId", hopDongCuaBinh,
                             "trainerId", 1,
                             "scheduledStart", batDau.toString(),
                             "scheduledEnd", batDau.plusHours(1).toString()))
                .when().post("/pt-sessions")
                .then().statusCode(403)
                .body("code", equalTo("NOT_YOUR_REGISTRATION"));

        Integer soBuoi = jdbc.queryForObject("SELECT count(*) FROM pt_sessions", Integer.class);
        org.assertj.core.api.Assertions.assertThat(soBuoi).isZero();
    }

    // ---------------------------------------------------------------- tiện ích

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

    private int muaGoi(String token, String maGoi) {
        Long membershipId = jdbc.queryForObject(
                "SELECT id FROM memberships WHERE code = ?", Long.class, maGoi);
        return given().contentType(ContentType.JSON).header(auth(token))
                .body(Map.of("membershipId", membershipId))
                .when().post("/registrations")
                .then().statusCode(201)
                .extract().path("id");
    }

    private Header auth(String token) {
        return new Header("Authorization", "Bearer " + token);
    }
}
