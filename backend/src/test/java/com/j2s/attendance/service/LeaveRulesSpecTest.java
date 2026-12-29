package com.j2s.attendance.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.j2s.attendance.entity.CondolenceReason;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.entity.LeaveType;
import com.j2s.attendance.repository.HolidayRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 휴가 기준을 하네스 파일({@code scripts/leave-rules.json})에 고정하고 실제 동작과 대조한다.
 *
 * <p>규칙이 코드에서만 굴러다니면 조용히 바뀌므로, 기준은 저 파일 하나에만 적고 여기서 읽어 검증한다.
 * 코드를 고쳐 규칙이 달라지면 이 테스트가 깨지고, 규칙을 의도적으로 바꿀 때만 파일을 고치게 된다.
 * 파일을 고친 사실은 커밋 diff 에 그대로 남는다.
 *
 * <p>날짜 규칙만 다루므로 DB 는 타지 않는다. 시행일이 설정값과 맞는지는
 * {@code scripts/check.ps1} 의 "휴가 규칙 기준" 단계가 본다.
 */
class LeaveRulesSpecTest {

    /** 테스트는 backend/ 를 작업 디렉터리로 실행된다 */
    private static final Path SPEC_PATH = Path.of("..", "scripts", "leave-rules.json");

    private static JsonNode spec;

    private final BusinessDayCalendar calendar = new BusinessDayCalendar(
            mock(HolidayRepository.class), new WorkHourPolicy("09:00", "18:00", "19:00", "12:00", "13:00"));
    private final LeavePolicy policy = new LeavePolicy(calendar);

    @BeforeAll
    static void loadSpec() throws IOException {
        assertThat(SPEC_PATH)
                .as("휴가 기준 파일이 있어야 한다 — scripts/leave-rules.json")
                .exists();
        spec = new ObjectMapper().readTree(Files.readString(SPEC_PATH));
    }

    private static List<String> texts(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }

    private static Set<LocalDate> dates(JsonNode array) {
        Set<LocalDate> parsed = new HashSet<>();
        texts(array).forEach(text -> parsed.add(LocalDate.parse(text)));
        return parsed;
    }

    @Test
    void 휴가_종류는_기준_파일과_같다() {
        assertThat(Arrays.stream(LeaveType.values()).map(Enum::name))
                .as("휴가 종류를 늘리거나 줄이면 기준 파일도 함께 고쳐야 한다 (반차를 추가하려는 경우 포함)")
                .containsExactlyElementsOf(texts(spec.get("leaveTypes")));
    }

    @Test
    void 경조휴가_사유와_인정_일수는_기준_파일과_같다() {
        JsonNode expected = spec.get("condolenceReasons");

        assertThat(expected.size())
                .as("기준 파일의 경조 사유 수가 enum 과 같아야 한다")
                .isEqualTo(CondolenceReason.values().length);

        for (int index = 0; index < expected.size(); index++) {
            JsonNode entry = expected.get(index);
            CondolenceReason reason = CondolenceReason.valueOf(entry.get("code").asText());

            assertThat(reason.getDays())
                    .as("%s 의 인정 일수", reason.name())
                    .isEqualTo(entry.get("days").asInt());
            // 화면도 이 라벨을 기준 파일에서 읽으므로 enum 과 어긋나면 안 된다
            assertThat(reason.getLabel())
                    .as("%s 의 라벨", reason.name())
                    .isEqualTo(entry.get("label").asText());
        }
    }

    @Test
    void 사용기한은_기준_파일과_같다() {
        for (JsonNode sample : spec.get("expirySamples")) {
            LocalDate grantedOn = LocalDate.parse(sample.get("grantedOn").asText());

            assertThat(LeavePolicy.expiresOn(grantedOn))
                    .as("%s 부여분의 사용기한", grantedOn)
                    .isEqualTo(LocalDate.parse(sample.get("expiresOn").asText()));
        }
    }

    /** 기준 파일의 사례마다 월차·여름휴가 부여일을 대조한다 */
    @TestFactory
    List<DynamicTest> 부여일은_기준_파일의_사례와_같다() {
        List<DynamicTest> tests = new ArrayList<>();

        for (JsonNode testCase : spec.get("cases")) {
            tests.add(DynamicTest.dynamicTest(testCase.get("name").asText(), () -> {
                Worker worker = Worker.builder()
                        .id(1L)
                        .name("기준").employeeNo("S00001")
                        .joinedOn(LocalDate.parse(testCase.get("joinedOn").asText()))
                        .resignedOn(testCase.get("resignedOn").isNull()
                                ? null : LocalDate.parse(testCase.get("resignedOn").asText()))
                        .build();
                LocalDate asOf = LocalDate.parse(testCase.get("asOf").asText());
                Set<LocalDate> holidays = dates(testCase.get("holidays"));

                assertThat(policy.monthlyGrantCandidates(worker, asOf, holidays))
                        .extracting(LeavePolicy.MonthlyGrant::grantedOn)
                        .as("월차 부여일")
                        .containsExactlyElementsOf(texts(testCase.get("monthlyGrants")).stream().map(LocalDate::parse).toList());

                assertThat(policy.summerGrantDates(worker, asOf, holidays))
                        .as("여름휴가 부여일")
                        .containsExactlyElementsOf(texts(testCase.get("summerGrants")).stream().map(LocalDate::parse).toList());
            }));
        }
        assertThat(tests).as("기준 파일에 사례가 하나도 없다").isNotEmpty();
        return tests;
    }
}
