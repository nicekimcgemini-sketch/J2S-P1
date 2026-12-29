package com.j2s.attendance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record AbsenceRequestDto(
        @NotNull(message = "결근일을 입력해주세요.")
        LocalDate absentOn,

        @Size(max = 200, message = "메모는 200자 이하로 입력해주세요.")
        String note
) {}
