package com.j2s.attendance.entity;

/** 경조휴가 사유와 인정 일수(영업일 기준). */
public enum CondolenceReason {

    SELF_MARRIAGE(5, "본인의 결혼"),
    SPOUSE_DEATH(5, "배우자의 사망"),
    CHILD_DEATH(5, "자녀의 사망"),
    PARENT_DEATH(3, "본인 및 배우자의 부모 사망"),
    GRANDPARENT_DEATH(1, "본인 및 배우자의 조부모·외조부모 사망"),
    SIBLING_DEATH(1, "본인 및 배우자의 형제·자매 사망");

    private final int days;
    private final String label;

    CondolenceReason(int days, String label) {
        this.days = days;
        this.label = label;
    }

    public int getDays() {
        return days;
    }

    public String getLabel() {
        return label;
    }
}
