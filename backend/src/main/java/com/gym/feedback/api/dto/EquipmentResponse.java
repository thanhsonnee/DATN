package com.gym.feedback.api.dto;

import com.gym.feedback.domain.Equipment;

public record EquipmentResponse(
        Long id,
        String name,
        String roomName,
        int quantity,
        String status,
        String note
) {
    public static EquipmentResponse from(Equipment e) {
        return new EquipmentResponse(e.getId(), e.getName(), e.getRoomName(),
                e.getQuantity(), e.getStatus().name(), e.getNote());
    }
}
