package com.j2s.attendance.service;

import com.j2s.attendance.dto.CondolenceLeaveRequestDto;
import com.j2s.attendance.dto.LeaveBalanceDto;
import com.j2s.attendance.dto.LeaveUsageRequestDto;
import com.j2s.attendance.entity.CondolenceEvent;
import com.j2s.attendance.entity.CondolenceReason;
import com.j2s.attendance.entity.Freelancer;
import com.j2s.attendance.entity.GrantStatus;
import com.j2s.attendance.entity.LeaveGrant;
import com.j2s.attendance.entity.LeaveType;
import com.j2s.attendance.entity.LeaveUsage;
import com.j2s.attendance.repository.AbsenceRepository;
import com.j2s.attendance.repository.CondolenceEventRepository;
import com.j2s.attendance.repository.FreelancerRepository;
import com.j2s.attendance.repository.HolidayRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import com.j2s.attendance.repository.LeaveUsageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 휴가 사용·취소 규칙. 2027-06-15 화요일, 2027-06-19 토요일, 2027-06-21 월요일.
 */
@ExtendWith(MockitoExtension.class)
class FreelanceLeaveServiceTest {

    private static final LocalDate TUESDAY = LocalDate.parse("2027-06-15");

    @Mock private FreelancerRepository freelancerRepository;
    @Mock private LeaveGrantRepository grantRepository;
    @Mock private LeaveUsageRepository usageRepository;
    @Mock private AbsenceRepository absenceRepository;
    @Mock private CondolenceEventRepository condolenceEventRepository;
    @Mock private HolidayRepository holidayRepository;

    private FreelanceLeaveService service;
    private Freelancer freelancer;

