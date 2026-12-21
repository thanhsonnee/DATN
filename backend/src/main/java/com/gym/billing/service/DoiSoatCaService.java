package com.gym.billing.service;

import com.gym.billing.api.dto.CaDoiSoatResponse;
import com.gym.billing.api.dto.CaDoiSoatResponse.MethodTotal;
import com.gym.billing.api.dto.CaDoiSoatResponse.PackageTotal;
import com.gym.billing.api.dto.CaDoiSoatResponse.Receipt;
import com.gym.billing.api.dto.PaymentLineResponse;
import com.gym.billing.domain.CashShift;
import com.gym.billing.domain.CashShiftReceipt;
import com.gym.billing.domain.Payment;
import com.gym.billing.domain.PaymentMethod;
import com.gym.billing.domain.PaymentStatus;
import com.gym.billing.repository.CashShiftReceiptRepository;
import com.gym.billing.repository.CashShiftRepository;
import com.gym.billing.repository.PaymentRepository;
import com.gym.common.exception.ApiException;
import com.gym.identity.domain.User;
import com.gym.identity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * E6: Kế toán đối soát tiền theo TỪNG CA của lễ tân.
 *
 * <p>Mỗi ca đã đóng cho Kế toán biết ca nào do lễ tân nào thu, thu bao nhiêu theo từng hình thức
 * (tiền mặt, chuyển khoản, thẻ...) và từng gói tập. Kế toán nhận tiền từ lễ tân rồi ghi nhận lại:
 * nhận ĐỦ thì chỉ cần bấm xác nhận; nhận THIẾU thì nhập số thực nhận, hệ thống tính ra còn thiếu
 * bao nhiêu và bắt buộc ghi lý do. Phần thiếu có thể nhận bổ sung ở lần sau; mọi lần nhận (kèm lý
 * do) được giữ lại để Admin xem. Có thể hủy lần xác nhận gần nhất khi bấm nhầm.
 *
 * <p>Mọi khoản thu (mọi hình thức) đều gắn đúng một ca qua
 * {@code payments.cash_shift_id} (xem {@link PaymentRepository#layKhoanThuCuaCa}).
 * Lễ tân lỡ đóng ca sớm thì cứ mở ca mới để thu tiếp: ca mới là một dòng
 * riêng, chưa xác nhận, không đụng tới ca cũ đã xác nhận.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DoiSoatCaService {

    private static final OffsetDateTime TU_MOI_THOI_DAI = OffsetDateTime.parse("1970-01-01T00:00:00Z");
    private static final OffsetDateTime DEN_MAI_MAI = OffsetDateTime.parse("2100-01-01T00:00:00Z");

    private final CashShiftRepository shiftRepo;
    private final CashShiftReceiptRepository receiptRepo;
    private final PaymentRepository paymentRepo;
    private final UserRepository userRepo;

    /**
     * Ca đã đóng, mới nhất trước. {@code ngayDong} null = mọi ngày; khác null = chỉ ca
     * có giờ đóng trong ngày lịch VN đó. {@code chiChuaNhanDu} = chỉ ca chưa xác nhận hoặc còn thiếu.
     */
    @Transactional(readOnly = true)
    public List<CaDoiSoatResponse> danhSachCa(LocalDate ngayDong, boolean chiChuaNhanDu) {
        OffsetDateTime tu = ngayDong == null ? TU_MOI_THOI_DAI : batDauNgay(ngayDong);
        OffsetDateTime den = ngayDong == null ? DEN_MAI_MAI : batDauNgay(ngayDong.plusDays(1));
        List<CashShift> cacCa = shiftRepo.locCaDaDong(tu, den, chiChuaNhanDu);

        Map<Long, List<CashShiftReceipt>> theoCa = cacCa.isEmpty() ? Map.of()
                : receiptRepo.findByCashShiftIdInOrderByIdAsc(cacCa.stream().map(CashShift::getId).toList())
                        .stream().collect(Collectors.groupingBy(r -> r.getCashShift().getId()));

        return cacCa.stream()
                .map(ca -> xayDung(ca, khoanThuCuaCa(ca), theoCa.getOrDefault(ca.getId(), List.of())))
                .toList();
    }

    /** Chi tiết từng khoản thu của một ca, để Kế toán đối chiếu trước khi xác nhận. */
    @Transactional(readOnly = true)
    public List<PaymentLineResponse> khoanThuCuaCa(Long shiftId) {
        return khoanThuCuaCa(layCaDaDong(shiftId)).stream().map(PaymentLineResponse::from).toList();
    }

    /**
     * Kế toán ghi nhận một lần nhận tiền của ca.
     *
     * @param soTienNhan số thực nhận lần này; null = nhận đủ phần còn lại
     * @param lyDo       bắt buộc khi nhận xong mà ca vẫn còn thiếu
     */
    @Transactional
    public CaDoiSoatResponse xacNhan(Long shiftId, Long actorUserId, BigDecimal soTienNhan, String lyDo) {
        CashShift ca = layCaDaDongVaKhoa(shiftId);
        User actor = userRepo.findById(actorUserId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy tài khoản"));

        List<Payment> khoanThu = khoanThuCuaCa(ca);
        List<CashShiftReceipt> daNhan = receiptRepo.findByCashShiftIdOrderByIdAsc(ca.getId());
        BigDecimal tong = tongThu(khoanThu);
        BigDecimal conPhaiNhan = tong.subtract(tongDaNhan(daNhan));

        if (!daNhan.isEmpty() && conPhaiNhan.signum() == 0) {
            throw ApiException.conflict("SHIFT_ALREADY_CONFIRMED", "Ca này đã nhận đủ tiền rồi");
        }

        BigDecimal nhan = soTienNhan == null ? conPhaiNhan : soTienNhan.setScale(2, RoundingMode.HALF_UP);
        if (nhan.signum() < 0) {
            throw ApiException.badRequest("INVALID_AMOUNT", "Số tiền nhận không hợp lệ");
        }
        if (nhan.compareTo(conPhaiNhan) > 0) {
            throw ApiException.badRequest("OVER_RECEIVED",
                    "Số tiền nhận vượt quá số còn phải nhận (" + conPhaiNhan.toPlainString() + " đ)");
        }
        if (nhan.signum() == 0 && conPhaiNhan.signum() > 0) {
            throw ApiException.badRequest("INVALID_AMOUNT",
                    "Số tiền nhận phải lớn hơn 0. Chưa nhận được đồng nào thì chưa cần xác nhận");
        }

        BigDecimal conThieu = conPhaiNhan.subtract(nhan);
        String lyDoGon = lyDo == null ? null : lyDo.trim();
        if (lyDoGon != null && lyDoGon.length() > 255) {
            throw ApiException.badRequest("REASON_TOO_LONG", "Lý do tối đa 255 ký tự");
        }
        if (conThieu.signum() > 0 && (lyDoGon == null || lyDoGon.isEmpty())) {
            throw ApiException.badRequest("REASON_REQUIRED",
                    "Nhận thiếu " + conThieu.toPlainString() + " đ, bắt buộc ghi lý do");
        }

        CashShiftReceipt r = new CashShiftReceipt();
        r.setCashShift(ca);
        r.setAmount(nhan);
        r.setOutstandingAfter(conThieu);
        r.setReason(lyDoGon == null || lyDoGon.isEmpty() ? null : lyDoGon);
        r.setReceivedBy(actor);
        r.setReceivedAt(OffsetDateTime.now());
        receiptRepo.save(r);
        daNhan = new java.util.ArrayList<>(daNhan);
        daNhan.add(r);

        ca.setVerifiedBy(actor);
        ca.setVerifiedAt(r.getReceivedAt());
        ca = shiftRepo.saveAndFlush(ca);

        log.info("{} nhận {} đ của ca #{} ({}){}", actor.getUsername(), nhan, ca.getId(),
                ca.getEmployee().getEmployeeCode(),
                conThieu.signum() > 0 ? ", CÒN THIẾU " + conThieu + " đ: " + lyDoGon : ", đã nhận đủ");
        return xayDung(ca, khoanThu, daNhan);
    }

    /** Hủy lần nhận tiền gần nhất (bấm nhầm, hoặc nhập sai số). */
    @Transactional
    public CaDoiSoatResponse huyXacNhan(Long shiftId, Long actorUserId) {
        CashShift ca = layCaDaDongVaKhoa(shiftId);
        List<CashShiftReceipt> daNhan = new java.util.ArrayList<>(
                receiptRepo.findByCashShiftIdOrderByIdAsc(ca.getId()));
        if (daNhan.isEmpty()) {
            throw ApiException.conflict("SHIFT_NOT_CONFIRMED", "Ca này chưa được xác nhận");
        }

        CashShiftReceipt huy = daNhan.remove(daNhan.size() - 1);
        receiptRepo.delete(huy);

        // verified_by/at luôn trỏ tới lần nhận mới nhất còn lại; hết lần nào thì ca về "chưa xác nhận"
        if (daNhan.isEmpty()) {
            ca.setVerifiedBy(null);
            ca.setVerifiedAt(null);
        } else {
            CashShiftReceipt truoc = daNhan.get(daNhan.size() - 1);
            ca.setVerifiedBy(truoc.getReceivedBy());
            ca.setVerifiedAt(truoc.getReceivedAt());
        }
        ca = shiftRepo.saveAndFlush(ca);

        log.info("Tài khoản #{} hủy lần nhận {} đ của ca #{} của {}",
                actorUserId, huy.getAmount(), ca.getId(), ca.getEmployee().getEmployeeCode());
        return xayDung(ca, khoanThuCuaCa(ca), daNhan);
    }

    // ---------------------------------------------------------------- riêng tư

    /** Chỉ ca ĐÃ ĐÓNG mới đối soát được — ca đang mở thì lễ tân còn có thể thu thêm. */
    private CashShift layCaDaDong(Long shiftId) {
        CashShift ca = shiftRepo.findById(shiftId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ca làm việc"));
        if (ca.getClosedAt() == null) {
            throw ApiException.badRequest("SHIFT_NOT_CLOSED",
                    "Ca chưa đóng, chưa đối soát được. Chờ lễ tân đóng ca");
        }
        return ca;
    }

    /** Như {@link #layCaDaDong} nhưng khóa dòng ca, dùng khi sửa số tiền đã nhận. */
    private CashShift layCaDaDongVaKhoa(Long shiftId) {
        CashShift ca = shiftRepo.khoaCa(shiftId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy ca làm việc"));
        if (ca.getClosedAt() == null) {
            throw ApiException.badRequest("SHIFT_NOT_CLOSED",
                    "Ca chưa đóng, chưa đối soát được. Chờ lễ tân đóng ca");
        }
        return ca;
    }

    private static BigDecimal tongThu(List<Payment> khoanThu) {
        return khoanThu.stream().map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal tongDaNhan(List<CashShiftReceipt> daNhan) {
        return daNhan.stream().map(CashShiftReceipt::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Payment> khoanThuCuaCa(CashShift ca) {
        return paymentRepo.layKhoanThuCuaCa(ca.getId(), PaymentStatus.SUCCEEDED);
    }

    private CaDoiSoatResponse xayDung(CashShift ca, List<Payment> khoanThu, List<CashShiftReceipt> daNhan) {
        Map<PaymentMethod, BigDecimal> tien = new EnumMap<>(PaymentMethod.class);
        Map<PaymentMethod, Integer> soKhoan = new EnumMap<>(PaymentMethod.class);
        Map<String, BigDecimal> tienTheoGoi = new LinkedHashMap<>();
        Map<String, Integer> soKhoanTheoGoi = new LinkedHashMap<>();
        for (Payment p : khoanThu) {
            tien.merge(p.getMethod(), p.getAmount(), BigDecimal::add);
            soKhoan.merge(p.getMethod(), 1, Integer::sum);
            String goi = p.getInvoice().getRegistration().getMembership().getName();
            tienTheoGoi.merge(goi, p.getAmount(), BigDecimal::add);
            soKhoanTheoGoi.merge(goi, 1, Integer::sum);
        }
        List<MethodTotal> theoHinhThuc = tien.entrySet().stream()
                .map(e -> new MethodTotal(e.getKey().name(), e.getValue(), soKhoan.get(e.getKey())))
                .toList();
        List<PackageTotal> theoGoi = tienTheoGoi.entrySet().stream()
                .map(e -> new PackageTotal(e.getKey(), e.getValue(), soKhoanTheoGoi.get(e.getKey())))
                .toList();

        BigDecimal tong = tongThu(khoanThu);
        BigDecimal daNhanTong = tongDaNhan(daNhan);
        BigDecimal conPhaiNhan = tong.subtract(daNhanTong);
        String trangThai = daNhan.isEmpty() ? "UNCONFIRMED" : (conPhaiNhan.signum() > 0 ? "SHORT" : "FULL");
        boolean nhanDu = "FULL".equals(trangThai);
        CashShiftReceipt lanCuoi = daNhan.isEmpty() ? null : daNhan.get(daNhan.size() - 1);

        List<Receipt> cacLanNhan = daNhan.stream()
                .map(r -> new Receipt(r.getId(), r.getAmount(), r.getOutstandingAfter(), r.getReason(),
                        r.getReceivedBy().getPerson().getFullName(), r.getReceivedAt()))
                .toList();

        var nv = ca.getEmployee();
        return new CaDoiSoatResponse(
                ca.getId(), nv.getId(), nv.getEmployeeCode(), nv.getPerson().getFullName(),
                ca.getOpenedAt(), ca.getClosedAt(), ca.getStatus().name(),
                ca.getOpeningBalance(), ca.getExpectedCash(), ca.getCountedCash(),
                ca.getDifference(), ca.getDifferenceReason(),
                tong, khoanThu.size(), theoHinhThuc, theoGoi,
                daNhanTong, conPhaiNhan, trangThai,
                nhanDu,
                nhanDu ? lanCuoi.getReceivedAt() : null,
                nhanDu ? lanCuoi.getReceivedBy().getPerson().getFullName() : null,
                cacLanNhan);
    }

    /** 00:00 giờ Việt Nam (UTC+7) của một ngày — biên để lọc theo ngày lịch VN, không phải UTC. */
    private OffsetDateTime batDauNgay(LocalDate ngay) {
        return ngay.atStartOfDay().atOffset(ZoneOffset.ofHours(7));
    }
}
