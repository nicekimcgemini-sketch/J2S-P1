package com.j2s.attendance.entity;

/** 부여된 휴가 1일의 상태. 잔여일수는 AVAILABLE 건수와 같다. */
public enum GrantStatus {
    AVAILABLE,  // 미사용
    USED,       // 사용됨 (LeaveUsage 와 1:1 연결)
    EXPIRED     // 소멸 (사용기한 경과 또는 퇴사)
}
