package com.j2s.attendance.service;

import com.j2s.attendance.dto.LeaveGrantRunDto;
import com.j2s.attendance.entity.*;
import com.j2s.attendance.repository.AbsenceRepository;
import com.j2s.attendance.repository.FreelancerRepository;
import com.j2s.attendance.repository.HolidayRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 요구사항의 테스트 케이스를 부여 엔진 수준에서 고정한다.
 * 결근·휴가 사용이 없는 상태가 기본이고, 필요한 테스트에서만 결근을 넣는다.
 */
@ExtendWith(MockitoExtension.class)
class LeaveGrantServiceTest {

    @Mock private FreelancerRepository freelancerRepository;
    @Mock private LeaveGrantRepository grantRepository;
    @Mock private AbsenceRepository absenceRepository;
    @Mock private HolidayRepository holidayRepository;

    private LeaveGrantService service;

    @BeforeEach
    void setUp() {
        service = newService("");

        lenient().when(holidayRepository.findAll()).thenReturn(List.of());
        lenient().when(absenceRepository.findByFreelancerIdOrderByAbsentOnDesc(any())).thenReturn(List.of());
        lenient().when(grantRepository.existsByFreelancerIdAndTypeAndGrantedOn(any(), any(), any())).thenReturn(false);
        lenient().when(grantRepository.findByStatusAndExpiresOnBefore(any(), any())).thenReturn(List.of());
        lenient().when(grantRepository.findByStatusAndFreelancer_ResignedOnBefore(any(), any())).thenReturn(List.of());
    }

    private LeaveGrantService newService(String effectiveFrom) {
        BusinessDayCalendar calendar = new BusinessDayCalendar(
                holidayRepository, new WorkHourPolicy("09:00", "18:00", "19:00", "12:00", "13:00"));
        return new LeaveGrantService(freelancerRepository, grantRepository, absenceRepository,
                calendar, new FreelanceLeavePolicy(calendar), effectiveFrom);
    }

    private Freelancer freelancer(long id, String joinedOn) {
        Freelancer freelancer = Freelancer.builder().id(id).name("홍길동").joinedOn(LocalDate.parse(joinedOn)).build();
        when(freelancerRepository.findAllByOrderByJoinedOnAscIdAsc()).thenReturn(List.of(freelancer));
        return freelancer;
    }

    private void absentOn(Freelancer freelancer, String date) {
        when(absenceRepository.findByFreelancerIdOrderByAbsentOnDesc(freelancer.getId())).thenReturn(
                List.of(Absence.builder().freelancer(freelancer).absentOn(LocalDate.parse(date)).build()));
    }

    /** 2028-01-01 부여만 남고 2027년 부여분은 이미 처리된 상태로 둔다 */
    private void onlyNewYearGrantsMissing() {
        when(grantRepository.existsByFreelancerIdAndTypeAndGrantedOn(any(), any(), any()))
                .thenAnswer(call -> !call.getArgument(2).equals(LocalDate.parse("2028-01-01")));
    }

    private List<LeaveGrant> savedGrants() {
        ArgumentCaptor<LeaveGrant> captor = ArgumentCaptor.forClass(LeaveGrant.class);
        verify(grantRepository, atLeastOnce()).save(captor.capture());
        return captor.getAllValues();
    }

    // --- 테스트 케이스 1 ---

    @Test
    void 케이스1_2027_03_10_입사자는_여름휴가_3일과_월차_8일을_받는다() {
        freelancer(1L, "2027-03-10");

        LeaveGrantRunDto result = service.run(LocalDate.parse("2027-12-31"));

        assertThat(result.summerGranted()).isEqualTo(3);
        assertThat(result.monthlyGranted()).isEqualTo(8);
        assertThat(savedGrants())
                .filteredOn(grant -> grant.getType() == LeaveType.MONTHLY)
                .extracting(LeaveGrant::getGrantedOn)
                .startsWith(LocalDate.parse("2027-05-01"))
                .endsWith(LocalDate.parse("2027-12-01"));
    }