    @BeforeEach
    void setUp() {
        BusinessDayCalendar calendar = new BusinessDayCalendar(
                holidayRepository, new WorkHourPolicy("09:00", "18:00", "19:00", "12:00", "13:00"));
        service = new FreelanceLeaveService(freelancerRepository, grantRepository, usageRepository,
                absenceRepository, condolenceEventRepository, calendar);

        freelancer = Freelancer.builder().id(1L).name("홍길동").joinedOn(LocalDate.parse("2027-03-10")).build();
        lenient().when(freelancerRepository.findById(1L)).thenReturn(Optional.of(freelancer));
        lenient().when(holidayRepository.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(List.of());
        lenient().when(usageRepository.existsByFreelancerIdAndUsedOn(any(), any())).thenReturn(false);
        lenient().when(absenceRepository.existsByFreelancerIdAndAbsentOn(any(), any())).thenReturn(false);
        lenient().when(usageRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        lenient().when(grantRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        lenient().when(condolenceEventRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private LeaveGrant grant(LeaveType type, String grantedOn, GrantStatus status) {
        return LeaveGrant.builder().id(10L).freelancer(freelancer).type(type)
                .grantedOn(LocalDate.parse(grantedOn))
                .expiresOn(FreelanceLeavePolicy.expiresOn(LocalDate.parse(grantedOn)))
                .status(status).build();
    }

    private void available(LeaveType type, LeaveGrant... grants) {
        when(grantRepository.findByFreelancerIdAndTypeAndStatusOrderByGrantedOnAscIdAsc(1L, type, GrantStatus.AVAILABLE))
                .thenReturn(List.of(grants));
    }

    // --- 월차·여름휴가 사용 ---

    @Test
    void 월차를_쓰면_가장_오래된_부여건이_사용으로_바뀐다() {
        LeaveGrant older = grant(LeaveType.MONTHLY, "2027-05-01", GrantStatus.AVAILABLE);
        LeaveGrant newer = grant(LeaveType.MONTHLY, "2027-06-01", GrantStatus.AVAILABLE);
        available(LeaveType.MONTHLY, older, newer);

        LeaveUsage usage = service.use(1L, new LeaveUsageRequestDto(LeaveType.MONTHLY, TUESDAY, "개인 사정"));

        assertThat(older.getStatus()).isEqualTo(GrantStatus.USED);
        assertThat(newer.getStatus()).isEqualTo(GrantStatus.AVAILABLE);
        assertThat(usage.getUsedOn()).isEqualTo(TUESDAY);
        assertThat(usage.getGrant()).isSameAs(older);
    }

    @Test
    void 잔여가_없으면_사용할_수_없다() {
        available(LeaveType.MONTHLY);
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(LeaveType.MONTHLY, TUESDAY, null);

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("잔여 일수가 없습니다");
        verify(usageRepository, never()).save(any());
    }

    @Test
    void 아직_발생하지_않은_휴가는_미리_쓸_수_없다() {
        available(LeaveType.MONTHLY, grant(LeaveType.MONTHLY, "2027-07-01", GrantStatus.AVAILABLE));
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(LeaveType.MONTHLY, TUESDAY, null);

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("아직 발생하지 않았거나");
    }

    @Test
    void 사용기한이_지난_휴가는_쓸_수_없다() {
        available(LeaveType.SUMMER, grant(LeaveType.SUMMER, "2027-07-01", GrantStatus.AVAILABLE));
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(
                LeaveType.SUMMER, LocalDate.parse("2028-01-03"), null);   // 2028-01-03 은 월요일

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("아직 발생하지 않았거나");
    }

    @Test
    void 주말에는_휴가를_쓸_수_없다() {
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(
                LeaveType.MONTHLY, LocalDate.parse("2027-06-19"), null);   // 토요일

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("주말·휴일에는 휴가를 사용할 수 없습니다");
    }

    @Test
    void 공휴일에는_휴가를_쓸_수_없다() {
        when(holidayRepository.findByDateBetweenOrderByDateAsc(TUESDAY, TUESDAY)).thenReturn(List.of(
                com.j2s.attendance.entity.Holiday.builder().date(TUESDAY).name("회사 휴무").build()));
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(LeaveType.MONTHLY, TUESDAY, null);

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("주말·휴일에는 휴가를 사용할 수 없습니다");
    }

    @Test
    void 같은_날짜에_휴가를_두_번_쓸_수_없다() {
        when(usageRepository.existsByFreelancerIdAndUsedOn(1L, TUESDAY)).thenReturn(true);
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(LeaveType.MONTHLY, TUESDAY, null);

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("같은 날짜에 이미 등록된 휴가가 있습니다");
    }

    @Test
    void 결근으로_등록된_날짜에는_휴가를_쓸_수_없다() {
        when(absenceRepository.existsByFreelancerIdAndAbsentOn(1L, TUESDAY)).thenReturn(true);
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(LeaveType.MONTHLY, TUESDAY, null);

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("결근을 먼저 취소해주세요");
    }

    @Test
    void 퇴사일_이후에는_휴가를_쓸_수_없다() {
        freelancer.setResignedOn(LocalDate.parse("2027-06-14"));
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(LeaveType.MONTHLY, TUESDAY, null);

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("재직 기간이 아닌 날짜입니다");
    }

    @Test
    void 경조휴가는_사용_API로는_등록할_수_없다() {
        LeaveUsageRequestDto request = new LeaveUsageRequestDto(LeaveType.CONDOLENCE, TUESDAY, null);

        assertThatThrownBy(() -> service.use(1L, request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("경조사 등록으로 신청해주세요");
    }

    // --- 취소 ---

    @Test
    void 사용을_취소하면_부여건이_미사용으로_돌아온다() {
        LeaveGrant used = grant(LeaveType.MONTHLY, "2027-05-01", GrantStatus.USED);
        LeaveUsage usage = LeaveUsage.builder().id(5L).freelancer(freelancer).type(LeaveType.MONTHLY)
                .usedOn(TUESDAY).grant(used).build();
        when(usageRepository.findByFreelancerIdAndUsedOn(1L, TUESDAY)).thenReturn(Optional.of(usage));

        service.cancel(1L, TUESDAY);

        assertThat(used.getStatus()).isEqualTo(GrantStatus.AVAILABLE);
        verify(usageRepository).delete(usage);
    }

    @Test
    void 등록되지_않은_날짜의_취소는_404() {
        when(usageRepository.findByFreelancerIdAndUsedOn(1L, TUESDAY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.cancel(1L, TUESDAY))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("등록되지 않은 휴가 사용일입니다");
    }

    @Test
    void 경조휴가를_모두_취소하면_경조사도_지운다() {
        CondolenceEvent event = CondolenceEvent.builder().id(7L).freelancer(freelancer)
                .reason(CondolenceReason.PARENT_DEATH).occurredOn(TUESDAY).build();
        LeaveUsage usage = LeaveUsage.builder().id(5L).freelancer(freelancer).type(LeaveType.CONDOLENCE)
                .usedOn(TUESDAY).condolenceEvent(event).build();
        when(usageRepository.findByFreelancerIdAndUsedOn(1L, TUESDAY)).thenReturn(Optional.of(usage));
        when(usageRepository.countByCondolenceEventId(7L)).thenReturn(0);

        service.cancel(1L, TUESDAY);

        verify(condolenceEventRepository).delete(event);
    }

    // --- 경조휴가 ---

    @Test
    void 경조휴가는_사유별_일수만큼_영업일로_배정되고_주말을_건너뛴다() {
        // 본인의 결혼 5일, 2027-06-18(금) 부터 → 금, 월, 화, 수, 목
        List<LeaveUsage> usages = service.useCondolence(1L, new CondolenceLeaveRequestDto(
                CondolenceReason.SELF_MARRIAGE, LocalDate.parse("2027-06-18"), LocalDate.parse("2027-06-18")));

        assertThat(usages).extracting(LeaveUsage::getUsedOn).containsExactly(
                LocalDate.parse("2027-06-18"), LocalDate.parse("2027-06-21"), LocalDate.parse("2027-06-22"),
                LocalDate.parse("2027-06-23"), LocalDate.parse("2027-06-24"));
        assertThat(usages).allSatisfy(usage -> assertThat(usage.getType()).isEqualTo(LeaveType.CONDOLENCE));
    }

    @Test
    void 경조휴가는_월차나_여름휴가를_깎지_않는다() {
        service.useCondolence(1L, new CondolenceLeaveRequestDto(
                CondolenceReason.GRANDPARENT_DEATH, TUESDAY, TUESDAY));

        verify(grantRepository, never()).save(any());
    }

    @Test
    void 부모_사망은_3일_조부모_사망은_1일로_배정된다() {
        assertThat(service.useCondolence(1L, new CondolenceLeaveRequestDto(
                CondolenceReason.PARENT_DEATH, TUESDAY, TUESDAY))).hasSize(3);
        assertThat(service.useCondolence(1L, new CondolenceLeaveRequestDto(
                CondolenceReason.SIBLING_DEATH, TUESDAY, TUESDAY))).hasSize(1);
    }

    @Test
    void 경조사에_인정_일수를_넘겨_하루를_더_붙일_수_없다() {
        CondolenceEvent event = CondolenceEvent.builder().id(7L).freelancer(freelancer)
                .reason(CondolenceReason.SIBLING_DEATH).occurredOn(TUESDAY).build();
        when(condolenceEventRepository.findById(7L)).thenReturn(Optional.of(event));
        when(usageRepository.countByCondolenceEventId(7L)).thenReturn(1);

        assertThatThrownBy(() -> service.addCondolenceDay(1L, 7L, LocalDate.parse("2027-06-21")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("1일까지 사용할 수 있습니다");
    }

    @Test
    void 경조사에_남은_일수가_있으면_하루를_더_붙인다() {
        CondolenceEvent event = CondolenceEvent.builder().id(7L).freelancer(freelancer)
                .reason(CondolenceReason.PARENT_DEATH).occurredOn(TUESDAY).build();
        when(condolenceEventRepository.findById(7L)).thenReturn(Optional.of(event));
        when(usageRepository.countByCondolenceEventId(7L)).thenReturn(2);

        LeaveUsage usage = service.addCondolenceDay(1L, 7L, LocalDate.parse("2027-06-21"));

        assertThat(usage.getType()).isEqualTo(LeaveType.CONDOLENCE);
        assertThat(usage.getCondolenceEvent()).isSameAs(event);
    }

    // --- 현황 ---

    @Test
    void 현황은_월차와_여름휴가의_발생_사용_소멸_잔여를_따로_센다() {
        LeaveGrant usedMonthly = grant(LeaveType.MONTHLY, "2027-05-01", GrantStatus.USED);
        LeaveGrant availableMonthly = grant(LeaveType.MONTHLY, "2027-06-01", GrantStatus.AVAILABLE);
        LeaveGrant expiredSummer = grant(LeaveType.SUMMER, "2027-04-01", GrantStatus.EXPIRED);
        LeaveGrant lastYear = grant(LeaveType.MONTHLY, "2026-05-01", GrantStatus.AVAILABLE);
        when(grantRepository.findByFreelancerIdOrderByGrantedOnAscIdAsc(1L))
                .thenReturn(List.of(lastYear, usedMonthly, availableMonthly, expiredSummer));
        when(usageRepository.findByFreelancerIdAndUsedOnBetween(1L, LocalDate.parse("2027-01-01"), LocalDate.parse("2027-12-31")))
                .thenReturn(List.of(LeaveUsage.builder().type(LeaveType.CONDOLENCE).usedOn(TUESDAY).build()));

        LeaveBalanceDto balance = service.balanceOf(1L, 2027);

        assertThat(balance.monthly()).isEqualTo(new LeaveBalanceDto.Balance(2, 1, 0, 1));
        assertThat(balance.summer()).isEqualTo(new LeaveBalanceDto.Balance(1, 0, 1, 0));
        assertThat(balance.condolenceUsed()).isEqualTo(1);
    }
}
