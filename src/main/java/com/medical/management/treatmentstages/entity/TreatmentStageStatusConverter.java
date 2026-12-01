package com.medical.management.treatmentstages.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Locale;

@Converter
public class TreatmentStageStatusConverter implements AttributeConverter<TreatmentStageStatus, String> {

    @Override
    public String convertToDatabaseColumn(TreatmentStageStatus attribute) {
        return attribute != null ? attribute.name() : TreatmentStageStatus.PENDING.name();
    }

    @Override
    public TreatmentStageStatus convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return TreatmentStageStatus.PENDING;
        }

        String normalized = dbData.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "pending", "chưa thực hiện", "chờ thực hiện", "chưa hoàn thành" -> TreatmentStageStatus.PENDING;
            case "in_progress", "in progress", "đang thực hiện", "đang điều trị" -> TreatmentStageStatus.IN_PROGRESS;
            case "completed", "hoàn thành", "đã hoàn thành", "đã xong" -> TreatmentStageStatus.COMPLETED;
            case "cancelled", "canceled", "đã hủy", "hủy" -> TreatmentStageStatus.CANCELLED;
            default -> {
                try {
                    yield TreatmentStageStatus.valueOf(dbData.trim().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    yield TreatmentStageStatus.PENDING;
                }
            }
        };
    }
}
