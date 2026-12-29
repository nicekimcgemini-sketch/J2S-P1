package com.j2s.attendance.dto;

import com.j2s.attendance.entity.CondolenceReason;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * 경조휴가 등록. 사유별 인정 일수만큼 startOn 부터 영업일을 이어서 배정한다.
 * (주말·공휴일은 일수에 넣지 않는다)
 */
public record CondolenceLeaveRequestDto(
        @NotNull(message = "경조사 사유를 선택해주세요.")
        CondolenceReason reason,

        @NotNull(message = "사유 발생일을 입력해주세요.")
        LocalDate occurredOn,

        @NotNull(message = "사용 시작일을 입력해주세요.")
        LocalDate startOn
) {}
