package com.gym.training.api.dto;

import jakarta.validation.constraints.*;

import java.time.OffsetDateTime;

/** Yêu cầu đặt lịch tập với huấn luyện viên. */
public record DatLichRequest(

        @NotNull(message = "Vui lòng chọn hợp đồng")
        Long registrationId,

        @NotNull(message = "Vui lòng chọn huấn luyện viên")
        Long trainerId,

        @NotNull(message = "Vui lòng chọn giờ bắt đầu")
        @Future(message = "Giờ tập phải ở tương lai")
        OffsetDateTime scheduledStart,

        @NotNull(message = "Vui lòng chọn giờ kết thúc")
        OffsetDateTime scheduledEnd,

        @Size(max = 120)
        String roomName
) {}
