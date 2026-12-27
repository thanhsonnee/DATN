package com.gym.billing.service;

import com.gym.billing.api.dto.CashShiftResponse;
import com.gym.billing.api.dto.InvoiceResponse;
import com.gym.billing.api.dto.PaymentResponse;
import com.gym.billing.domain.*;
import com.gym.billing.repository.CashShiftRepository;
import com.gym.billing.repository.InvoiceRepository;
import com.gym.billing.repository.PaymentRepository;
import com.gym.common.exception.ApiException;
import com.gym.common.util.CodeGenerator;
import com.gym.identity.domain.Employee;
import com.gym.identity.domain.User;
import com.gym.identity.repository.EmployeeRepository;
import com.gym.identity.repository.UserRepository;
import com.gym.membership.api.dto.RegistrationResponse;
import com.gym.membership.domain.Registration;
import com.gym.membership.domain.RegistrationStatus;
import com.gym.membership.repository.RegistrationRepository;
import com.gym.membership.service.RegistrationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Hóa đơn, thu tiền và đối soát tiền mặt theo ca.
 *
 * <h3>Điểm nối quan trọng của hệ thống</h3>
 * Khi hóa đơn được thu đủ, dịch vụ này <b>tự kích hoạt hợp đồng</b>, và việc kích
 * hoạt lại tự cấp buổi vào sổ cái. Cả ba việc nằm trong <b>một giao dịch</b>: hoặc
 * cùng thành công, hoặc cùng quay lui. Không thể có chuyện khách trả tiền xong mà
 * hợp đồng chưa chạy, hay hợp đồng chạy mà sổ cái trống.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {

    // Trả DTO chứ không trả entity: dữ liệu liên kết chỉ nạp được khi còn trong
    // giao dịch, mà controller thì chạy sau khi giao dịch đã đóng.

    private final InvoiceRepository invoiceRepo;
    private final PaymentRepository paymentRepo;
    private final CashShiftRepository shiftRepo;
    private final RegistrationRepository registrationRepo;
    private final EmployeeRepository employeeRepo;
    private final UserRepository userRepo;
    private final RegistrationService registrationService;
    private final CodeGenerator codeGenerator;

    // ---------------------------------------------------------------- hóa đơn

    /**
     * Xuất hóa đơn cho một hợp đồng.
     *
     * <p>Số tiền sao chép từ {@code registration.finalPrice} đúng một lần tại đây.
     * Mỗi hợp đồng chỉ có một hóa đơn — mua hai gói thì tạo hai hợp đồng riêng.
     */
    @Transactional
    public InvoiceResponse xuatHoaDon(Long registrationId, Long actorUserId, LocalDate hanThanhToan) {

        Registration r = registrationRepo.findById(registrationId)
                .filter(x -> x.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hợp đồng"));

        invoiceRepo.findByRegistrationIdAndDeletedAtIsNull(registrationId).ifPresent(inv -> {
            throw ApiException.conflict("INVOICE_EXISTS",
                    "Hợp đồng này đã có hóa đơn " + inv.getInvoiceNo());
        });

        Invoice inv = new Invoice();
        inv.setInvoiceNo(codeGenerator.nextInvoiceNo());
        inv.setMember(r.getMember());
        inv.setRegistration(r);
        inv.setDescription(r.getMembership().getName());
        inv.setTotalAmount(r.getFinalPrice());
        inv.setStatus(InvoiceStatus.UNPAID);
        inv.setDueDate(hanThanhToan);

        inv = invoiceRepo.save(inv);
        log.info("Xuất hóa đơn {} cho hợp đồng {}: {} đ",
                inv.getInvoiceNo(), r.getRegistrationCode(), inv.getTotalAmount());
        return InvoiceResponse.from(inv);
    }

    /**
     * Xác nhận gói tập — thao tác MỘT LẦN BẤM cho lễ tân, gộp xuất hóa đơn và
     * thu đủ tiền vào cùng một giao dịch.
     *
     * <p>"Hóa đơn" vẫn tồn tại bên dưới (cần cho sổ công nợ của kế
     * toán), nhưng lễ tân không cần biết khái niệm đó — chỉ cần bấm xác nhận
     * sau khi đã cầm tiền hoặc thấy tiền về tài khoản.
     *
     * <p><b>Idempotent theo hợp đồng:</b> hợp đồng có thể đã có hóa đơn từ trước
     * (vd. kế toán xuất hóa đơn công nợ riêng qua {@link #xuatHoaDon}) — trường
     * hợp đó bỏ qua bước tạo mới, thu thẳng vào hóa đơn đã có. {@link #thuTien}
     * tự chặn và báo lỗi rõ ràng nếu hóa đơn đó đã thu đủ hoặc đã bị hủy.
     */
    @Transactional
    public RegistrationResponse xacNhanGoiTap(Long registrationId, Long actorUserId,
                                              PaymentMethod hinhThuc, BigDecimal soTienThu) {
        Invoice inv = invoiceRepo.findByRegistrationIdAndDeletedAtIsNull(registrationId).orElse(null);

        Long invoiceId;
        BigDecimal conNo;
        if (inv == null) {
            InvoiceResponse created = xuatHoaDon(registrationId, actorUserId, LocalDate.now());
            invoiceId = created.id();
            conNo = created.totalAmount();
        } else {
            invoiceId = inv.getId();
            conNo = inv.getTotalAmount().subtract(inv.getPaidAmount());
        }

        // Không nhập số tiền = thu ĐỦ (hành vi mặc định cho lễ tân bấm nhanh khi
        // khách trả đủ). Nhập ít hơn để demo/ghi nhận cọc trước — thuTien() tự
        // để hóa đơn ở PARTIALLY_PAID và KHÔNG kích hoạt hợp đồng khi chưa đủ.
        BigDecimal soTien = soTienThu != null ? soTienThu : conNo;

        thuTien(invoiceId, soTien, hinhThuc, actorUserId);
        return registrationService.getById(registrationId);
    }

    // ---------------------------------------------------------------- thu tiền

    /**
     * Ghi nhận một khoản thu.
     *
     * <p>Mọi khoản thu (tiền mặt hay chuyển khoản...) bắt buộc có ca làm việc đang
     * mở của người thu — nếu không, khoản thu sẽ nằm ngoài mọi lần đối soát. Số tiền
     * phải có của ca cộng khoản thu này dù là hình thức nào.
     *
     * <p>Khi hóa đơn được thu đủ, hợp đồng tự kích hoạt và sổ cái tự được cấp buổi.
     */
    @Transactional
    public PaymentResponse thuTien(Long invoiceId, BigDecimal soTien, PaymentMethod hinhThuc,
                           Long actorUserId) {

        // Khóa dòng hóa đơn ngay từ đầu: nếu không, hai khoản thu đồng thời đều có
        // thể đọc cùng số nợ còn lại trước khi khoản kia kịp ghi, nên mỗi khoản
        // riêng lẻ đều qua được chặn OVERPAY dưới đây dù cộng lại đã vượt số nợ thật.
        Invoice inv = invoiceRepo.khoaHoaDon(invoiceId)
                .filter(x -> x.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn"));

        if (inv.getStatus() == InvoiceStatus.PAID) {
            throw ApiException.conflict("ALREADY_PAID", "Hóa đơn này đã thanh toán đủ");
        }
        if (soTien == null || soTien.compareTo(BigDecimal.ZERO) <= 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Số tiền thu phải lớn hơn 0");
        }

        BigDecimal tien = soTien.setScale(2, RoundingMode.HALF_UP);
        BigDecimal conNo = inv.getTotalAmount().subtract(inv.getPaidAmount());
        if (tien.compareTo(conNo) > 0) {
            throw ApiException.badRequest("OVERPAY",
                    "Số tiền thu vượt quá số còn nợ. Còn nợ " + conNo + " đ");
        }

        User actor = userRepo.findById(actorUserId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản"));

        Payment p = new Payment();
        p.setPaymentNo(codeGenerator.nextPaymentNo());
        p.setMember(inv.getMember());
        p.setInvoice(inv);
        p.setMethod(hinhThuc);
        p.setAmount(tien);
        p.setStatus(PaymentStatus.SUCCEEDED);
        p.setPaidAt(OffsetDateTime.now());
        p.setReceivedBy(actor);

        // MỌI khoản thu phải gắn ca đang mở của người thu, nếu không sẽ lọt ngoài đối soát
        p.setCashShift(caDangMoCuaNhanVien(actor));

        p = paymentRepo.save(p);
        capNhatHoaDonSauKhiThu(inv);

        log.info("Thu {} đ cho hóa đơn {} bằng {}", tien, inv.getInvoiceNo(), hinhThuc);
        return PaymentResponse.from(p);
    }

    /**
     * Cập nhật hóa đơn sau mỗi khoản thu, và kích hoạt hợp đồng khi đã thu đủ.
     *
     * <p>Tính lại tổng đã thu từ danh sách khoản thu chứ không cộng dồn vào cột
     * cũ: cách này tự sửa được nếu có khoản thu bị bổ sung về sau.
     */
    private void capNhatHoaDonSauKhiThu(Invoice inv) {
        BigDecimal daThu = paymentRepo.tongDaThu(inv.getId(), PaymentStatus.SUCCEEDED);
        inv.setPaidAmount(daThu.setScale(2, RoundingMode.HALF_UP));

        if (inv.daThuDu()) {
            inv.setStatus(InvoiceStatus.PAID);

            // ĐIỂM NỐI: thu đủ tiền thì hợp đồng chạy, và việc kích hoạt sẽ tự
            // cấp buổi vào sổ cái. Cùng một giao dịch nên không thể lệch nhau.
            Registration r = inv.getRegistration();
            if (r.getStatus() == RegistrationStatus.PENDING_PAYMENT) {
                registrationService.activate(r.getId());
                log.info("Thu đủ hóa đơn {} → kích hoạt hợp đồng {}",
                        inv.getInvoiceNo(), r.getRegistrationCode());
            }
        } else {
            inv.setStatus(InvoiceStatus.PARTIALLY_PAID);
        }
    }

    // ------------------------------------------------------------ ca làm việc

    /**
     * Mở ca. Phòng gym chỉ có một quầy thu ngân nên cả phòng chỉ có tối đa MỘT ca
     * đang mở: lễ tân khác phải chờ ca hiện tại đóng mới mở được ca mới.
     */
    @Transactional
    public CashShiftResponse moCa(Long actorUserId) {
        Employee nv = nhanVienCuaTaiKhoan(actorUserId);

        shiftRepo.findFirstByStatusOrderByOpenedAtAsc(CashShiftStatus.OPEN).ifPresent(ca -> {
            if (ca.getEmployee().getId().equals(nv.getId())) {
                throw ApiException.conflict("SHIFT_ALREADY_OPEN",
                        "Bạn đang có ca mở từ " + ca.getOpenedAt() + ", phải đóng ca cũ trước");
            }
            throw ApiException.conflict("COUNTER_SHIFT_ALREADY_OPEN",
                    "Quầy thu ngân đang có ca mở của " + ca.getEmployee().getPerson().getFullName()
                            + " từ " + ca.getOpenedAt() + ", phải chờ ca đó đóng mới mở được ca mới");
        });

        CashShift ca = new CashShift();
        ca.setEmployee(nv);
        // Tiền đầu ca do HỆ THỐNG xác định, lễ tân không tự khai — nếu không thì khai
        // thấp số đầu ca là lấy được phần chênh mà ca vẫn "khớp sổ".
        ca.setOpeningBalance(tinhTienDauCa().soTien());
        ca.setStatus(CashShiftStatus.OPEN);

        ca = shiftRepo.save(ca);
        log.info("Mở ca #{} cho {} với {} đ đầu ca",
                ca.getId(), nv.getEmployeeCode(), ca.getOpeningBalance());
        return CashShiftResponse.from(ca);
    }

    /**
     * Đóng ca và đối soát số tiền thu được.
     *
     * <p>Hệ thống tính ra số tiền <b>phải có</b> = tiền đầu ca + tổng mọi khoản thu
     * trong ca, MỌI hình thức (tiền mặt, chuyển khoản, thẻ...). Lễ tân nhập tổng số
     * tiền <b>thực nhận được</b> (tiền mặt đếm được cộng các khoản chuyển khoản/thẻ đã
     * đối chiếu). Lệch nhau thì ca chuyển sang trạng thái cần giải trình — đây là
     * điểm kiểm soát thất thoát chính của quầy.
     *
     * <p>Các cột {@code expected_cash}/{@code counted_cash} giữ tên cũ nhưng nay là
     * tổng mọi hình thức thanh toán, không riêng tiền mặt.
     */
    @Transactional
    public CashShiftResponse dongCa(Long actorUserId, BigDecimal tienDemDuoc, String lyDoLech) {
        Employee nv = nhanVienCuaTaiKhoan(actorUserId);

        CashShift ca = shiftRepo.findByEmployeeIdAndStatus(nv.getId(), CashShiftStatus.OPEN)
                .orElseThrow(() -> ApiException.badRequest("NO_OPEN_SHIFT",
                        "Bạn không có ca nào đang mở"));

        if (tienDemDuoc == null || tienDemDuoc.compareTo(BigDecimal.ZERO) < 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Số tiền đếm được không hợp lệ");
        }

        BigDecimal thuTrongCa = paymentRepo.tongThuTrongCa(ca.getId(), PaymentStatus.SUCCEEDED);
        BigDecimal phaiCo = ca.getOpeningBalance().add(thuTrongCa).setScale(2, RoundingMode.HALF_UP);
        BigDecimal demDuoc = tienDemDuoc.setScale(2, RoundingMode.HALF_UP);

        ca.setExpectedCash(phaiCo);
        ca.setCountedCash(demDuoc);
        ca.setClosedAt(OffsetDateTime.now());

        boolean khop = demDuoc.compareTo(phaiCo) == 0;
        if (khop) {
            ca.setStatus(CashShiftStatus.CLOSED);
        } else {
            if (lyDoLech == null || lyDoLech.isBlank()) {
                throw ApiException.badRequest("REASON_REQUIRED",
                        "Tiền đếm được lệch " + demDuoc.subtract(phaiCo)
                                + " đ so với sổ, bắt buộc ghi lý do");
            }
            ca.setStatus(CashShiftStatus.DISCREPANCY);
            ca.setDifferenceReason(lyDoLech);
            log.warn("Ca #{} LỆCH TIỀN: sổ {} đ, đếm được {} đ, lý do: {}",
                    ca.getId(), phaiCo, demDuoc, lyDoLech);
        }

        // Cột difference do CSDL tự tính, chỉ có giá trị sau khi lệnh UPDATE
        // thực sự chạy. Không đẩy xuống thì phản hồi trả về chênh lệch rỗng.
        ca = shiftRepo.saveAndFlush(ca);

        log.info("Đóng ca #{}: thu trong ca {} đ, {}",
                ca.getId(), thuTrongCa, khop ? "khớp sổ" : "LỆCH");
        return CashShiftResponse.from(ca);
    }

    // ---------------------------------------------------------------- truy vấn

    @Transactional(readOnly = true)
    public List<InvoiceResponse> hoaDonCuaHoiVien(Long memberId) {
        return invoiceRepo.findByMemberIdAndDeletedAtIsNullOrderByIssuedAtDesc(memberId)
                .stream().map(InvoiceResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> congNo() {
        return invoiceRepo.findByStatusInAndDeletedAtIsNullOrderByDueDateAsc(
                        List.of(InvoiceStatus.UNPAID, InvoiceStatus.PARTIALLY_PAID))
                .stream().map(InvoiceResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public InvoiceResponse chiTietHoaDon(Long id) {
        return InvoiceResponse.from(invoiceRepo.findById(id)
                .filter(x -> x.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hóa đơn")));
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> khoanThuCuaHoaDon(Long invoiceId) {
        return paymentRepo.findByInvoiceIdOrderByIdAsc(invoiceId)
                .stream().map(PaymentResponse::from).toList();
    }

    /**
     * Ca đã đóng gần nhất của cả quầy — quầy dùng chung nên tổng thu thực nhận cuối ca
     * này chính là tiền đầu ca của ca kế tiếp, bất kể ai mở. Trả {@code null} nếu chưa
     * có ca nào từng đóng.
     */
    @Transactional(readOnly = true)
    public CashShiftResponse caDaDongGanNhat() {
        return shiftRepo.findFirstByClosedAtIsNotNullOrderByClosedAtDescIdDesc()
                .map(CashShiftResponse::from)
                .orElse(null);
    }

    /** Nguồn của số tiền đầu ca, để giao diện giải thích cho lễ tân biết số này từ đâu ra. */
    public enum NguonTienDauCa {
        /** Chưa có ca nào đóng: quầy bắt đầu từ 0. */
        CA_DAU_TIEN,
        /** Nối tiếp tổng thu thực nhận lúc đóng ca gần nhất, vì Kế toán chưa nhận số tiền đó. */
        NOI_TIEP_CA_TRUOC,
        /** Kế toán đã xác nhận nhận tiền của ca gần nhất, quầy bắt đầu lại từ 0. */
        KE_TOAN_DA_NHAN
    }

    public record TienDauCa(BigDecimal soTien, NguonTienDauCa nguon) {}

    /**
     * Tiền đầu ca của ca sắp mở: tổng thu (mọi hình thức) lễ tân ghi nhận lúc đóng ca
     * gần nhất, bất kể ai đóng, cho tới khi Kế toán nhận số tiền đó:
     * <ul>
     *   <li>chưa có ca nào đóng: 0;</li>
     *   <li>ca gần nhất đã được Kế toán xác nhận nhận tiền: 0 (đã bàn giao cho Kế toán);</li>
     *   <li>còn lại: số tổng thu thực nhận lúc đóng ca đó (chưa bàn giao nên vẫn tính
     *       tiếp, kể cả khi đã sang ngày mới — không có mốc thời gian nào tự đưa về 0).</li>
     * </ul>
     */
    @Transactional(readOnly = true)
    public TienDauCa tinhTienDauCa() {
        return shiftRepo.findFirstByClosedAtIsNotNullOrderByClosedAtDescIdDesc()
                .map(ca -> {
                    if (ca.getVerifiedAt() != null) {
                        return new TienDauCa(BigDecimal.ZERO.setScale(2), NguonTienDauCa.KE_TOAN_DA_NHAN);
                    }
                    return new TienDauCa(ca.getCountedCash().setScale(2, RoundingMode.HALF_UP),
                            NguonTienDauCa.NOI_TIEP_CA_TRUOC);
                })
                .orElseGet(() -> new TienDauCa(BigDecimal.ZERO.setScale(2), NguonTienDauCa.CA_DAU_TIEN));
    }

    /** Ca đang mở của người đang đăng nhập. Trả {@code null} nếu chưa mở ca nào. */
    @Transactional(readOnly = true)
    public CashShiftResponse caHienTai(Long actorUserId) {
        Employee nv = nhanVienCuaTaiKhoan(actorUserId);
        return shiftRepo.findByEmployeeIdAndStatus(nv.getId(), CashShiftStatus.OPEN)
                .map(ca -> {
                    BigDecimal thuTrongCa = paymentRepo.tongThuTrongCa(ca.getId(), PaymentStatus.SUCCEEDED);
                    BigDecimal expected = ca.getOpeningBalance().add(thuTrongCa).setScale(2, RoundingMode.HALF_UP);
                    return new CashShiftResponse(
                            ca.getId(),
                            ca.getEmployee().getId(),
                            ca.getEmployee().getPerson().getFullName(),
                            ca.getOpenedAt(),
                            ca.getClosedAt(),
                            ca.getOpeningBalance(),
                            expected,
                            ca.getCountedCash(),
                            ca.getDifference(),
                            ca.getDifferenceReason(),
                            ca.getStatus().name()
                    );
                }).orElse(null);
    }

    // ---------------------------------------------------------------- riêng tư

    private Employee nhanVienCuaTaiKhoan(Long userId) {
        User u = userRepo.findById(userId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản"));
        return employeeRepo.findByPersonIdAndDeletedAtIsNull(u.getPerson().getId())
                .orElseThrow(() -> ApiException.forbidden("NOT_AN_EMPLOYEE",
                        "Tài khoản này không phải nhân viên"));
    }

    private CashShift caDangMoCuaNhanVien(User actor) {
        Employee nv = employeeRepo.findByPersonIdAndDeletedAtIsNull(actor.getPerson().getId())
                .orElseThrow(() -> ApiException.forbidden("NOT_AN_EMPLOYEE",
                        "Chỉ nhân viên mới thu được tiền"));

        return shiftRepo.findByEmployeeIdAndStatus(nv.getId(), CashShiftStatus.OPEN)
                .orElseThrow(() -> ApiException.badRequest("NO_OPEN_SHIFT",
                        "Phải mở ca làm việc trước khi thu tiền, "
                                + "nếu không khoản thu sẽ nằm ngoài đối soát"));
    }
}
