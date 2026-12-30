package com.j2s.attendance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record LeavePinChangeRequestDto(
        @NotNull(message = "새 PIN을 입력해주세요.")
        @Pattern(regexp = "^\\d{6}$", message = "PIN은 숫자 6자리입니다.")
        String newPin
) {}
