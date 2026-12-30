package com.j2s.attendance.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * 「관공서의 공휴일에 관한 규정」에 따른 연도별 공휴일·대체공휴일 계산 (2026년 노동절·제헌절 추가 개정 기준).
 * 선거일과 임시공휴일은 미리 계산할 수 없어 포함하지 않는다 — 관리자가 공휴일 관리 화면에서 직접 등록한다.
 */
public final class KoreanHolidayCalendar {

    /** 음력 명절의 양력 날짜 {설날, 부처님오신날, 추석} (MMDD). 첫 행이 FIRST_YEAR */
    private static final int[][] LUNAR = {
            {217, 524, 925}, {207, 513, 915}, {127, 502, 1003}, {213, 520, 922}, {203, 509, 912},   // 2026~2030
            {123, 528, 1001}, {211, 516, 919}, {131, 506, 908}, {219, 525, 927}, {208, 515, 916},   // 2031~2035
            {128, 503, 1004}, {215, 522, 924}, {204, 511, 913}, {124, 430, 1002}, {212, 518, 921},  // 2036~2040
            {201, 507, 910}, {122, 526, 928}, {210, 516, 917}, {130, 505, 1005}, {217, 524, 925},   // 2041~2045
            {206, 513, 915}, {126, 502, 1004}, {214, 520, 922}, {202, 509, 911}, {123, 528, 930},   // 2046~2050
    };

    public static final int FIRST_YEAR = 2026;
    public static final int LAST_YEAR = FIRST_YEAR + LUNAR.length - 1;

    /** 대체공휴일이 생기는 조건 */
    private enum Substitute {
        NONE,       // 신정·현충일
        SUNDAY,     // 설날·추석 연휴: 일요일 또는 다른 공휴일과 겹칠 때
        WEEKEND     // 그 외: 토·일요일 또는 다른 공휴일과 겹칠 때
    }

    /** @param substituteAfter 대체공휴일은 이 날 다음의 첫 번째 비공휴일 (명절은 연휴 마지막 날) */
    private record Entry(String name, String substituteName, Substitute rule, LocalDate substituteAfter) {
    }

    private KoreanHolidayCalendar() {
    }

    /** 날짜순 공휴일 → 이름 */
    public static SortedMap<LocalDate, String> of(int year) {
        if (year < FIRST_YEAR || year > LAST_YEAR) {
            throw new IllegalArgumentException("음력 명절 날짜가 없는 연도입니다: " + year
                    + " (지원 범위 " + FIRST_YEAR + "~" + LAST_YEAR + ")");
        }
        TreeMap<LocalDate, List<Entry>> days = new TreeMap<>();
        int[] lunar = LUNAR[year - FIRST_YEAR];

        addDay(days, date(year, 101), "신정", Substitute.NONE);
        addFeast(days, date(year, lunar[0]), "설날");
        addDay(days, date(year, 301), "삼일절", Substitute.WEEKEND);
        addDay(days, date(year, 501), "노동절", Substitute.WEEKEND);
        addDay(days, date(year, 505), "어린이날", Substitute.WEEKEND);
        addDay(days, date(year, lunar[1]), "부처님오신날", Substitute.WEEKEND);
        addDay(days, date(year, 606), "현충일", Substitute.NONE);
        addDay(days, date(year, 717), "제헌절", Substitute.WEEKEND);
        addDay(days, date(year, 815), "광복절", Substitute.WEEKEND);
        addFeast(days, date(year, lunar[2]), "추석");
        addDay(days, date(year, 1003), "개천절", Substitute.WEEKEND);
        addDay(days, date(year, 1009), "한글날", Substitute.WEEKEND);
        addDay(days, date(year, 1225), "성탄절", Substitute.WEEKEND);

        TreeMap<LocalDate, String> result = new TreeMap<>();
        days.forEach((day, entries) -> result.put(day, join(entries.stream().map(Entry::name).toList())));
        days.forEach((day, entries) -> {
            if (needsSubstitute(day, entries)) {
                LocalDate substitute = entries.stream().map(Entry::substituteAfter).max(LocalDate::compareTo)
                        .orElseThrow().plusDays(1);
                while (isWeekend(substitute) || result.containsKey(substitute)) {
                    substitute = substitute.plusDays(1);
                }
                result.put(substitute, "대체공휴일(" + join(entries.stream().map(Entry::substituteName).toList()) + ")");
            }
        });
        return result;
    }

    private static boolean needsSubstitute(LocalDate day, List<Entry> entries) {
        boolean overlapsHoliday = entries.size() > 1;
        return entries.stream().anyMatch(e -> switch (e.rule()) {
            case NONE -> false;
            case SUNDAY -> overlapsHoliday || day.getDayOfWeek() == DayOfWeek.SUNDAY;
            case WEEKEND -> overlapsHoliday || isWeekend(day);
        });
    }

    private static void addDay(Map<LocalDate, List<Entry>> days, LocalDate day, String name, Substitute rule) {
        days.computeIfAbsent(day, d -> new ArrayList<>()).add(new Entry(name, name, rule, day));
    }

    /** 명절은 전날·당일·다음날 3일 */
    private static void addFeast(Map<LocalDate, List<Entry>> days, LocalDate feast, String name) {
        LocalDate last = feast.plusDays(1);
        for (LocalDate day = feast.minusDays(1); !day.isAfter(last); day = day.plusDays(1)) {
            String label = day.equals(feast) ? name : name + " 연휴";
            days.computeIfAbsent(day, d -> new ArrayList<>()).add(new Entry(label, name, Substitute.SUNDAY, last));
        }
    }

    private static LocalDate date(int year, int monthDay) {
        return LocalDate.of(year, monthDay / 100, monthDay % 100);
    }

    private static boolean isWeekend(LocalDate day) {
        return day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private static String join(List<String> names) {
        return String.join("·", names);
    }
}
