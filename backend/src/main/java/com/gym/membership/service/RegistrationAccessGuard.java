package com.gym.membership.service;

import com.gym.common.exception.ApiException;
import com.gym.identity.domain.User;
import com.gym.identity.domain.UserRole;
import com.gym.identity.repository.UserRepository;
import com.gym.membership.domain.Registration;
import com.gym.membership.repository.RegistrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chặn hội viên này đụng vào hợp đồng của hội viên khác.
 *
 * <p>ID hợp đồng là số tự tăng (1, 2, 3...) nên chỉ cần "đã đăng nhập" là chưa đủ —
 * hội viên A đổi số trong đường dẫn là xem/đặt lịch/xin bảo lưu được trên hợp đồng của B.
 *
 * <p>Quy tắc: tài khoản {@code MEMBER} chỉ được truy cập hợp đồng của CHÍNH MÌNH.
 * Các vai trò nhân sự không bị chặn ở đây — quyền theo vai trò của từng endpoint
 * vẫn do {@code @PreAuthorize} quyết định.
 */
@Component
@RequiredArgsConstructor
public class RegistrationAccessGuard {

    private final UserRepository userRepo;
    private final RegistrationRepository registrationRepo;

    /** Dùng khi controller chỉ có ID hợp đồng. Không tìm thấy hợp đồng -> 404. */
    @Transactional(readOnly = true)
    public Registration kiemTra(Long registrationId, Long userId) {
        Registration r = registrationRepo.findById(registrationId)
                .filter(x -> x.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy hợp đồng"));
        kiemTra(r, userId);
        return r;
    }

    /** Dùng khi service đã nạp sẵn hợp đồng. Không phải chủ hợp đồng (hội viên) -> 403. */
    @Transactional(readOnly = true)
    public void kiemTra(Registration r, Long userId) {
        User user = userRepo.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("USER_NOT_FOUND", "Tài khoản không tồn tại"));

        if (user.getPrimaryRole() != UserRole.MEMBER) {
            return;
        }

        Long chuHopDongPersonId = r.getMember().getPerson().getId();
        if (!chuHopDongPersonId.equals(user.getPerson().getId())) {
            throw ApiException.forbidden("NOT_YOUR_REGISTRATION",
                    "Bạn không có quyền truy cập hợp đồng này");
        }
    }
}
