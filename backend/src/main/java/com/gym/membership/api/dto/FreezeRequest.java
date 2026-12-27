package com.gym.membership.api.dto;

import jakarta.validation.constraints.*;

import java.time.LocalDate;

/** Yêu cầu bảo lưu gói tập. Mỗi hợp đồng chỉ được bảo lưu một lần. */
public record FreezeRequest(

        @NotNull(message = "Vui lòng chọn ngày bắt đầu bảo lưu")
        @FutureOrPresent(message = "Ngày bắt đầu bảo lưu không được ở quá khứ")
        LocalDate fromDate,

        @NotNull(message = "Vui lòng chọn ngày kết thúc bảo lưu")
        @FutureOrPresent(message = "Ngày kết thúc bảo lưu không được ở quá khứ")
        LocalDate toDate,

        @NotBlank(message = "Vui lòng nhập lý do bảo lưu")
        @Size(max = 255)
        String reason,

        @Pattern(regexp = "PERSONAL|MEDICAL|TRAVEL|OTHER", message = "Loại lý do không hợp lệ")
        String reasonType
) {}
