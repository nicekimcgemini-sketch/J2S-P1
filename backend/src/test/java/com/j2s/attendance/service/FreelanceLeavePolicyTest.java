package com.j2s.attendance.service;

import com.j2s.attendance.entity.Freelancer;
import com.j2s.attendance.repository.HolidayRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 월차·여름휴가 부여 날짜 규칙을 고정한다. 휴일 집합을 인자로 받는 메서드만 쓰므로 DB 는 타지 않는다.
 *
 * <p>2027-01-01 금, 01-02 토, 01-03 일, 01-04 월 / 2027-03-10 수 / 2027-04-01 목.
 */
class FreelanceLeavePolicyTest {

    private static final Set<LocalDate> NO_HOLIDAYS = Set.of();
    private static final Set<LocalDate> NO_ABSENCE = Set.of();

    private final BusinessDayCalendar calendar = new BusinessDayCalendar(
            mock(HolidayRepository.class), new WorkHourPolicy("09:00", "18:00", "19:00", "12:00", "13:00"));
    private final FreelanceLeavePolicy policy = new FreelanceLeavePolicy(calendar);

    private static Freelancer joined(String joinedOn) {
        return Freelancer.builder().id(1L).name("홍길동").joinedOn(LocalDate.parse(joinedOn)).build();
    }

    private static Freelancer joinedAndResigned(String joinedOn, String resignedOn) {
        Freelancer freelancer = joined(joinedOn);
        freelancer.setResignedOn(LocalDate.parse(resignedOn));
        return freelancer;
    }

    private List<LocalDate> monthlyGrantDates(Freelancer freelancer, String asOf) {
        return policy.monthlyGrantCandidates(freelancer, LocalDate.parse(asOf), NO_HOLIDAYS).stream()
                .map(FreelanceLeavePolicy.MonthlyGrant::grantedOn)
                .toList();
    }

    // --- 테스트 케이스 1: 2027-03-10 입사 ---

    @Test
    void 월중간_입사자는_여름휴가를_입사후_처음_오는_분기_첫날부터_받는다() {
        assertThat(policy.summerGrantDates(joined("2027-03-10"), LocalDate.parse("2027-12-31"), NO_HOLIDAYS))
                .containsExactly(LocalDate.parse("2027-04-01"), LocalDate.parse("2027-07-01"), LocalDate.parse("2027-10-01"));
    }

    @Test
    void 월중간_입사자의_월차는_입사한_달을_빼고_다음달_만근분부터_부여된다() {
        assertThat(monthlyGrantDates(joined("2027-03-10"), "2027-12-01"))
                .hasSize(8)
                .startsWith(LocalDate.parse("2027-05-01"))
                .endsWith(LocalDate.parse("2027-12-01"));
    }

    @Test
    void 월중간_입사자의_첫_월차_대상월은_입사_다음달이다() {
        assertThat(policy.monthlyGrantCandidates(joined("2027-03-10"), LocalDate.parse("2027-05-01"), NO_HOLIDAYS))
                .containsExactly(new FreelanceLeavePolicy.MonthlyGrant(YearMonth.of(2027, 4), LocalDate.parse("2027-05-01")));
    }

    // --- 테스트 케이스 2: 2027-04-01 입사 ---

    @Test
    void 분기_첫날_입사자는_여름휴가를_입사_당일_받는다() {
        assertThat(policy.summerGrantDates(joined("2027-04-01"), LocalDate.parse("2027-04-01"), NO_HOLIDAYS))
                .containsExactly(LocalDate.parse("2027-04-01"));
    }

    @Test
    void _1일_입사자는_입사한_달도_만근_대상이라_다음달_1일에_첫_월차를_받는다() {
        assertThat(monthlyGrantDates(joined("2027-04-01"), "2027-05-01"))
                .containsExactly(LocalDate.parse("2027-05-01"));
    }

    // --- 테스트 케이스 3·4: 만근 판정 ---

    @Test
    void 결근이_있는_달은_만근이_아니다() {
        Freelancer freelancer = joined("2027-03-10");
        Set<LocalDate> absences = Set.of(LocalDate.parse("2027-06-15"));

        assertThat(policy.isFullAttendance(freelancer, YearMonth.of(2027, 6), absences, NO_HOLIDAYS)).isFalse();
    }

