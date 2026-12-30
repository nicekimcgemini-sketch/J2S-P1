package com.j2s.attendance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record LeaveKioskLoginRequestDto(
        @NotNull(message = "사번을 입력해주세요.")
        @Pattern(regexp = "^S\\d{5}$", message = "사번은 S와 숫자 5자리입니다. (예: S12345)")
        String employeeNo,

        @NotNull(message = "PIN을 입력해주세요.")
        @Pattern(regexp = "^\\d{6}$", message = "PIN은 숫자 6자리입니다.")
        String pin
) {}
