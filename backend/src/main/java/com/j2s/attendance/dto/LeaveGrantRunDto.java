package com.j2s.attendance.dto;

import java.time.LocalDate;

/** 부여·소멸 일괄 처리 결과. 이미 처리된 건은 세지 않으므로 다시 실행하면 전부 0 이 된다. */
public record LeaveGrantRunDto(
        LocalDate asOf,
        int monthlyGranted,
        int summerGranted,
        int expiredByYearEnd,
        int expiredByResignation
) {}
