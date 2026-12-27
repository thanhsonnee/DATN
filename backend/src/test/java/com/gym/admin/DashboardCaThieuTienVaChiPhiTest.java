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
import static org.hamcrest.Matchers.*;

/**
 * Dashboard Admin: thấy lý do lễ tân đóng ca lệch tiền, lý do Kế toán nhận thiếu (theo ca, theo tháng),
 * chi phí phòng tập cạnh doanh thu.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DashboardCaThieuTienVaChiPhiTest {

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

    private String tokenHoiVien, tokenLeTanA, tokenLeTanB, tokenKeToan, tokenAdmin;
    private int invoiceA, invoiceB;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.basePath = "/api/v1";

        jdbc.execute("SET session_replication_role = replica");
        jdbc.execute("TRUNCATE persons, users, members, employees, registrations, "
                   + "session_credit_ledger, invoices, payments, cash_shifts, check_ins, expenses, payroll_runs "
                   + "RESTART IDENTITY CASCADE");
        jdbc.execute("SET session_replication_role = DEFAULT");
        for (String seq : new String[]{"member_code_seq", "registration_code_seq",
                                       "invoice_no_seq", "payment_no_seq"}) {
            jdbc.execute("ALTER SEQUENCE " + seq + " RESTART 1");
        }

        tokenHoiVien = dangKy("Nguyen Van An", "0912345678");
        tokenLeTanA = nhanVien("Vu Thi Mai", "0987654321", "RECEPTIONIST", "EM-018", "FRONT_DESK");
        tokenLeTanB = nhanVien("Pham Thi Lan", "0933444555", "RECEPTIONIST", "EM-030", "FRONT_DESK");
        tokenKeToan = nhanVien("Le Thi Hoa", "0966777888", "ACCOUNTANT", "EM-021", "ACCOUNTING");
        dangKy("Tran Quan Tri", "0900000001");
        jdbc.update("UPDATE users SET primary_role = 'ADMIN' WHERE username = '0900000001'");
        tokenAdmin = dangNhap("0900000001");

        muaGoi("PT-12");
        muaGoi("PT-12");
        invoiceA = hoaDonThu(1);
        invoiceB = hoaDonThu(2);
    }

    @Test
    @DisplayName("Lý do lễ tân lệch tiền và lý do Kế toán nhận thiếu hiện ra theo ca, đúng tháng")
    void thayLyDoThieuTienCuaLeTanVaKeToan() {
        // Lễ tân A đóng ca lệch: sổ 1.000.000, đếm 900.000
        given().header(auth(tokenLeTanA)).post("/billing/cash-shifts/open").then().statusCode(201);
        thuTien(tokenLeTanA, invoiceA, 1_000_000);
        dongCa(tokenLeTanA, 900_000, "Tra thua cho khach");

        // Lễ tân B đóng ca đúng sổ, nhưng Kế toán chỉ nhận 1.500.000 / 2.000.000
        given().header(auth(tokenLeTanB)).post("/billing/cash-shifts/open").then().statusCode(201);
        thuTien(tokenLeTanB, invoiceB, 2_000_000);
        // Tiền đầu ca của B nối từ ca A chưa bàn giao, nên số phải có lấy từ chính hệ thống
        int phaiCoB = (int) Math.round(given().header(auth(tokenLeTanB)).get("/billing/cash-shifts/current")
                .then().statusCode(200).extract().jsonPath().getDouble("expectedCash"));
        dongCa(tokenLeTanB, phaiCoB, null);
        int caB = idCa("EM-030");
        given().contentType(ContentType.JSON).header(auth(tokenKeToan))
                .body(Map.of("receivedAmount", 1_500_000, "reason", "Lễ tân còn giữ 500k đi đổi tiền lẻ"))
                .post("/finance/cash-shifts/" + caB + "/confirm").then().statusCode(200);

        given().header(auth(tokenAdmin)).get("/admin/dashboard").then().statusCode(200)
                .body("cashShiftIssues.receptionist", hasSize(1))
                .body("cashShiftIssues.receptionist[0].employeeCode", equalTo("EM-018"))
                .body("cashShiftIssues.receptionist[0].difference", comparesEqualTo(-100000f))
                .body("cashShiftIssues.receptionist[0].reason", equalTo("Tra thua cho khach"))
                .body("cashShiftIssues.accountant", hasSize(1))
                .body("cashShiftIssues.accountant[0].shiftId", equalTo(caB))
                .body("cashShiftIssues.accountant[0].receptionistCode", equalTo("EM-030"))
                .body("cashShiftIssues.accountant[0].accountantName", equalTo("Le Thi Hoa"))
                .body("cashShiftIssues.accountant[0].outstandingAfter", comparesEqualTo(500000f))
                .body("cashShiftIssues.accountant[0].reason", equalTo("Lễ tân còn giữ 500k đi đổi tiền lẻ"))
                .body("cashShiftIssues.accountant[0].stillOutstanding", equalTo(true));

        // Kế toán nhận bù phần thiếu: lần thiếu cũ vẫn còn trong lịch sử nhưng không còn "đang thiếu"
        given().contentType(ContentType.JSON).header(auth(tokenKeToan)).body(Map.of())
                .post("/finance/cash-shifts/" + caB + "/confirm").then().statusCode(200);
        given().header(auth(tokenAdmin)).get("/admin/dashboard").then().statusCode(200)
                .body("cashShiftIssues.accountant", hasSize(1))
                .body("cashShiftIssues.accountant[0].stillOutstanding", equalTo(false));

        // Tháng khác (năm ngoái) thì không có ca thiếu nào
        int namTruoc = LocalDate.now().getYear() - 1;
        given().header(auth(tokenAdmin)).get("/admin/dashboard?month=6&year=" + namTruoc).then().statusCode(200)
                .body("cashShiftIssues.receptionist", hasSize(0))
                .body("cashShiftIssues.accountant", hasSize(0));
    }

    @Test
    @DisplayName("Chi phí cùng tháng hiện cạnh doanh thu; lương lấy từ bảng lương đã duyệt, không nằm trong chi phí vận hành")
    void chiPhiThangHienCanhDoanhThu() {
        given().header(auth(tokenLeTanA)).post("/billing/cash-shifts/open").then().statusCode(201);
        thuTien(tokenLeTanA, invoiceA, 3_000_000);
        dongCa(tokenLeTanA, 3_000_000, null);

        chi("RENT", 10_000_000, LocalDate.now());
        chi("UTILITIES", 2_000_000, LocalDate.now());
        jdbc.update("INSERT INTO payroll_runs (payroll_code, period_month, period_year, total_net_salary, status) "
                  + "VALUES ('PAY-TEST-001', ?, ?, 5000000, 'APPROVED')",
                LocalDate.now().getMonthValue(), LocalDate.now().getYear());
        chi("RENT", 99_000_000, LocalDate.now().minusMonths(2)); // tháng khác, không tính

        given().header(auth(tokenAdmin)).get("/admin/dashboard").then().statusCode(200)
                .body("revenueOverview.revenue", comparesEqualTo(3000000f))
                .body("revenueOverview.operatingExpenses", comparesEqualTo(12000000f))
                .body("revenueOverview.salaryCost", comparesEqualTo(5000000f))
                .body("revenueOverview.totalCost", comparesEqualTo(17000000f))
                .body("revenueOverview.balance", comparesEqualTo(-14000000f))
                .body("revenueOverview.expensesByCategory.find { it.category == 'RENT' }.amount",
                        comparesEqualTo(10000000f));
    }

    @Test
    @DisplayName("Lợi nhuận 12 tháng: tháng hiện tại = doanh thu trừ chi phí, tháng chưa tới để trống")
    void loiNhuan12Thang() {
        given().header(auth(tokenLeTanA)).post("/billing/cash-shifts/open").then().statusCode(201);
        thuTien(tokenLeTanA, invoiceA, 3_000_000);
        dongCa(tokenLeTanA, 3_000_000, null);
        chi("RENT", 1_000_000, LocalDate.now());

        int thangNay = LocalDate.now().getMonthValue();
        given().header(auth(tokenAdmin)).get("/admin/dashboard").then().statusCode(200)
                .body("monthlyProfit", hasSize(12))
                .body("monthlyProfit.month", contains(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12))
                .body("monthlyProfit.find { it.month == " + thangNay + " }.revenue", comparesEqualTo(3000000f))
                .body("monthlyProfit.find { it.month == " + thangNay + " }.totalCost", comparesEqualTo(1000000f))
                .body("monthlyProfit.find { it.month == " + thangNay + " }.profit", comparesEqualTo(2000000f));

        // Năm sau: chưa tháng nào tới → cả 12 tháng để trống (null), không phải 0
        given().header(auth(tokenAdmin)).get("/admin/dashboard?month=1&year=" + (LocalDate.now().getYear() + 1))
                .then().statusCode(200)
                .body("monthlyProfit", hasSize(12))
                .body("monthlyProfit.profit", everyItem(nullValue()));
    }

    @Test
    @DisplayName("Không ghi được khoản chi nhóm lương, và payments chỉ nhận trạng thái SUCCEEDED")
    void rangBuocNhomLuongVaTrangThaiThanhToan() {
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> chi("SALARY", 1_000_000, LocalDate.now()));
        String rangBuoc = jdbc.queryForObject(
                "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'chk_pay_status'", String.class);
        org.junit.jupiter.api.Assertions.assertTrue(rangBuoc.contains("SUCCEEDED") && !rangBuoc.contains("PENDING"),
                "chk_pay_status phải chỉ cho SUCCEEDED: " + rangBuoc);
    }

    @Test
    @DisplayName("Chỉ truyền tháng mà thiếu năm thì bị từ chối")
    void thieuNamThiTuChoi() {
        given().header(auth(tokenAdmin)).get("/admin/dashboard?month=5").then().statusCode(400)
                .body("code", equalTo("INVALID_PERIOD"));
    }

    // ==================================================== tiện ích

    private void dongCa(String token, int demDuoc, String lyDo) {
        Map<String, Object> body = lyDo == null
                ? Map.of("countedCash", demDuoc)
                : Map.of("countedCash", demDuoc, "reason", lyDo);
        given().contentType(ContentType.JSON).header(auth(token)).body(body)
                .post("/billing/cash-shifts/close").then().statusCode(200);
    }

    private void thuTien(String token, int invoiceId, int soTien) {
        given().contentType(ContentType.JSON).header(auth(token))
                .body(Map.of("invoiceId", invoiceId, "amount", soTien, "method", "CASH"))
                .post("/billing/payments").then().statusCode(201);
    }

    private void chi(String nhom, int soTien, LocalDate ngay) {
        jdbc.update("INSERT INTO expenses(expense_no, category, title, amount, spent_at) VALUES (?, ?, ?, ?, ?)",
                "EXP-T-" + System.nanoTime(), nhom, "Chi " + nhom, soTien, ngay);
    }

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
        Long idGoi = jdbc.queryForObject("SELECT id FROM memberships WHERE code = ?", Long.class, maGoi);
        given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("membershipId", idGoi))
                .post("/registrations").then().statusCode(201);
    }

    private String nhanVien(String hoTen, String sdt, String vaiTro, String ma, String phongBan) {
        dangKy(hoTen, sdt);
        jdbc.update("UPDATE users SET primary_role = ? WHERE username = ?", vaiTro, sdt);
        Long personId = jdbc.queryForObject("SELECT person_id FROM users WHERE username = ?", Long.class, sdt);
        jdbc.update("INSERT INTO employees(person_id, employee_code, department, start_date) "
                  + "VALUES (?, ?, ?, CURRENT_DATE)", personId, ma, phongBan);
        return dangNhap(sdt);
    }

    private String dangKy(String hoTen, String sdt) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("fullName", hoTen, "phone", sdt, "password", "MatKhau@2026"))
                .post("/auth/register").then().statusCode(201).extract().path("accessToken");
    }

    private String dangNhap(String sdt) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("username", sdt, "password", "MatKhau@2026"))
                .post("/auth/login").then().statusCode(200).extract().path("accessToken");
    }

    private Header auth(String token) {
        return new Header("Authorization", "Bearer " + token);
    }
}
