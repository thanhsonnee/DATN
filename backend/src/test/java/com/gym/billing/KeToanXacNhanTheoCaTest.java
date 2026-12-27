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

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

/**
 * Kế toán đối soát và xác nhận "đã nhận đủ tiền" theo TỪNG CA của lễ tân (E6):
 * xem được ca nào do lễ tân nào thu, gộp mọi hình thức thanh toán, xác nhận/hủy
 * xác nhận từng ca, lễ tân mở ca mới để thu tiếp thì ca mới là dòng riêng.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class KeToanXacNhanTheoCaTest {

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

    private String tokenHoiVien, tokenLeTanA, tokenLeTanB, tokenKeToan;
    private int invoiceA, invoiceB;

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
        doiVaiTro("0987654321", "RECEPTIONIST");
        taoNhanVien("0987654321", "EM-018", "FRONT_DESK");
        tokenLeTanA = dangNhap("0987654321");

        dangKy("Pham Thi Lan", "0933444555");
        doiVaiTro("0933444555", "RECEPTIONIST");
        taoNhanVien("0933444555", "EM-030", "FRONT_DESK");
        tokenLeTanB = dangNhap("0933444555");

        dangKy("Le Thi Hoa", "0966777888");
        doiVaiTro("0966777888", "ACCOUNTANT");
        taoNhanVien("0966777888", "EM-021", "ACCOUNTING");
        tokenKeToan = dangNhap("0966777888");

        // Hai hợp đồng của cùng hội viên → hai hóa đơn: một cho mỗi lễ tân thu
        muaGoi("PT-12");
        muaGoi("PT-12");
        invoiceA = hoaDonThu(1);
        invoiceB = hoaDonThu(2);
    }

    @Test
    @DisplayName("Kế toán thấy ca nào do lễ tân nào thu, gộp CẢ tiền mặt lẫn chuyển khoản")
    void thayCaNaoDoLeTanNaoThuTheoMoiHinhThuc() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 1_000_000, "CASH");
        thuTien(tokenLeTanA, invoiceA, 3_200_000, "BANK_TRANSFER");
        // Đầu ca 0 (quầy chưa có ca nào đóng) + thu 1.000.000 tiền mặt + 3.200.000 chuyển khoản
        // = 4.200.000: số phải có cộng cả chuyển khoản, nên lễ tân khai đúng 4.200.000 thì khớp sổ
        dongCa(tokenLeTanA, 4_200_000);

        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts")
                .then().statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].shiftStatus", equalTo("CLOSED"))
                .body("[0].expectedCash", comparesEqualTo(4200000f))
                .body("[0].countedCash", comparesEqualTo(4200000f))
                .body("[0].employeeName", equalTo("Vu Thi Mai"))
                .body("[0].employeeCode", equalTo("EM-018"))
                .body("[0].totalCollected", comparesEqualTo(4200000f))
                .body("[0].paymentCount", equalTo(2))
                .body("[0].byMethod.find { it.method == 'CASH' }.amount", comparesEqualTo(1000000f))
                .body("[0].byMethod.find { it.method == 'BANK_TRANSFER' }.amount", comparesEqualTo(3200000f))
                .body("[0].confirmed", equalTo(false));
    }

    @Test
    @DisplayName("Mỗi lễ tân một ca riêng: khoản thu của lễ tân này không lẫn sang ca lễ tân kia")
    void moiLeTanMotCaRieng() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 4_200_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);

        moCa(tokenLeTanB);
        thuTien(tokenLeTanB, invoiceB, 1_000_000, "CARD_POS");
        dongCaDungSo(tokenLeTanB);

        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts")
                .then().statusCode(200)
                .body("size()", equalTo(2))
                .body("find { it.employeeCode == 'EM-018' }.totalCollected", comparesEqualTo(4200000f))
                .body("find { it.employeeCode == 'EM-030' }.totalCollected", comparesEqualTo(1000000f));
    }

    @Test
    @DisplayName("Xác nhận từng ca: ca A xác nhận không kéo theo ca B")
    void xacNhanTungCaRieng() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 4_200_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);
        moCa(tokenLeTanB);
        thuTien(tokenLeTanB, invoiceB, 4_200_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanB);

        int caA = idCa("EM-018");
        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + caA + "/confirm")
                .then().statusCode(200)
                .body("confirmed", equalTo(true))
                .body("confirmedByName", equalTo("Le Thi Hoa"))
                .body("confirmedAt", notNullValue());

        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts?unconfirmedOnly=true")
                .then().statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].employeeCode", equalTo("EM-030"));
    }

    @Test
    @DisplayName("Hủy xác nhận được khi bấm nhầm; xác nhận hai lần hoặc hủy ca chưa xác nhận thì báo lỗi")
    void huyXacNhan() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 4_200_000, "CASH");
        dongCa(tokenLeTanA, 4_200_000);
        int ca = idCa("EM-018");

        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/unconfirm")
                .then().statusCode(409).body("code", equalTo("SHIFT_NOT_CONFIRMED"));

        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(200);
        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(409).body("code", equalTo("SHIFT_ALREADY_CONFIRMED"));

        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/unconfirm")
                .then().statusCode(200)
                .body("confirmed", equalTo(false))
                .body("confirmedAt", nullValue())
                .body("confirmedByName", nullValue());
    }

    @Test
    @DisplayName("Ca đang mở thì chưa xác nhận được")
    void caChuaDongKhongXacNhanDuoc() {
        moCa(tokenLeTanA);
        int ca = idCa("EM-018");

        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(400).body("code", equalTo("SHIFT_NOT_CLOSED"));

        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts")
                .then().statusCode(200).body("size()", equalTo(0));
    }

    @Test
    @DisplayName("Ca lệch tiền vẫn xác nhận được — kế toán tự chịu trách nhiệm khi bấm")
    void caLechTienVanXacNhanDuoc() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 4_200_000, "CASH");
        given().contentType(ContentType.JSON).header(auth(tokenLeTanA))
                .body(Map.of("countedCash", 4_100_000, "reason", "Tra thua tien khach"))
                .when().post("/billing/cash-shifts/close").then().statusCode(200);

        int ca = idCa("EM-018");
        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(200)
                .body("shiftStatus", equalTo("DISCREPANCY"))
                .body("confirmed", equalTo(true));
    }

    @Test
    @DisplayName("Lễ tân lỡ đóng ca sớm: mở ca mới thu tiếp, ca mới là dòng riêng chưa xác nhận, ca cũ giữ nguyên")
    void moCaMoiThuTiepSauKhiDaXacNhanCaCu() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 2_000_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);
        int caCu = idCa("EM-018");
        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + caCu + "/confirm")
                .then().statusCode(200);

        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 2_200_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);

        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts")
                .then().statusCode(200)
                .body("size()", equalTo(2))
                .body("find { it.shiftId == " + caCu + " }.confirmed", equalTo(true))
                .body("find { it.shiftId == " + caCu + " }.totalCollected", comparesEqualTo(2000000f))
                .body("find { it.shiftId != " + caCu + " }.confirmed", equalTo(false))
                .body("find { it.shiftId != " + caCu + " }.totalCollected", comparesEqualTo(2200000f));
    }

    @Test
    @DisplayName("Chỉ một quầy thu ngân: lễ tân B không mở được ca khi ca của lễ tân A còn mở, A đóng rồi thì B mở được")
    void chiMoDuocMotCaTrenToanQuay() {
        moCa(tokenLeTanA);

        given().header(auth(tokenLeTanB))
                .when().post("/billing/cash-shifts/open")
                .then().statusCode(409)
                .body("code", equalTo("COUNTER_SHIFT_ALREADY_OPEN"));

        // Chính lễ tân A mở lần nữa vẫn nhận mã riêng của mình
        given().header(auth(tokenLeTanA))
                .when().post("/billing/cash-shifts/open")
                .then().statusCode(409)
                .body("code", equalTo("SHIFT_ALREADY_OPEN"));

        dongCa(tokenLeTanA, 0);
        moCa(tokenLeTanB);
    }

    @Test
    @DisplayName("Xem được chi tiết từng khoản thu của ca để đối chiếu")
    void xemChiTietKhoanThuCuaCa() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 1_000_000, "CASH");
        thuTien(tokenLeTanA, invoiceA, 3_200_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);

        given().header(auth(tokenKeToan))
                .when().get("/finance/cash-shifts/" + idCa("EM-018") + "/payments")
                .then().statusCode(200)
                .body("size()", equalTo(2))
                .body("method", contains("CASH", "BANK_TRANSFER"))
                .body("memberName", everyItem(equalTo("Nguyen Van An")));
    }

    @Test
    @DisplayName("Chỉ Kế toán/Admin được đối soát ca — lễ tân và hội viên bị chặn")
    void chiKeToanVaAdminDuocDoiSoat() {
        moCa(tokenLeTanA);
        dongCa(tokenLeTanA, 0);
        int ca = idCa("EM-018");

        for (String token : new String[]{tokenLeTanA, tokenHoiVien}) {
            given().header(auth(token)).when().get("/finance/cash-shifts").then().statusCode(403);
            given().header(auth(token)).when().post("/finance/cash-shifts/" + ca + "/confirm")
                    .then().statusCode(403);
            given().header(auth(token)).when().post("/finance/cash-shifts/" + ca + "/unconfirm")
                    .then().statusCode(403);
        }
    }

    @Test
    @DisplayName("Nhận thiếu: biết còn thiếu bao nhiêu, bắt buộc lý do; ca vẫn nằm trong danh sách chưa nhận đủ")
    void nhanThieuPhaiCoLyDo() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 1_000_000, "CASH");
        thuTien(tokenLeTanA, invoiceA, 3_200_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);
        int ca = idCa("EM-018");

        // Nhận 4.000.000 / 4.200.000 mà không ghi lý do → từ chối
        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 4_000_000))
                .when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(400).body("code", equalTo("REASON_REQUIRED"));

        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 4_000_000, "reason", "  Le tan hen nop not 200k ngay mai  "))
                .when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(200)
                .body("receiptStatus", equalTo("SHORT"))
                .body("confirmed", equalTo(false))
                .body("confirmedAt", nullValue())
                .body("totalCollected", comparesEqualTo(4200000f))
                .body("totalReceived", comparesEqualTo(4000000f))
                .body("outstanding", comparesEqualTo(200000f))
                .body("receipts.size()", equalTo(1))
                .body("receipts[0].reason", equalTo("Le tan hen nop not 200k ngay mai"))
                .body("receipts[0].outstandingAfter", comparesEqualTo(200000f))
                .body("receipts[0].receivedByName", equalTo("Le Thi Hoa"));

        // Ca nhận thiếu vẫn là "chưa nhận đủ"
        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts?unconfirmedOnly=true")
                .then().statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].shiftId", equalTo(ca));
    }

    @Test
    @DisplayName("Nhận bổ sung phần thiếu: đủ rồi thì xong, mọi lý do của các lần nhận được giữ lại")
    void nhanBoSungPhanThieu() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 4_200_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);
        int ca = idCa("EM-018");

        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 3_000_000, "reason", "Thieu lan 1"))
                .when().post("/finance/cash-shifts/" + ca + "/confirm").then().statusCode(200)
                .body("outstanding", comparesEqualTo(1200000f));
        // Nhận thêm nhưng vẫn thiếu → lại phải có lý do mới
        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 1_000_000))
                .when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(400).body("code", equalTo("REASON_REQUIRED"));
        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 1_000_000, "reason", "Thieu lan 2"))
                .when().post("/finance/cash-shifts/" + ca + "/confirm").then().statusCode(200)
                .body("outstanding", comparesEqualTo(200000f));

        // Bấm xác nhận không body = nhận đủ phần còn lại (200.000)
        given().header(auth(tokenKeToan))
                .when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(200)
                .body("receiptStatus", equalTo("FULL"))
                .body("confirmed", equalTo(true))
                .body("confirmedByName", equalTo("Le Thi Hoa"))
                .body("totalReceived", comparesEqualTo(4200000f))
                .body("outstanding", comparesEqualTo(0f))
                .body("receipts.size()", equalTo(3))
                .body("receipts.reason", contains("Thieu lan 1", "Thieu lan 2", null));

        // Đã nhận đủ rồi thì không nhận nữa
        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(409).body("code", equalTo("SHIFT_ALREADY_CONFIRMED"));
        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts?unconfirmedOnly=true")
                .then().statusCode(200).body("size()", equalTo(0));
    }

    @Test
    @DisplayName("Số tiền nhận không hợp lệ: vượt số còn phải nhận, bằng 0, hoặc âm")
    void soTienNhanKhongHopLe() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 1_000_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);
        int ca = idCa("EM-018");

        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 1_000_001, "reason", "x"))
                .when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(400).body("code", equalTo("OVER_RECEIVED"));
        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 0, "reason", "x"))
                .when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(400).body("code", equalTo("INVALID_AMOUNT"));
        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", -5, "reason", "x"))
                .when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(400);

        // Các lần bị từ chối không để lại dấu vết nào
        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts")
                .then().statusCode(200)
                .body("[0].receiptStatus", equalTo("UNCONFIRMED"))
                .body("[0].receipts.size()", equalTo(0));
    }

    @Test
    @DisplayName("Hủy xác nhận chỉ hủy lần nhận gần nhất; hủy hết thì ca về chưa xác nhận")
    void huyLanNhanGanNhat() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 4_200_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);
        int ca = idCa("EM-018");

        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 3_000_000, "reason", "Thieu"))
                .when().post("/finance/cash-shifts/" + ca + "/confirm").then().statusCode(200);
        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/confirm")
                .then().statusCode(200).body("receiptStatus", equalTo("FULL"));

        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/unconfirm")
                .then().statusCode(200)
                .body("receiptStatus", equalTo("SHORT"))
                .body("outstanding", comparesEqualTo(1200000f))
                .body("receipts.size()", equalTo(1))
                .body("receipts[0].reason", equalTo("Thieu"));

        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + ca + "/unconfirm")
                .then().statusCode(200)
                .body("receiptStatus", equalTo("UNCONFIRMED"))
                .body("receipts.size()", equalTo(0));
    }

    @Test
    @DisplayName("Mỗi ca cho biết thu theo từng gói tập; khoản thu chi tiết có tên gói")
    void thuTheoGoiTap() {
        moCa(tokenLeTanA);
        thuTien(tokenLeTanA, invoiceA, 1_000_000, "CASH");
        thuTien(tokenLeTanA, invoiceB, 500_000, "BANK_TRANSFER");
        dongCaDungSo(tokenLeTanA);

        given().header(auth(tokenKeToan)).when().get("/finance/cash-shifts")
                .then().statusCode(200)
                .body("[0].byPackage.size()", equalTo(1))   // cả hai hợp đồng cùng gói PT-12
                .body("[0].byPackage[0].amount", comparesEqualTo(1500000f))
                .body("[0].byPackage[0].count", equalTo(2))
                .body("[0].byPackage[0].packageName", notNullValue());
        given().header(auth(tokenKeToan))
                .when().get("/finance/cash-shifts/" + idCa("EM-018") + "/payments")
                .then().statusCode(200)
                .body("packageName", everyItem(notNullValue()));
    }

    // ==================================================== tiện ích

    private void moCa(String token) {
        given().header(auth(token))
                .when().post("/billing/cash-shifts/open").then().statusCode(201);
    }

    private void dongCa(String token, int demDuoc) {
        given().contentType(ContentType.JSON).header(auth(token))
                .body(Map.of("countedCash", demDuoc))
                .when().post("/billing/cash-shifts/close").then().statusCode(200);
    }

    /**
     * Đóng ca với số thực nhận đúng bằng số hệ thống tính (tiền đầu ca + tổng thu MỌI
     * hình thức). Số phải có lấy từ chính API ca hiện tại nên test không phụ thuộc việc
     * ca trước có để lại tiền đầu ca hay không.
     */
    private void dongCaDungSo(String token) {
        double phaiCo = given().header(auth(token))
                .when().get("/billing/cash-shifts/current")
                .then().statusCode(200)
                .extract().jsonPath().getDouble("expectedCash");
        dongCa(token, (int) Math.round(phaiCo));
    }

    private void thuTien(String token, int invoiceId, int soTien, String hinhThuc) {
        given().contentType(ContentType.JSON).header(auth(token))
                .body(Map.of("invoiceId", invoiceId, "amount", soTien, "method", hinhThuc))
                .when().post("/billing/payments").then().statusCode(201);
    }

    /** Id ca (mới nhất) của nhân viên theo mã — lấy thẳng từ CSDL cho gọn. */
    private int idCa(String maNhanVien) {
        return jdbc.queryForObject(
                "SELECT cs.id FROM cash_shifts cs JOIN employees e ON e.id = cs.employee_id "
              + "WHERE e.employee_code = ? ORDER BY cs.id DESC LIMIT 1", Integer.class, maNhanVien);
    }

    private int hoaDonThu(int registrationId) {
        return jdbc.queryForObject(
                "SELECT id FROM invoices WHERE registration_id = ?", Integer.class, registrationId);
    }

    private void muaGoi(String maGoi) {
        Long idGoi = jdbc.queryForObject(
                "SELECT id FROM memberships WHERE code = ?", Long.class, maGoi);
        given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("membershipId", idGoi))
                .when().post("/registrations").then().statusCode(201);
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

    private void doiVaiTro(String sdt, String vaiTro) {
        jdbc.update("UPDATE users SET primary_role = ? WHERE username = ?", vaiTro, sdt);
    }

    private void taoNhanVien(String sdt, String maNhanVien, String phongBan) {
        Long personId = jdbc.queryForObject(
                "SELECT person_id FROM users WHERE username = ?", Long.class, sdt);
        jdbc.update("INSERT INTO employees(person_id, employee_code, department, start_date) "
                  + "VALUES (?, ?, ?, CURRENT_DATE)", personId, maNhanVien, phongBan);
    }

    private Header auth(String token) {
        return new Header("Authorization", "Bearer " + token);
    }
}
