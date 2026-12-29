package com.j2s.attendance.entity;

/** 휴가가 소멸한 이유. */
public enum ExpiryReason {
    YEAR_END,   // 부여된 연도의 12월 31일이 지남
    RESIGNED    // 퇴사일이 지남
}
