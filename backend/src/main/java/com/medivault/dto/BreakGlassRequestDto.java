package com.medivault.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** BreakGlassRequestDto — used by an admin to initiate emergency access. */
@Data
public class BreakGlassRequestDto {

    /** ID of the patient whose records require emergency access */
    @NotNull(message = "Patient ID is required")
    private Long patientId;

    /** Clinical justification — mandatory for accountability */
    @NotBlank(message = "Reason is required")
    private String reason;
}
