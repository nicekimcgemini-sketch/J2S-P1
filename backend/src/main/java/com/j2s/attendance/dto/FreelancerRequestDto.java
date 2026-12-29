package com.j2s.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record FreelancerRequestDto(
        @NotBlank(message = "이름을 입력해주세요.")
        @Size(max = 50, message = "이름은 50자 이하로 입력해주세요.")
        String name,

        @NotNull(message = "입사일을 입력해주세요.")
        LocalDate joinedOn,

        /** 재직 중이면 비워 둔다 */
        LocalDate resignedOn
) {}
