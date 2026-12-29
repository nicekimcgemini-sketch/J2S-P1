package com.j2s.attendance.entity;

/** 프리랜서 휴가 종류. 모든 휴가는 1일 단위로만 사용한다(반차 없음). */
public enum LeaveType {
    MONTHLY,      // 월차 — 전월 만근 시 부여
    SUMMER,       // 여름휴가 — 분기 첫날 재직자에게 부여
    CONDOLENCE    // 경조휴가 — 부여 없이 사유별 한도 내에서 사용, 월차·여름휴가에서 차감하지 않음
}