    @Test
    void 부여된_휴가는_미사용_상태이고_사용기한은_그해_12월31일이다() {
        freelancer(1L, "2027-03-10");

        service.run(LocalDate.parse("2027-05-01"));

        assertThat(savedGrants()).allSatisfy(grant -> {
            assertThat(grant.getStatus()).isEqualTo(GrantStatus.AVAILABLE);
            assertThat(grant.getExpiresOn()).isEqualTo(LocalDate.parse("2027-12-31"));
        });
    }

    // --- 테스트 케이스 2 ---

    @Test
    void 케이스2_2027_04_01_입사자는_당일_여름휴가를_받고_월차는_5월1일에_처음_받는다() {
        freelancer(2L, "2027-04-01");

        LeaveGrantRunDto result = service.run(LocalDate.parse("2027-05-01"));

        assertThat(result.summerGranted()).isEqualTo(1);
        assertThat(result.monthlyGranted()).isEqualTo(1);
        assertThat(savedGrants()).extracting(LeaveGrant::getType, LeaveGrant::getGrantedOn)
                .containsExactlyInAnyOrder(
                        tuple(LeaveType.MONTHLY, LocalDate.parse("2027-05-01")),
                        tuple(LeaveType.SUMMER, LocalDate.parse("2027-04-01")));
    }

    // --- 테스트 케이스 3 ---

    @Test
    void 케이스3_6월에_결근하면_7월1일_월차는_안_나오고_여름휴가는_정상_부여된다() {
        Freelancer freelancer = freelancer(1L, "2027-03-10");
        absentOn(freelancer, "2027-06-15");

        LeaveGrantRunDto result = service.run(LocalDate.parse("2027-07-01"));

        assertThat(result.monthlyGranted()).isEqualTo(2);     // 5/1, 6/1 만 부여
        assertThat(result.summerGranted()).isEqualTo(2);      // 4/1, 7/1
        assertThat(savedGrants())
                .filteredOn(grant -> grant.getType() == LeaveType.MONTHLY)
                .extracting(LeaveGrant::getGrantedOn)
                .doesNotContain(LocalDate.parse("2027-07-01"));
    }

    // --- 테스트 케이스 4 ---

    @Test
    void 케이스4_6월에_휴가만_쓰고_결근이_없으면_7월1일_월차가_정상_발생한다() {
        freelancer(1L, "2027-03-10");   // 휴가 사용일은 결근으로 등록되지 않는다

        LeaveGrantRunDto result = service.run(LocalDate.parse("2027-07-01"));

        assertThat(result.monthlyGranted()).isEqualTo(3);     // 5/1, 6/1, 7/1
        assertThat(savedGrants())
                .filteredOn(grant -> grant.getType() == LeaveType.MONTHLY)
                .extracting(LeaveGrant::getGrantedOn)
                .contains(LocalDate.parse("2027-07-01"));
    }

    // --- 테스트 케이스 5 ---

    @Test
    void 케이스5_연말이_지나면_미사용분이_소멸하고_1월1일에_월차와_여름휴가가_새로_부여된다() {
        Freelancer freelancer = freelancer(1L, "2027-03-10");
        onlyNewYearGrantsMissing();
        LeaveGrant unused2027 = LeaveGrant.builder()
                .freelancer(freelancer).type(LeaveType.MONTHLY)
                .grantedOn(LocalDate.parse("2027-05-01")).expiresOn(LocalDate.parse("2027-12-31"))
                .status(GrantStatus.AVAILABLE).build();
        when(grantRepository.findByStatusAndExpiresOnBefore(GrantStatus.AVAILABLE, LocalDate.parse("2028-01-01")))
                .thenReturn(List.of(unused2027));

        LeaveGrantRunDto result = service.run(LocalDate.parse("2028-01-01"));

        assertThat(result.monthlyGranted()).isEqualTo(1);
        assertThat(result.summerGranted()).isEqualTo(1);
        assertThat(result.expiredByYearEnd()).isEqualTo(1);
        assertThat(unused2027.getStatus()).isEqualTo(GrantStatus.EXPIRED);
        assertThat(unused2027.getExpiryReason()).isEqualTo(ExpiryReason.YEAR_END);
        assertThat(savedGrants()).extracting(LeaveGrant::getType, LeaveGrant::getGrantedOn)
                .contains(
                        tuple(LeaveType.MONTHLY, LocalDate.parse("2028-01-01")),
                        tuple(LeaveType.SUMMER, LocalDate.parse("2028-01-01")));
    }

