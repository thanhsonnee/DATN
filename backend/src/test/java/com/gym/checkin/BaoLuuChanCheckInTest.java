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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;

/**
 * Hội viên đang bảo lưu mà đến tập thì VẪN được vào: bảo lưu kết thúc sớm từ hôm đó, hợp đồng
 * chạy lại và những ngày bảo lưu chưa dùng được trừ khỏi hạn hợp đồng.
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
        registrationId = given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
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
    @DisplayName("Hôm nay nằm trong kỳ bảo lưu thì VẪN CHO VÀO, bảo lưu kết thúc sớm và trả lại ngày chưa dùng")
    void trongKyBaoLuuVanVaoDuocVaKetThucSom() {
        datKyBaoLuu(-1, 5);          // hôm qua → 5 ngày nữa, nhưng job chưa đổi status
        LocalDate hanCu = hanHopDong();

        assertThat(trangThaiHopDong()).as("Job chưa chạy nên status còn ACTIVE").isEqualTo("ACTIVE");
        quetVao().then().statusCode(200)
                .body("result", equalTo("ALLOWED"))
                .body("choPhepVao", equalTo(true));

        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(trangThaiBaoLuu()).isEqualTo("ENDED");
        // Đã dùng 1 ngày bảo lưu (hôm qua), 5 ngày còn lại (hôm nay → +5) trả về hạn hợp đồng
        assertThat(ngayCuoiBaoLuu()).isEqualTo(LocalDate.now().minusDays(1));
        assertThat(hanHopDong()).isEqualTo(hanCu.minusDays(6));
    }

    @Test
    @DisplayName("Đến tập ngay ngày đầu kỳ bảo lưu: vào được, tính tối thiểu 1 ngày bảo lưu đã dùng")
    void denTapNgayDauKyBaoLuu() {
        datKyBaoLuu(0, 5);           // hôm nay → 5 ngày nữa (6 ngày)
        LocalDate hanCu = hanHopDong();

        quetVao().then().body("result", equalTo("ALLOWED"));

        assertThat(trangThaiBaoLuu()).isEqualTo("ENDED");
        assertThat(ngayCuoiBaoLuu()).isEqualTo(LocalDate.now());
        assertThat(hanHopDong()).isEqualTo(hanCu.minusDays(5));
    }

    @Test
    @DisplayName("Job đêm đã khóa hợp đồng (FROZEN): hội viên đến tập thì hợp đồng mở lại ACTIVE và vào được")
    void hopDongDaFrozenDenTapThiMoLai() {
        datKyBaoLuu(-1, 5);
        assertThat(registrationService.capNhatTrangThaiBaoLuu()).isEqualTo(1);
        assertThat(trangThaiHopDong()).isEqualTo("FROZEN");
        assertThat(trangThaiBaoLuu()).isEqualTo("ACTIVE");

        quetVao().then().body("result", equalTo("ALLOWED"));

        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(trangThaiBaoLuu()).isEqualTo("ENDED");
    }

    @Test
    @DisplayName("Job đêm mở lại hợp đồng khi hết bảo lưu mà hội viên không đến, hạn hợp đồng giữ nguyên")
    void jobDemMoLaiKhiHetBaoLuu() {
        datKyBaoLuu(-1, 5);
        registrationService.capNhatTrangThaiBaoLuu();
        assertThat(trangThaiHopDong()).isEqualTo("FROZEN");
        LocalDate hanCu = hanHopDong();

        // Hết bảo lưu: hôm qua là ngày cuối
        datKyBaoLuu(-10, -1);
        assertThat(registrationService.capNhatTrangThaiBaoLuu()).isEqualTo(1);

        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(trangThaiBaoLuu()).isEqualTo("ENDED");
        assertThat(hanHopDong()).isEqualTo(hanCu);
        quetVao().then().body("result", equalTo("ALLOWED"));
    }

    @Test
    @DisplayName("Kỳ bảo lưu đã qua nhưng job chưa chạy (còn FROZEN): vào được, hạn hợp đồng không bị trừ")
    void hetBaoLuuNhungJobChuaChay() {
        datKyBaoLuu(-1, 5);
        registrationService.capNhatTrangThaiBaoLuu();
        LocalDate hanCu = hanHopDong();
        datKyBaoLuu(-10, -1);        // kỳ bảo lưu đã kết thúc, status vẫn FROZEN

        quetVao().then().body("result", equalTo("ALLOWED"));

        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(hanHopDong()).isEqualTo(hanCu);
    }

    @Test
    @DisplayName("Xem trước cho hội viên đang bảo lưu: cho vào và không thay đổi hợp đồng")
    void xemTruocKhongDoiHopDong() {
        datKyBaoLuu(-1, 5);
        LocalDate hanCu = hanHopDong();

        given().header(auth(tokenLeTan))
                .when().get("/check-ins/preview/" + memberId)
                .then().statusCode(200)
                .body("result", equalTo("ALLOWED"))
                .body("choPhepVao", equalTo(true));

        assertThat(trangThaiBaoLuu()).isEqualTo("APPROVED");
        assertThat(hanHopDong()).isEqualTo(hanCu);
    }

    @Test
    @DisplayName("Bảo lưu bị từ chối thì không chặn check-in")
    void baoLuuBiTuChoiKhongChan() {
        datKyBaoLuu(-1, 5);
        jdbc.update("UPDATE registrations SET freeze_status = 'REJECTED' WHERE id = ?", registrationId);

        quetVao().then().body("result", equalTo("ALLOWED"));
    }

    @Test
    @DisplayName("Có gói nối tiếp chưa tới ngày bắt đầu: vẫn báo hội viên đang bảo lưu gói đầu, không lấy gói nối tiếp để cho vào")
    void goiNoiTiepChuaBatDauKhongThayTheGoiDangBaoLuu() {
        Long idGoi = jdbc.queryForObject("SELECT id FROM memberships WHERE code = 'FIT-06M'", Long.class);
        int goiNoiTiep = given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("membershipId", idGoi))
                .when().post("/registrations").then().statusCode(201).extract().path("id");
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("method", "BANK_TRANSFER"))
                .when().post("/billing/registrations/" + goiNoiTiep + "/confirm").then().statusCode(200);

        LocalDate ngayBatDauNoiTiep = jdbc.queryForObject(
                "SELECT start_date FROM registrations WHERE id = ?", LocalDate.class, goiNoiTiep);
        assertThat(ngayBatDauNoiTiep).as("Gói nối tiếp ACTIVE nhưng chưa tới ngày bắt đầu")
                .isAfter(LocalDate.now());

        datKyBaoLuu(-1, 5);
        registrationService.capNhatTrangThaiBaoLuu();
        assertThat(trangThaiHopDong()).isEqualTo("FROZEN");
        String maGoiDau = jdbc.queryForObject(
                "SELECT registration_code FROM registrations WHERE id = ?", String.class, registrationId);

        // Xem trước phải trỏ về gói đang bảo lưu và báo rõ là đang bảo lưu
        given().header(auth(tokenLeTan))
                .when().get("/check-ins/preview/" + memberId)
                .then().statusCode(200)
                .body("registrationCode", equalTo(maGoiDau))
                .body("thongBao", containsString("bảo lưu"));

        // Quét vào thật: dùng gói đầu, kết thúc bảo lưu; gói nối tiếp không bị đụng tới
        quetVao().then().statusCode(200)
                .body("result", equalTo("ALLOWED"))
                .body("registrationCode", equalTo(maGoiDau));
        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(trangThaiBaoLuu()).isEqualTo("ENDED");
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

    private LocalDate hanHopDong() {
        return jdbc.queryForObject("SELECT end_date FROM registrations WHERE id = ?", LocalDate.class, registrationId);
    }

    private LocalDate ngayCuoiBaoLuu() {
        return jdbc.queryForObject("SELECT freeze_to_date FROM registrations WHERE id = ?", LocalDate.class, registrationId);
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
