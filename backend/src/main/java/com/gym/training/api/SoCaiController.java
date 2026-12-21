package com.gym.training.api;

import com.gym.membership.service.RegistrationAccessGuard;
import com.gym.training.api.dto.SoCaiResponse;
import com.gym.training.service.SessionCreditLedgerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Sổ cái buổi tập",
     description = "Số buổi còn lại và toàn bộ lịch sử biến động")
@RestController
@RequestMapping("/api/v1/registrations/{registrationId}/credit-ledger")
@RequiredArgsConstructor
public class SoCaiController {

    private final SessionCreditLedgerService soCai;
    private final RegistrationAccessGuard accessGuard;

    @Operation(summary = "Xem sổ cái buổi tập",
            description = "Trả về số dư hiện tại kèm TOÀN BỘ lịch sử, để hội viên không chỉ "
                        + "biết còn mấy buổi mà còn giải thích được vì sao còn ngần ấy.")
    @GetMapping
    public SoCaiResponse xemSoCai(@PathVariable Long registrationId,
                                  @AuthenticationPrincipal Long userId) {
        // Hội viên chỉ xem được sổ cái của hợp đồng của chính mình
        accessGuard.kiemTra(registrationId, userId);
        return SoCaiResponse.of(
                registrationId,
                soCai.soDuHienTai(registrationId),
                soCai.batBienConDung(registrationId),
                soCai.lichSu(registrationId));
    }
}