    @Test
    void 영업일이_아닌_날의_결근은_만근을_깨지_않는다() {
        Freelancer freelancer = joined("2027-03-10");
        Set<LocalDate> absences = Set.of(LocalDate.parse("2027-06-19"));   // 토요일

        assertThat(policy.isFullAttendance(freelancer, YearMonth.of(2027, 6), absences, NO_HOLIDAYS)).isTrue();
    }

    @Test
    void 휴가를_쓴_달도_결근이_없으면_만근이다() {
        // 휴가 사용일은 결근으로 등록되지 않으므로 결근 집합이 비어 있다
        assertThat(policy.isFullAttendance(joined("2027-03-10"), YearMonth.of(2027, 6), NO_ABSENCE, NO_HOLIDAYS)).isTrue();
    }

    @Test
    void 입사월은_월중간_입사면_만근으로_보지_않는다() {
        assertThat(policy.isFullAttendance(joined("2027-03-10"), YearMonth.of(2027, 3), NO_ABSENCE, NO_HOLIDAYS)).isFalse();
    }

    @Test
    void 입사_이전_달은_만근으로_보지_않는다() {
        assertThat(policy.isFullAttendance(joined("2027-03-10"), YearMonth.of(2027, 2), NO_ABSENCE, NO_HOLIDAYS)).isFalse();
    }

    // --- 1일이 휴일이라 첫 영업일에 입사한 경우 ---

    @Test
    void _1일이_휴일이면_그달_첫_영업일_입사자를_1일_입사자로_본다() {
        Set<LocalDate> holidays = Set.of(LocalDate.parse("2027-01-01"));   // 금요일 신정, 1/2 토 1/3 일

        assertThat(policy.effectiveJoinedOn(joined("2027-01-04"), holidays))
                .isEqualTo(LocalDate.parse("2027-01-01"));
    }

    @Test
    void _1일_입사자로_보면_그_분기_첫날_여름휴가와_입사월_만근이_인정된다() {
        Set<LocalDate> holidays = Set.of(LocalDate.parse("2027-01-01"));
        Freelancer freelancer = joined("2027-01-04");

        assertThat(policy.summerGrantDates(freelancer, LocalDate.parse("2027-01-04"), holidays))
                .containsExactly(LocalDate.parse("2027-01-01"));
        assertThat(policy.isFullAttendance(freelancer, YearMonth.of(2027, 1), NO_ABSENCE, holidays)).isTrue();
    }

    @Test
    void 앞에_영업일이_있으면_1일_입사자로_보지_않는다() {
        assertThat(policy.effectiveJoinedOn(joined("2027-03-10"), NO_HOLIDAYS))
                .isEqualTo(LocalDate.parse("2027-03-10"));
    }

    // --- 퇴사 ---

    @Test
    void 퇴사일이_지난_부여일은_후보에서_빠진다() {
        Freelancer freelancer = joinedAndResigned("2027-03-10", "2027-08-31");

        assertThat(monthlyGrantDates(freelancer, "2027-12-01"))
                .containsExactly(LocalDate.parse("2027-05-01"), LocalDate.parse("2027-06-01"),
                        LocalDate.parse("2027-07-01"), LocalDate.parse("2027-08-01"));
        assertThat(policy.summerGrantDates(freelancer, LocalDate.parse("2027-12-31"), NO_HOLIDAYS))
                .containsExactly(LocalDate.parse("2027-04-01"), LocalDate.parse("2027-07-01"));
    }

    // --- 사용기한 ---

    @Test
    void 사용기한은_부여된_연도의_12월31일이다() {
        assertThat(FreelanceLeavePolicy.expiresOn(LocalDate.parse("2027-05-01")))
                .isEqualTo(LocalDate.parse("2027-12-31"));
        assertThat(FreelanceLeavePolicy.expiresOn(LocalDate.parse("2028-01-01")))
                .isEqualTo(LocalDate.parse("2028-12-31"));
    }
}