    @Test
    void _12월_만근분은_다음해_1월1일에_부여되고_사용기한도_다음해_12월31일이다() {
        freelancer(1L, "2027-03-10");
        onlyNewYearGrantsMissing();

        service.run(LocalDate.parse("2028-01-01"));

        assertThat(savedGrants())
                .filteredOn(grant -> grant.getType() == LeaveType.MONTHLY)
                .singleElement()
                .satisfies(grant -> {
                    assertThat(grant.getTargetMonth()).isEqualTo(LocalDate.parse("2027-12-01"));
                    assertThat(grant.getExpiresOn()).isEqualTo(LocalDate.parse("2028-12-31"));
                });
    }

    // --- 멱등성 ---

    @Test
    void 같은_날짜로_다시_실행해도_중복_부여하지_않는다() {
        freelancer(1L, "2027-03-10");
        when(grantRepository.existsByFreelancerIdAndTypeAndGrantedOn(any(), any(), any())).thenReturn(true);

        LeaveGrantRunDto result = service.run(LocalDate.parse("2027-12-31"));

        assertThat(result.monthlyGranted()).isZero();
        assertThat(result.summerGranted()).isZero();
        verify(grantRepository, never()).save(any());
    }

    // --- 퇴사 ---

    @Test
    void 퇴사일이_지나면_남은_휴가가_소멸한다() {
        Freelancer freelancer = freelancer(1L, "2027-03-10");
        freelancer.setResignedOn(LocalDate.parse("2027-08-31"));
        LeaveGrant remaining = LeaveGrant.builder()
                .freelancer(freelancer).type(LeaveType.SUMMER)
                .grantedOn(LocalDate.parse("2027-07-01")).expiresOn(LocalDate.parse("2027-12-31"))
                .status(GrantStatus.AVAILABLE).build();
        when(grantRepository.findByStatusAndFreelancer_ResignedOnBefore(GrantStatus.AVAILABLE, LocalDate.parse("2027-09-01")))
                .thenReturn(List.of(remaining));

        LeaveGrantRunDto result = service.run(LocalDate.parse("2027-09-01"));

        assertThat(result.expiredByResignation()).isEqualTo(1);
        assertThat(remaining.getStatus()).isEqualTo(GrantStatus.EXPIRED);
        assertThat(remaining.getExpiryReason()).isEqualTo(ExpiryReason.RESIGNED);
    }

    @Test
    void 퇴사일_당일까지는_소멸하지_않는다() {
        Freelancer freelancer = freelancer(1L, "2027-03-10");
        freelancer.setResignedOn(LocalDate.parse("2027-08-31"));

        LeaveGrantRunDto result = service.run(LocalDate.parse("2027-08-31"));

        assertThat(result.expiredByResignation()).isZero();
        verify(grantRepository).findByStatusAndFreelancer_ResignedOnBefore(
                eq(GrantStatus.AVAILABLE), eq(LocalDate.parse("2027-08-31")));
    }

    // --- 시행일 ---

    @Test
    void 시행일_이전_부여일은_건너뛴다() {
        freelancer(1L, "2027-03-10");

        LeaveGrantRunDto result = newService("2027-09-01").run(LocalDate.parse("2027-12-31"));

        assertThat(result.monthlyGranted()).isEqualTo(4);    // 9/1, 10/1, 11/1, 12/1
        assertThat(result.summerGranted()).isEqualTo(1);     // 10/1
    }
}
