package com.medivault.dto;

import com.medivault.entity.MedicalRecord;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * ConsentRequest DTO — used by a patient to grant consent to a doctor.
 */
@Data
public class ConsentRequest {

    /** ID of the doctor to grant access to */
    @NotNull(message = "Doctor ID is required")
    private Long doctorId;

    /** Category of records the doctor can access */
    @NotNull(message = "Record category is required")
    private MedicalRecord.RecordCategory recordCategory;

    /** When the consent window starts (can be in the future) */
    @NotNull(message = "Valid from date is required")
    private LocalDateTime validFrom;

    /** When the consent window ends */
    @NotNull(message = "Valid until date is required")
    @Future(message = "Valid until must be a future date")
    private LocalDateTime validUntil;
}
