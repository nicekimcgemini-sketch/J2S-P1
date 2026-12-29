package com.j2s.attendance.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * 작업자의 휴가 프로필 설정. 이름·사번은 기기 등록 때 만들어진 작업자 정보를 그대로 쓰므로 받지 않는다.
 */
public record LeaveProfileRequestDto(
        @NotNull(message = "입사일을 입력해주세요.")
        LocalDate joinedOn,

        /** 재직 중이면 비워 둔다 */
        LocalDate resignedOn
) {}
