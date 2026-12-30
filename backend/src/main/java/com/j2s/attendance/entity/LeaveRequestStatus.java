package com.j2s.attendance.entity;

/** 직원이 현장 PC에서 낸 휴가 신청의 처리 상태 */
public enum LeaveRequestStatus {
    PENDING,    // 관리자 승인 대기 — 잔여일수는 아직 줄지 않는다
    APPROVED,   // 승인됨 — LeaveUsage 가 만들어졌다
    REJECTED,   // 반려
    CANCELED    // 승인 전에 본인이 취소
}
