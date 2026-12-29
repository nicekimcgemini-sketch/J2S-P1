package com.j2s.attendance.service;

import com.j2s.attendance.entity.Freelancer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 프리랜서 월차·여름휴가 부여 규칙. 날짜 계산만 하고 DB에는 손대지 않는다.
 *
 * <ul>
 *   <li>월차 — 전월 만근 시 다음 달 1일에 1일. 만근은 그 달 영업일에 결근이 없는 것.
 *       월 중간 입사자는 입사한 달을 빼고 다음 달부터 만근을 본다. 12월 만근분은 다음 해 1월 1일에 부여된다.</li>
 *   <li>여름휴가 — 1/1·4/1·7/1·10/1 재직자에게 1일씩. 입사 후 처음 오는 분기 첫날부터.</li>
 *   <li>사용기한 — 둘 다 부여된 연도의 12월 31일. 퇴사일이 지나면 남은 건 소멸한다.</li>
 * </ul>
 *
 * <p>1일이 휴일이어서 그달 첫 영업일에 입사한 사람은 <b>1일 입사자로 본다</b>(운영 결정).
 * 그래서 입사한 달도 만근 대상이 되고, 그 분기 첫날의 여름휴가도 받는다.
 */
@Component
@RequiredArgsConstructor
public class FreelanceLeavePolicy {

    private static final List<Month> QUARTER_FIRST_MONTHS =
            List.of(Month.JANUARY, Month.APRIL, Month.JULY, Month.OCTOBER);

    private final BusinessDayCalendar calendar;

    /** 월차 1일이 만들어지는 자리 — 어느 달의 만근으로 어느 날 부여되는지 */
    public record MonthlyGrant(YearMonth targetMonth, LocalDate grantedOn) {}

    /** 사용기한: 부여된 연도의 12월 31일 */
    public static LocalDate expiresOn(LocalDate grantedOn) {
        return LocalDate.of(grantedOn.getYear(), 12, 31);
    }

    /**
     * 휴가 계산에 쓰는 입사일. 1일부터 입사일 전날까지가 모두 비영업일이면 그 달 1일로 당긴다.
     */
    public LocalDate effectiveJoinedOn(Freelancer freelancer, Set<LocalDate> holidays) {
        LocalDate joined = freelancer.getJoinedOn();
        LocalDate firstOfMonth = joined.withDayOfMonth(1);
        for (LocalDate d = firstOfMonth; d.isBefore(joined); d = d.plusDays(1)) {
            if (calendar.isBusinessDay(d, holidays)) {
                return joined;
            }
        }
        return firstOfMonth;
    }

    /**
     * targetMonth 가 만근인지. 그 달 영업일 중 결근이 하루라도 있으면 만근이 아니다.
     * 휴가(월차·여름휴가·경조휴가) 사용일은 결근으로 등록되지 않으므로 만근을 깨지 않는다.
     */
    public boolean isFullAttendance(Freelancer freelancer, YearMonth targetMonth,
                                    Set<LocalDate> absences, Set<LocalDate> holidays) {
        LocalDate effectiveJoined = effectiveJoinedOn(freelancer, holidays);
        YearMonth joinedMonth = YearMonth.from(effectiveJoined);

        if (targetMonth.isBefore(joinedMonth)) {
            return false;
        }
        // 월 중간 입사자의 입사월은 만근 대상이 아니다
        if (targetMonth.equals(joinedMonth) && effectiveJoined.getDayOfMonth() != 1) {
            return false;
        }
        return calendar.businessDaysOf(targetMonth, holidays).stream().noneMatch(absences::contains);
    }

    /**
     * asOf 까지 월차 부여를 따져야 할 (대상월, 부여일) 목록. 만근 여부는 보지 않는다.
     * 퇴사일이 지난 뒤의 부여일은 빼므로 퇴사월 만근분은 부여되지 않는다.
     */
    public List<MonthlyGrant> monthlyGrantCandidates(Freelancer freelancer, LocalDate asOf, Set<LocalDate> holidays) {
        LocalDate effectiveJoined = effectiveJoinedOn(freelancer, holidays);
        YearMonth firstTarget = YearMonth.from(effectiveJoined);
        if (effectiveJoined.getDayOfMonth() != 1) {
            firstTarget = firstTarget.plusMonths(1);
        }

        List<MonthlyGrant> candidates = new ArrayList<>();
        for (YearMonth target = firstTarget; ; target = target.plusMonths(1)) {
            LocalDate grantedOn = target.plusMonths(1).atDay(1);
            if (grantedOn.isAfter(asOf)) {
                break;
            }
            if (freelancer.getResignedOn() != null && grantedOn.isAfter(freelancer.getResignedOn())) {
                break;
            }
            candidates.add(new MonthlyGrant(target, grantedOn));
        }
        return candidates;
    }

    /** asOf 까지 여름휴가를 부여해야 할 분기 첫날 목록 */
    public List<LocalDate> summerGrantDates(Freelancer freelancer, LocalDate asOf, Set<LocalDate> holidays) {
        LocalDate effectiveJoined = effectiveJoinedOn(freelancer, holidays);
        List<LocalDate> dates = new ArrayList<>();

        for (int year = effectiveJoined.getYear(); year <= asOf.getYear(); year++) {
            for (Month month : QUARTER_FIRST_MONTHS) {
                LocalDate quarterStart = LocalDate.of(year, month, 1);
                if (quarterStart.isBefore(effectiveJoined) || quarterStart.isAfter(asOf)) {
                    continue;
                }
                if (freelancer.getResignedOn() != null && quarterStart.isAfter(freelancer.getResignedOn())) {
                    continue;
                }
                dates.add(quarterStart);
            }
        }
        return dates;
    }
}
