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

import java.util.HashMap;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

/**
 * Kiểm thử module thanh toán và check-in qua API thật.
 *
 * <p>Trọng tâm là hai điểm kiểm soát thất thoát:
 * <ul>
 *   <li>Tiền mặt bắt buộc gắn ca làm việc, cuối ca phải đối soát</li>
 *   <li>Check-in ghi lại CẢ lượt bị từ chối để đo hiệu quả chống gian lận</li>
 * </ul>
 * Cùng với điểm nối quan trọng nhất: thu đủ tiền thì hợp đồng tự kích hoạt và
 * sổ cái tự được cấp buổi.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ThanhToanVaCheckInTest {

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

    private String tokenHoiVien, tokenLeTan, tokenKeToan;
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
        doiVaiTro("0987654321", "RECEPTIONIST");
        taoNhanVien("0987654321", "EM-018", "FRONT_DESK");
        tokenLeTan = dangNhap("0987654321");

        dangKy("Le Thi Hoa", "0966777888");
        doiVaiTro("0966777888", "ACCOUNTANT");
        taoNhanVien("0966777888", "EM-021", "ACCOUNTING");
        tokenKeToan = dangNhap("0966777888");

        registrationId = muaGoi("PT-12");
        memberId = jdbc.queryForObject("SELECT id FROM members LIMIT 1", Integer.class);
    }

    // ==================================================== điểm nối quan trọng

    @Test
    @DisplayName("Thu đủ tiền thì hợp đồng TỰ kích hoạt và sổ cái TỰ được cấp buổi")
    void thuDuTienThiKichHoatVaCapBuoi() {
        moCa();
        int invoiceId = xuatHoaDon();

        // Trước khi trả tiền: hợp đồng chờ thanh toán, sổ cái trống
        assertThat(trangThaiHopDong()).isEqualTo("PENDING_PAYMENT");
        assertThat(soDuSoCai()).isZero();

        thuTien(invoiceId, 4_200_000, "CASH");

        // Sau khi trả đủ: cả ba thứ cùng thay đổi trong một giao dịch
        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(soDuSoCai()).isEqualTo(12);

        given().header(auth(tokenLeTan)).when().get("/billing/invoices/" + invoiceId)
                .then().statusCode(200)
                .body("status", equalTo("PAID"))
                .body("balanceDue", comparesEqualTo(0f));
    }

    @Test
    @DisplayName("Trả một phần thì chưa kích hoạt hợp đồng")
    void traMotPhanChuaKichHoat() {
        moCa();
        int invoiceId = xuatHoaDon();

        thuTien(invoiceId, 2_000_000, "CASH");

        given().header(auth(tokenLeTan)).when().get("/billing/invoices/" + invoiceId)
                .then().body("status", equalTo("PARTIALLY_PAID"))
                .body("balanceDue", comparesEqualTo(2200000f));

        assertThat(trangThaiHopDong()).isEqualTo("PENDING_PAYMENT");
        assertThat(soDuSoCai()).isZero();

        // Trả nốt phần còn lại thì mới kích hoạt
        thuTien(invoiceId, 2_200_000, "CASH");
        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(soDuSoCai()).isEqualTo(12);
    }

    @Test
    @DisplayName("Không thu quá số tiền còn nợ")
    void khongThuQuaSoConNo() {
        moCa();
        int invoiceId = xuatHoaDon();

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("invoiceId", invoiceId, "amount", 99_000_000, "method", "CASH"))
                .when().post("/billing/payments")
                .then().statusCode(400)
                .body("code", equalTo("OVERPAY"));
    }

    @Test
    @DisplayName("Hợp đồng vừa chốt mua hiện NGAY trong Công nợ, không cần chờ lễ tân xác nhận")
    void hopDongMoiHienNgayTrongCongNo() {
        given().header(auth(tokenLeTan)).when().get("/billing/invoices/unpaid")
                .then().statusCode(200)
                .body("registrationId", hasItem(registrationId))
                .body("find { it.registrationId == " + registrationId + " }.status", equalTo("UNPAID"));
    }

    @Test
    @DisplayName("Mỗi hợp đồng chỉ xuất được một hóa đơn")
    void moiHopDongMotHoaDon() {
        xuatHoaDon();

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("registrationId", registrationId))
                .when().post("/billing/invoices")
                .then().statusCode(409)
                .body("code", equalTo("INVOICE_EXISTS"));
    }

    // ============================================ xác nhận gói tập (1 lần bấm)

    @Test
    @DisplayName("Chưa có hóa đơn: xác nhận gói tập tự tạo hóa đơn, thu đủ tiền và kích hoạt")
    void xacNhanGoiTap_chuaCoHoaDon() {
        moCa();
        xacNhanGoiTap("BANK_TRANSFER").then().statusCode(200).body("status", equalTo("ACTIVE"));

        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        assertThat(soDuSoCai()).isEqualTo(12);
    }

    @Test
    @DisplayName("Đã có hóa đơn CHƯA thu (xuất riêng qua kế toán): xác nhận gói tập vẫn thu " +
                "được tiền vào đúng hóa đơn đó, không báo lỗi INVOICE_EXISTS")
    void xacNhanGoiTap_daCoHoaDonChuaThu() {
        moCa();
        int invoiceId = xuatHoaDon();

        xacNhanGoiTap("BANK_TRANSFER").then().statusCode(200).body("status", equalTo("ACTIVE"));

        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");
        given().header(auth(tokenLeTan)).when().get("/billing/invoices/" + invoiceId)
                .then().body("status", equalTo("PAID"));
    }

    @Test
    @DisplayName("Hóa đơn đã trả một phần: xác nhận gói tập chỉ thu đúng phần còn nợ")
    void xacNhanGoiTap_daTraMotPhan() {
        moCa();
        int invoiceId = xuatHoaDon();
        thuTien(invoiceId, 2_000_000, "CASH");

        xacNhanGoiTap("BANK_TRANSFER").then().statusCode(200).body("status", equalTo("ACTIVE"));

        given().header(auth(tokenLeTan)).when().get("/billing/invoices/" + invoiceId)
                .then().body("status", equalTo("PAID"))
                .body("paidAmount", comparesEqualTo(4200000f));
    }

    @Test
    @DisplayName("Hóa đơn đã thu đủ từ trước: xác nhận gói tập báo ĐÃ THANH TOÁN, " +
                "không phải lỗi INVOICE_EXISTS")
    void xacNhanGoiTap_daThuDu() {
        moCa();
        thuTien(xuatHoaDon(), 4_200_000, "CASH");

        xacNhanGoiTap("BANK_TRANSFER").then().statusCode(409).body("code", equalTo("ALREADY_PAID"));
    }

    // ==================================================== ca làm việc

    @Test
    @DisplayName("Chưa mở ca thì KHÔNG thu được tiền mặt")
    void chuaMoCaKhongThuTienMat() {
        int invoiceId = xuatHoaDon();

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("invoiceId", invoiceId, "amount", 4_200_000, "method", "CASH"))
                .when().post("/billing/payments")
                .then().statusCode(400)
                .body("code", equalTo("NO_OPEN_SHIFT"));
    }

    @Test
    @DisplayName("Chuyển khoản CŨNG phải mở ca: mọi khoản thu đều thuộc một ca")
    void chuyenKhoanChuaMoCaBiChan() {
        int invoiceId = xuatHoaDon();

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("invoiceId", invoiceId, "amount", 4_200_000, "method", "BANK_TRANSFER"))
                .when().post("/billing/payments")
                .then().statusCode(400)
                .body("code", equalTo("NO_OPEN_SHIFT"));

        assertThat(trangThaiHopDong()).isEqualTo("PENDING_PAYMENT");
    }

    @Test
    @DisplayName("Đã mở ca: chuyển khoản gắn đúng ca đang mở và được cộng vào số phải có của ca")
    void chuyenKhoanGanCaVaCongVaoSoPhaiCo() {
        moCa();
        int invoiceId = xuatHoaDon();

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("invoiceId", invoiceId, "amount", 4_200_000, "method", "BANK_TRANSFER"))
                .when().post("/billing/payments")
                .then().statusCode(201)
                .body("cashShiftId", notNullValue());

        assertThat(trangThaiHopDong()).isEqualTo("ACTIVE");

        // Số phải có tính cả chuyển khoản: đầu ca 0 + 4.200.000 chuyển khoản
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("countedCash", 0))
                .when().post("/billing/cash-shifts/close")
                .then().statusCode(400)
                .body("code", equalTo("REASON_REQUIRED"));

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("countedCash", 4_200_000))
                .when().post("/billing/cash-shifts/close")
                .then().statusCode(200)
                .body("status", equalTo("CLOSED"))
                .body("expectedCash", comparesEqualTo(4200000f))
                .body("difference", comparesEqualTo(0f));
    }

    @Test
    @DisplayName("Không mở được hai ca cùng lúc")
    void khongMoHaiCa() {
        moCa();

        given().header(auth(tokenLeTan))
                .when().post("/billing/cash-shifts/open")
                .then().statusCode(409)
                .body("code", equalTo("SHIFT_ALREADY_OPEN"));
    }

    @Test
    @DisplayName("Đóng ca khớp sổ thì ca đóng bình thường")
    void dongCaKhopSo() {
        moCa();
        thuTien(xuatHoaDon(), 4_200_000, "CASH");

        // Đầu ca 0 (chưa có ca nào đóng) + thu 4.200.000 = 4.200.000
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("countedCash", 4_200_000))
                .when().post("/billing/cash-shifts/close")
                .then().statusCode(200)
                .body("status", equalTo("CLOSED"))
                .body("expectedCash", comparesEqualTo(4200000f))
                .body("difference", comparesEqualTo(0f));
    }

    @Test
    @DisplayName("Tiền đếm được LỆCH sổ thì bắt buộc giải trình")
    void lechTienPhaiGiaiTrinh() {
        moCa();
        thuTien(xuatHoaDon(), 4_200_000, "CASH");

        // Thiếu 50.000 mà không ghi lý do
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("countedCash", 4_150_000))
                .when().post("/billing/cash-shifts/close")
                .then().statusCode(400)
                .body("code", equalTo("REASON_REQUIRED"));

        // Có lý do thì đóng được, nhưng đánh dấu là ca lệch tiền
        Map<String, Object> body = new HashMap<>();
        body.put("countedCash", 4_150_000);
        body.put("reason", "Tra thua tien khach luc 15h, da ghi so tay");

        given().contentType(ContentType.JSON).header(auth(tokenLeTan)).body(body)
                .when().post("/billing/cash-shifts/close")
                .then().statusCode(200)
                .body("status", equalTo("DISCREPANCY"))
                .body("difference", comparesEqualTo(-50000f));
    }

    @Test
    @DisplayName("Chưa có ca nào từng đóng thì không có gợi ý tiền đầu ca -> 204")
    void chuaCoCaNaoDong_khongCoGoiY() {
        given().header(auth(tokenLeTan))
                .when().get("/billing/cash-shifts/last-closed")
                .then().statusCode(204);

        // Ca đang MỞ chưa đóng cũng chưa tính là có số đếm
        moCa();
        given().header(auth(tokenLeTan))
                .when().get("/billing/cash-shifts/last-closed")
                .then().statusCode(204);
    }

    @Test
    @DisplayName("Két chung: tiền đếm được cuối ca của lễ tân này là gợi ý đầu ca cho lễ tân KHÁC")
    void tienDauCa_noiTiepCaCuaNguoiKhac() {
        moCa();
        thuTien(xuatHoaDon(), 4_200_000, "CASH");
        dongCa(4_200_000);

        // Lễ tân thứ hai (ca sau) gọi: thấy số của ca trước, không chỉ ca của chính mình
        dangKy("Pham Thi Lan", "0933444555");
        doiVaiTro("0933444555", "RECEPTIONIST");
        taoNhanVien("0933444555", "EM-030", "FRONT_DESK");
        String tokenLeTan2 = dangNhap("0933444555");

        given().header(auth(tokenLeTan2))
                .when().get("/billing/cash-shifts/last-closed")
                .then().statusCode(200)
                .body("countedCash", comparesEqualTo(4200000f))
                .body("employeeName", equalTo("Vu Thi Mai"))
                .body("status", equalTo("CLOSED"));
    }

    @Test
    @DisplayName("Gợi ý lấy ca đóng GẦN NHẤT; hội viên không gọi được")
    void tienDauCa_layCaDongGanNhat() {
        moCa();
        dongCa(0);

        moCa();
        thuTien(xuatHoaDon(), 1_000_000, "CASH");
        dongCa(1_000_000);

        given().header(auth(tokenLeTan))
                .when().get("/billing/cash-shifts/last-closed")
                .then().statusCode(200)
                .body("countedCash", comparesEqualTo(1000000f));

        given().header(auth(tokenHoiVien))
                .when().get("/billing/cash-shifts/last-closed")
                .then().statusCode(403);
    }

    // ==================================================== tiền đầu ca do hệ thống tính

    @Test
    @DisplayName("Tiền đầu ca nối tiếp số đếm được của ca trước, qua cả endpoint gợi ý lẫn ca mở thật")
    void tienDauCaNoiTiepCaTruoc() {
        // Chưa có ca nào đóng: quầy bắt đầu từ 0
        given().header(auth(tokenLeTan)).when().get("/billing/cash-shifts/opening-balance")
                .then().statusCode(200)
                .body("openingBalance", comparesEqualTo(0f))
                .body("source", equalTo("CA_DAU_TIEN"));

        moCa();
        thuTien(xuatHoaDon(), 4_200_000, "CASH");
        dongCa(4_200_000);

        given().header(auth(tokenLeTan)).when().get("/billing/cash-shifts/opening-balance")
                .then().statusCode(200)
                .body("openingBalance", comparesEqualTo(4200000f))
                .body("source", equalTo("NOI_TIEP_CA_TRUOC"));

        // Ca mới mở ra mang đúng số đó, kể cả khi qua ngày: không có mốc thời gian nào đưa về 0
        given().header(auth(tokenLeTan)).when().post("/billing/cash-shifts/open")
                .then().statusCode(201)
                .body("openingBalance", comparesEqualTo(4200000f));
    }

    @Test
    @DisplayName("Lễ tân không tự khai được tiền đầu ca: số gửi lên bị bỏ qua, hệ thống dùng số của ca trước")
    void leTanKhongTuKhaiTienDauCa() {
        moCa();
        thuTien(xuatHoaDon(), 4_200_000, "CASH");
        dongCa(4_200_000);

        // Khai thấp để "bỏ túi" phần chênh: bị bỏ qua
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("openingBalance", 1_000_000))
                .when().post("/billing/cash-shifts/open")
                .then().statusCode(201)
                .body("openingBalance", comparesEqualTo(4200000f));

        // Cuối ca không thu gì thêm: phải còn đủ 4.200.000, đếm thiếu thì bắt buộc giải trình
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("countedCash", 1_000_000))
                .when().post("/billing/cash-shifts/close")
                .then().statusCode(400)
                .body("code", equalTo("REASON_REQUIRED"));
    }

    @Test
    @DisplayName("Kế toán đã xác nhận nhận tiền của ca gần nhất thì tiền đầu ca về 0; chưa xác nhận thì vẫn nối tiếp")
    void tienDauCaVeKhongKhiKeToanDaNhanTien() {
        moCa();
        thuTien(xuatHoaDon(), 4_200_000, "CASH");
        dongCa(4_200_000);
        int caId = jdbc.queryForObject("SELECT id FROM cash_shifts ORDER BY id DESC LIMIT 1", Integer.class);

        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + caId + "/confirm")
                .then().statusCode(200);

        given().header(auth(tokenLeTan)).when().get("/billing/cash-shifts/opening-balance")
                .then().statusCode(200)
                .body("openingBalance", comparesEqualTo(0f))
                .body("source", equalTo("KE_TOAN_DA_NHAN"));

        // Kế toán hủy xác nhận (bấm nhầm) thì tiền vẫn còn ở quầy: nối tiếp lại
        given().header(auth(tokenKeToan)).when().post("/finance/cash-shifts/" + caId + "/unconfirm")
                .then().statusCode(200);
        given().header(auth(tokenLeTan)).when().get("/billing/cash-shifts/opening-balance")
                .then().statusCode(200)
                .body("openingBalance", comparesEqualTo(4200000f))
                .body("source", equalTo("NOI_TIEP_CA_TRUOC"));
    }

    // ==================================================== check-in

    @Test
    @DisplayName("Hợp đồng đang chạy thì cho vào, trả kèm số ngày còn lại")
    void hopDongDangChayThiChoVao() {
        kichHoatHopDong();

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("memberId", memberId))
                .when().post("/check-ins")
                .then().statusCode(200)
                .body("result", equalTo("ALLOWED"))
                .body("choPhepVao", equalTo(true))
                .body("memberName", equalTo("Nguyen Van An"))
                .body("soNgayConLai", greaterThan(0))
                .body("thongBao", containsString("Mời vào tập"));
    }

    @Test
    @DisplayName("Còn nợ tiền thì bị chặn, lễ tân không có cách nào cho vào")
    void conNoThiChan() {
        // Hợp đồng đang chạy nhưng hóa đơn chưa trả. API không còn cho kích hoạt khi
        // chưa thu đủ tiền, nên dựng thẳng trạng thái này trong CSDL (vd. hóa đơn bị
        // mở lại sau khi hợp đồng đã chạy) để kiểm tra riêng nhánh check-in.
        int invoiceId = xuatHoaDon();
        jdbc.update("UPDATE registrations SET status = 'ACTIVE', "
                  + "start_date = CURRENT_DATE, end_date = CURRENT_DATE + 90 WHERE id = ?",
                registrationId);

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("memberId", memberId))
                .when().post("/check-ins")
                .then().statusCode(200)
                .body("result", equalTo("DENIED_UNPAID"))
                .body("choPhepVao", equalTo(false));

        // Gửi thêm cờ "override" cũ cũng không đổi được kết quả
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("memberId", memberId, "override", true))
                .when().post("/check-ins")
                .then().statusCode(200)
                .body("result", equalTo("DENIED_UNPAID"))
                .body("choPhepVao", equalTo(false));

        assertThat(invoiceId).isPositive();
    }

    @Test
    @DisplayName("Chưa có hợp đồng nào chạy thì bị chặn vì chưa thanh toán")
    void chuaCoHopDongThiChan() {
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("memberId", memberId))
                .when().post("/check-ins")
                .then().statusCode(200)
                .body("result", equalTo("DENIED_UNPAID"))
                .body("thongBao", containsString("thu tiền"));
    }

    @Test
    @DisplayName("Đang ở TRONG phòng mà lại quét vào thì bị từ chối kèm lý do")
    void dangTrongPhongThiBiTuChoiKemLyDo() {
        kichHoatHopDong();
        quetVao();

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("memberId", memberId))
                .when().post("/check-ins")
                .then().statusCode(200)
                .body("result", equalTo("DENIED_ALREADY_INSIDE"))
                .body("incidentNote", containsString("chưa Checkout"));
    }

    @Test
    @DisplayName("Đang trong phòng mà tự bấm request lại thì KHÔNG hiện cho lễ tân thấy")
    void dangTrongPhongThiKhongHienChoLeTan() {
        kichHoatHopDong();
        quetVao();

        // Hội viên lỡ bấm "Tôi đã đến phòng tập" lần nữa dù đang ở trong rồi — API vẫn trả
        // lời ngay cho hội viên biết (không phải chờ lễ tân), nhưng không được đẩy vào hàng
        // đợi màn hình quầy: lễ tân sẽ luôn từ chối nó, đưa vào hàng đợi chỉ gây nhiễu và có
        // rủi ro lễ tân bấm "bỏ qua" khiến app hội viên hiện nhầm thông báo đã được xác nhận.
        given().header(auth(tokenHoiVien))
                .when().post("/check-ins/self-request")
                .then().statusCode(200)
                .body("result", equalTo("DENIED_ALREADY_INSIDE"))
                .body("choPhepVao", equalTo(false));

        given().header(auth(tokenLeTan)).when().get("/check-ins/pending-requests")
                .then().statusCode(200).body("size()", equalTo(0));
    }

    @Test
    @DisplayName("Lễ tân từ chối yêu cầu tự check-in kèm lý do — app hội viên biết ngay là bị từ chối")
    void tuChoiYeuCauCoLyDo() {
        kichHoatHopDong();

        given().header(auth(tokenHoiVien)).when().post("/check-ins/self-request")
                .then().statusCode(200);

        given().header(auth(tokenLeTan)).when().get("/check-ins/pending-requests")
                .then().statusCode(200).body("size()", equalTo(1));

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("lyDo", "Không nhận ra khuôn mặt trong ảnh, cần xuất trình CCCD"))
                .when().post("/check-ins/pending-requests/" + memberId + "/reject")
                .then().statusCode(200)
                .body("result", equalTo("DENIED_MANUAL"))
                .body("choPhepVao", equalTo(false));

        // Đã bị từ chối rồi thì không còn nằm trong hàng đợi lễ tân nữa
        given().header(auth(tokenLeTan)).when().get("/check-ins/pending-requests")
                .then().statusCode(200).body("size()", equalTo(0));

        // App hội viên poll lại phải thấy RÕ RÀNG là bị từ chối kèm lý do — không phải
        // "Đã xác nhận, mời vào tập" như hành vi cũ (chỉ xóa khỏi hàng đợi, không ghi vết).
        given().header(auth(tokenHoiVien)).when().get("/check-ins/self-status")
                .then().statusCode(200)
                .body("status", equalTo("CONFIRMED"))
                .body("choPhepVao", equalTo(false))
                .body("lyDo", equalTo("Không nhận ra khuôn mặt trong ảnh, cần xuất trình CCCD"));
    }

    @Test
    @DisplayName("Từ chối yêu cầu tự check-in mà không nhập lý do thì bị chặn")
    void tuChoiThieuLyDoThiChan() {
        kichHoatHopDong();
        given().header(auth(tokenHoiVien)).when().post("/check-ins/self-request")
                .then().statusCode(200);

        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("lyDo", ""))
                .when().post("/check-ins/pending-requests/" + memberId + "/reject")
                .then().statusCode(400);
    }

    @Test
    @DisplayName("Checkout rồi thì lượt vào được đóng lại")
    void quetRaThiDongLuot() {
        kichHoatHopDong();
        quetVao();

        given().header(auth(tokenLeTan))
                .when().post("/check-ins/" + memberId + "/check-out")
                .then().statusCode(200);

        given().header(auth(tokenLeTan)).when().get("/check-ins/inside")
                .then().statusCode(200).body("size()", equalTo(0));
    }

    @Test
    @DisplayName("Hội viên thường KHÔNG tự quét check-in cho mình được")
    void hoiVienKhongTuQuet() {
        given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("memberId", memberId))
                .when().post("/check-ins")
                .then().statusCode(403);
    }

    // ==================================================== tiện ích

    private void moCa() {
        given().header(auth(tokenLeTan))
                .when().post("/billing/cash-shifts/open").then().statusCode(201);
    }

    private void dongCa(int demDuoc) {
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("countedCash", demDuoc))
                .when().post("/billing/cash-shifts/close").then().statusCode(200);
    }

    /**
     * Hóa đơn giờ được xuất NGAY lúc lập hợp đồng (xem RegistrationService),
     * không còn chờ tới lúc gọi endpoint này — nên chỉ cần lấy lại id đã có sẵn.
     */
    private int xuatHoaDon() {
        return jdbc.queryForObject(
                "SELECT id FROM invoices WHERE registration_id = ?", Integer.class, registrationId);
    }

    private int thuTien(int invoiceId, int soTien, String hinhThuc) {
        return given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("invoiceId", invoiceId, "amount", soTien, "method", hinhThuc))
                .when().post("/billing/payments").then().statusCode(201)
                .extract().path("id");
    }

    private io.restassured.response.Response xacNhanGoiTap(String hinhThuc) {
        return given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("method", hinhThuc))
                .when().post("/billing/registrations/" + registrationId + "/confirm");
    }

    private void kichHoatHopDong() {
        moCa();
        thuTien(xuatHoaDon(), 4_200_000, "CASH");
    }

    private void quetVao() {
        given().contentType(ContentType.JSON).header(auth(tokenLeTan))
                .body(Map.of("memberId", memberId))
                .when().post("/check-ins").then().statusCode(200);
    }

    private String trangThaiHopDong() {
        return given().header(auth(tokenHoiVien))
                .when().get("/registrations/" + registrationId)
                .then().statusCode(200).extract().path("status");
    }

    private int soDuSoCai() {
        return given().header(auth(tokenHoiVien))
                .when().get("/registrations/" + registrationId + "/credit-ledger")
                .then().statusCode(200).extract().path("soDuHienTai");
    }

    private int muaGoi(String maGoi) {
        Long idGoi = jdbc.queryForObject(
                "SELECT id FROM memberships WHERE code = ?", Long.class, maGoi);
        return given().contentType(ContentType.JSON).header(auth(tokenHoiVien))
                .body(Map.of("membershipId", idGoi))
                .when().post("/registrations").then().statusCode(201)
                .extract().path("id");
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
