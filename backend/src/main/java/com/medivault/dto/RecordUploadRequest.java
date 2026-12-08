package com.medivault.dto;

import com.medivault.entity.MedicalRecord;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * RecordUploadRequest DTO — used when a patient uploads a new medical record.
 * The actual file is handled as a MultipartFile in the controller separately.
 */
@Data
public class RecordUploadRequest {

    @NotBlank(message = "Record title is required")
    private String title;

    /** Plain-text content of the record (notes, observations, lab values) */
    private String content;

    @NotNull(message = "Record category is required")
    private MedicalRecord.RecordCategory category;
}
