package com.j2s.attendance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.j2s.attendance.entity.GrantStatus;
import com.j2s.attendance.entity.LeaveGrant;
import com.j2s.attendance.entity.LeaveType;
import com.j2s.attendance.entity.Worker;
import com.j2s.attendance.repository.HolidayRepository;
import com.j2s.attendance.repository.LeaveGrantRepository;
import com.j2s.attendance.repository.LeaveKioskSessionRepository;
import com.j2s.attendance.repository.LeavePinRepository;
import com.j2s.attendance.repository.LeaveRequestRepository;
import com.j2s.attendance.repository.LeaveUsageRepository;
import com.j2s.attendance.repository.WorkerRepository;
import com.j2s.attendance.service.IpWhitelistService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 현장 PC 휴가 등록 전체 흐름을 DB(H2)까지 거쳐 확인한다.
 * PIN 실패 횟수 저장·승인 실패 시 롤백처럼 트랜잭션에 달린 동작은 목킹 테스트로 드러나지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@WithMockUser(roles = "ADMIN")
class LeaveKioskFlowTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String NEW_PIN = "194852";

    @Autowired private MockMvc mockMvc;
    @Autowired private WorkerRepository workers;
    @Autowired private LeaveGrantRepository grants;
    @Autowired private LeaveUsageRepository usages;
    @Autowired private LeaveRequestRepository requests;
    @Autowired private LeavePinRepository pins;
    @Autowired private LeaveKioskSessionRepository sessions;
    @Autowired private HolidayRepository holidays;
    @MockBean private IpWhitelistService ipWhitelistService;

    private Worker worker;
    private LocalDate leaveDay;

    @BeforeEach
    void setUp() {
        when(ipWhitelistService.isAllowed(anyString())).thenReturn(false);   // 휴가 등록은 IP 와 무관하게 동작해야 한다
        holidays.deleteAll();   // 실행 날짜에 따라 결과가 달라지지 않게 한다
        leaveDay = LocalDate.now();
        while (leaveDay.getDayOfWeek() == DayOfWeek.SATURDAY || leaveDay.getDayOfWeek() == DayOfWeek.SUNDAY) {
            leaveDay = leaveDay.plusDays(1);
        }
        worker = workers.save(Worker.builder().name("홍길동").employeeNo("S12345")
                .joinedOn(LocalDate.of(2025, 1, 2)).build());
        grants.save(LeaveGrant.builder().worker(worker).type(LeaveType.MONTHLY).grantedOn(leaveDay)
                .expiresOn(leaveDay).status(GrantStatus.AVAILABLE).build());
    }

    @AfterEach
    void tearDown() {
        requests.deleteAll();
        usages.deleteAll();
        grants.deleteAll();
        pins.deleteAll();
        sessions.deleteAll();
        workers.deleteAll();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        if (token != null) request.header("X-Leave-Token", token);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(request);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return JSON.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String issuePin() throws Exception {
        return json(send(post("/api/admin/leaves/members/" + worker.getId() + "/pin"), null, null)
                .andExpect(status().isOk())).get("pin").asText();
    }

    private ResultActions login(String pin) throws Exception {
        return send(post("/api/kiosk/leaves/login"), null, "{\"employeeNo\":\"S12345\",\"pin\":\"" + pin + "\"}");
    }

    /** 임시 PIN 발급 → 로그인 → 새 PIN 설정까지 마친 토큰 */
    private String readyToken() throws Exception {
        String token = json(login(issuePin()).andExpect(status().isOk())).get("token").asText();
        send(post("/api/kiosk/leaves/pin"), token, "{\"newPin\":\"" + NEW_PIN + "\"}").andExpect(status().isNoContent());
        return token;
    }

    private String apply() {
        return "{\"type\":\"MONTHLY\",\"startOn\":\"" + leaveDay + "\"}";
    }

    @Test
    void 임시_PIN을_바꿔야_휴가_화면을_쓸_수_있다() throws Exception {
        String temporary = issuePin();
        JsonNode session = json(login(temporary).andExpect(status().isOk()));
        assertThat(session.get("mustChangePin").asBoolean()).isTrue();
        String token = session.get("token").asText();

        send(get("/api/kiosk/leaves/me"), token, null).andExpect(status().isForbidden());
        send(post("/api/kiosk/leaves/pin"), token, "{\"newPin\":\"123456\"}").andExpect(status().isBadRequest());
        send(post("/api/kiosk/leaves/pin"), token, "{\"newPin\":\"" + NEW_PIN + "\"}").andExpect(status().isNoContent());

        send(get("/api/kiosk/leaves/me"), token, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.balance.name").value("홍길동"));
        login(temporary).andExpect(status().isUnauthorized());
        login(NEW_PIN).andExpect(status().isOk()).andExpect(jsonPath("$.mustChangePin").value(false));
    }

    @Test
    void PIN을_5회_틀리면_맞는_PIN도_잠기고_관리자가_재발급하면_풀린다() throws Exception {
        readyToken();
        for (int i = 0; i < 4; i++) {
            login("000000").andExpect(status().isUnauthorized());
        }
        login("000000").andExpect(status().isTooManyRequests());
        login(NEW_PIN).andExpect(status().isTooManyRequests());

        login(issuePin()).andExpect(status().isOk());
    }

    @Test
    void 잠금이_풀린_뒤에도_계속_틀리면_더_오래_잠긴다() throws Exception {
        readyToken();
        for (int i = 0; i < 5; i++) login("000000");
        pins.findAll().forEach(p -> { p.setLockedUntil(LocalDateTime.now().minusSeconds(1)); pins.save(p); });
        for (int i = 0; i < 5; i++) login("000000");

        assertThat(pins.findAll().get(0).getLockedUntil()).isAfter(LocalDateTime.now().plusMinutes(18));
    }

    @Test
    void 신청은_대기로_남고_승인해야_차감된다() throws Exception {
        String token = readyToken();
        long id = json(send(post("/api/kiosk/leaves/requests"), token, apply()).andExpect(status().isCreated()))
                .get("id").asLong();
        send(get("/api/kiosk/leaves/me"), token, null)
                .andExpect(jsonPath("$.requests[0].status").value("PENDING"))
                .andExpect(jsonPath("$.usages").isEmpty());
        assertThat(usages.count()).isZero();

        send(get("/api/admin/leaves/requests"), null, null)
                .andExpect(jsonPath("$[0].workerName").value("홍길동"));
        send(post("/api/admin/leaves/requests/" + id + "/approve"), null, null).andExpect(status().isOk());

        assertThat(usages.count()).isEqualTo(1);
        assertThat(grants.findAll().get(0).getStatus()).isEqualTo(GrantStatus.USED);
        send(get("/api/kiosk/leaves/me"), token, null)
                .andExpect(jsonPath("$.requests").isEmpty())
                .andExpect(jsonPath("$.usages[0].usedOn").value(leaveDay.toString()));
        send(delete("/api/kiosk/leaves/requests/" + id), token, null).andExpect(status().isConflict());
    }

    @Test
    void 승인할_때_잔여가_없으면_신청은_대기로_남는다() throws Exception {
        String token = readyToken();
        long id = json(send(post("/api/kiosk/leaves/requests"), token, apply())).get("id").asLong();
        LeaveGrant grant = grants.findAll().get(0);
        grant.setStatus(GrantStatus.EXPIRED);
        grants.save(grant);

        send(post("/api/admin/leaves/requests/" + id + "/approve"), null, null).andExpect(status().isBadRequest());

        send(get("/api/kiosk/leaves/me"), token, null).andExpect(jsonPath("$.requests[0].status").value("PENDING"));
    }

    @Test
    void 반려_사유가_본인에게_보인다() throws Exception {
        String token = readyToken();
        long id = json(send(post("/api/kiosk/leaves/requests"), token, apply())).get("id").asLong();

        send(post("/api/admin/leaves/requests/" + id + "/reject"), null, "{\"reason\":\"인원 부족\"}")
                .andExpect(status().isOk());

        send(get("/api/kiosk/leaves/me"), token, null)
                .andExpect(jsonPath("$.requests[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.requests[0].rejectReason").value("인원 부족"));
    }

    @Test
    void 토큰이_없거나_만료됐거나_로그아웃했으면_401() throws Exception {
        send(get("/api/kiosk/leaves/me"), null, null).andExpect(status().isUnauthorized());

        String token = readyToken();
        sessions.findAll().forEach(s -> { s.setExpiresAt(LocalDateTime.now().minusSeconds(1)); sessions.save(s); });
        send(get("/api/kiosk/leaves/me"), token, null).andExpect(status().isUnauthorized());

        String second = json(login(NEW_PIN)).get("token").asText();
        send(post("/api/kiosk/leaves/logout"), second, null).andExpect(status().isNoContent());
        send(get("/api/kiosk/leaves/me"), second, null).andExpect(status().isUnauthorized());
    }
}
