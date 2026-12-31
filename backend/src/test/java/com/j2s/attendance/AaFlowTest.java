package com.j2s.attendance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.j2s.attendance.entity.*;
import com.j2s.attendance.repository.*;
import com.j2s.attendance.service.IpWhitelistService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.DayOfWeek;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 파트장의 AA 지정·승인 권한 할당과 AA 로그인·권한 제한을 실제 세션(DB)까지 거쳐 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AaFlowTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PASSWORD = "maple-tree-42";

    @Autowired private MockMvc mockMvc;
    @Autowired private WorkerRepository workers;
    @Autowired private AaAccountRepository accounts;
    @Autowired private LeaveApproverRepository approvers;
    @Autowired private LeaveRequestRepository requests;
    @Autowired private LeaveUsageRepository usages;
    @Autowired private LeaveGrantRepository grants;
    @Autowired private HolidayRepository holidays;
    @MockBean private IpWhitelistService ipWhitelistService;

    private Worker aa;
    private Worker mine;
    private Worker others;
    private LocalDate leaveDay;
    private Cookie leader;

    @BeforeEach
    void setUp() throws Exception {
        holidays.deleteAll();
        leaveDay = LocalDate.now();
        while (leaveDay.getDayOfWeek() == DayOfWeek.SATURDAY || leaveDay.getDayOfWeek() == DayOfWeek.SUNDAY) {
            leaveDay = leaveDay.plusDays(1);
        }
        aa = worker("S11111", "에이에이");
        mine = worker("S22222", "담당직원");
        others = worker("S33333", "다른직원");
        leader = login("admin", "admin1234");
    }

    @AfterEach
    void tearDown() {
        requests.deleteAll();
        usages.deleteAll();
        grants.deleteAll();
        approvers.deleteAll();
        accounts.deleteAll();
        workers.deleteAll();
    }

    private Worker worker(String employeeNo, String name) {
        Worker worker = workers.save(Worker.builder().name(name).employeeNo(employeeNo)
                .joinedOn(LocalDate.of(2025, 1, 2)).build());
        grants.save(LeaveGrant.builder().worker(worker).type(LeaveType.MONTHLY).grantedOn(leaveDay)
                .expiresOn(leaveDay).status(GrantStatus.AVAILABLE).build());
        return worker;
    }

    private long request(Worker worker) {
        return requests.save(LeaveRequest.builder().worker(worker).type(LeaveType.MONTHLY).startOn(leaveDay)
                .endOn(leaveDay).days(1).status(LeaveRequestStatus.PENDING).build()).getId();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Cookie session, String body) throws Exception {
        if (session != null) request.cookie(session);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mockMvc.perform(request);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return JSON.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private ResultActions tryLogin(String username, String password) throws Exception {
        return send(post("/api/admin/login"), null,
                "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
    }

    private Cookie login(String username, String password) throws Exception {
        return tryLogin(username, password).andExpect(status().isOk()).andReturn().getResponse().getCookie("__session");
    }

    private String designate(Worker worker) throws Exception {
        return json(send(post("/api/admin/aa/" + worker.getId()), leader, null).andExpect(status().isCreated()))
                .get("password").asText();
    }

    private void assign(Worker... aps) throws Exception {
        String ids = String.join(",", java.util.Arrays.stream(aps).map(w -> w.getId().toString()).toList());
        send(put("/api/admin/aa/" + aa.getId() + "/approvals"), leader, "{\"workerIds\":[" + ids + "]}")
                .andExpect(status().isNoContent());
    }

    private void changePassword(Cookie session, String from, String to) throws Exception {
        send(post("/api/admin/password"), session,
                "{\"currentPassword\":\"" + from + "\",\"newPassword\":\"" + to + "\"}").andExpect(status().isNoContent());
    }

    /** AA 지정 → 첫 로그인 → 비밀번호 변경까지 마친 세션 */
    private Cookie readyAa() throws Exception {
        String temporary = designate(aa);
        Cookie session = login("S11111", temporary);
        changePassword(session, temporary, PASSWORD);
        return session;
    }

    @Test
    void 임시_비밀번호로는_비밀번호_변경만_할_수_있다() throws Exception {
        String temporary = designate(aa);
        Cookie session = login("s11111", temporary);

        send(get("/api/admin/me"), session, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("AA"))
                .andExpect(jsonPath("$.displayName").value("에이에이"))
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        send(get("/api/admin/devices"), session, null).andExpect(status().isForbidden());
        send(post("/api/admin/password"), session,
                "{\"currentPassword\":\"" + temporary + "\",\"newPassword\":\"short1\"}").andExpect(status().isBadRequest());

        changePassword(session, temporary, PASSWORD);

        send(get("/api/admin/devices"), session, null).andExpect(status().isOk());
        tryLogin("S11111", temporary).andExpect(status().isUnauthorized());
    }

    @Test
    void AA는_권한_관리를_쓸_수_없고_나머지_관리자_기능은_쓴다() throws Exception {
        Cookie session = readyAa();

        send(get("/api/admin/aa"), session, null).andExpect(status().isForbidden());
        send(post("/api/admin/aa/" + mine.getId()), session, null).andExpect(status().isForbidden());
        send(put("/api/admin/aa/" + aa.getId() + "/approvals"), session, "{\"workerIds\":[" + mine.getId() + "]}")
                .andExpect(status().isForbidden());
        send(delete("/api/admin/aa/" + aa.getId()), session, null).andExpect(status().isForbidden());

        send(get("/api/admin/attendance/logs"), session, null).andExpect(status().isOk());
        send(get("/api/admin/leaves/balances"), session, null).andExpect(status().isOk());
        assertThat(approvers.count()).isZero();
    }

    @Test
    void AA는_맡은_AP의_신청만_보고_승인한다() throws Exception {
        long mineId = request(mine);
        long othersId = request(others);
        Cookie session = readyAa();
        send(get("/api/admin/leaves/requests"), session, null).andExpect(jsonPath("$.length()").value(0));
        send(post("/api/admin/leaves/requests/" + mineId + "/approve"), session, null).andExpect(status().isForbidden());

        assign(mine);

        send(get("/api/admin/leaves/requests"), session, null)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].employeeNo").value("S22222"));
        send(post("/api/admin/leaves/requests/" + othersId + "/approve"), session, null).andExpect(status().isForbidden());
        send(post("/api/admin/leaves/requests/" + othersId + "/reject"), session, "{\"reason\":\"x\"}")
                .andExpect(status().isForbidden());
        send(post("/api/admin/leaves/requests/" + mineId + "/approve"), session, null).andExpect(status().isOk());

        assertThat(requests.findById(mineId).orElseThrow().getDecidedBy()).isEqualTo("S11111");
        assertThat(requests.findById(othersId).orElseThrow().getStatus()).isEqualTo(LeaveRequestStatus.PENDING);
        send(get("/api/admin/leaves/requests"), leader, null).andExpect(jsonPath("$.length()").value(1));
        send(post("/api/admin/leaves/requests/" + othersId + "/approve"), leader, null).andExpect(status().isOk());
    }

    @Test
    void 승인을_거치지_않는_직접_등록과_취소도_맡은_AP만_된다() throws Exception {
        Cookie session = readyAa();
        assign(mine);
        String body = "{\"type\":\"MONTHLY\",\"usedOn\":\"" + leaveDay + "\"}";
        String condolence = "{\"reason\":\"PARENT_DEATH\",\"occurredOn\":\"" + leaveDay + "\",\"startOn\":\"" + leaveDay + "\"}";

        for (Worker target : new Worker[]{others, aa}) {
            String base = "/api/admin/leaves/members/" + target.getId();
            send(post(base + "/usages"), session, body).andExpect(status().isForbidden());
            send(delete(base + "/usages").param("date", leaveDay.toString()), session, null).andExpect(status().isForbidden());
            send(post(base + "/condolence-events"), session, condolence).andExpect(status().isForbidden());
            send(post(base + "/condolence-events/1/days").param("date", leaveDay.toString()), session, null)
                    .andExpect(status().isForbidden());
            send(delete(base + "/leave-data"), session, null).andExpect(status().isForbidden());
        }
        send(post("/api/admin/leaves/members/" + mine.getId() + "/usages"), session, body).andExpect(status().isCreated());
        assertThat(usages.count()).isEqualTo(1);
    }

    @Test
    void 해제하면_로그인된_AA도_바로_끊기고_다시_로그인할_수_없다() throws Exception {
        Cookie session = readyAa();
        assign(mine);

        send(delete("/api/admin/aa/" + aa.getId()), leader, null).andExpect(status().isNoContent());

        send(get("/api/admin/devices"), session, null).andExpect(status().isUnauthorized());
        tryLogin("S11111", PASSWORD).andExpect(status().isUnauthorized());
        assertThat(approvers.count()).isZero();
    }

    @Test
    void 비밀번호를_초기화하거나_퇴사하면_기존_세션이_끊긴다() throws Exception {
        Cookie session = readyAa();
        String temporary = json(send(post("/api/admin/aa/" + aa.getId() + "/password"), leader, null)
                .andExpect(status().isOk())).get("password").asText();
        send(get("/api/admin/devices"), session, null).andExpect(status().isUnauthorized());

        Cookie again = login("S11111", temporary);
        aa.setResignedOn(LocalDate.now().minusDays(1));
        workers.save(aa);
        send(get("/api/admin/me"), again, null).andExpect(status().isUnauthorized());
        tryLogin("S11111", temporary).andExpect(status().isUnauthorized());
    }

    @Test
    void 비밀번호를_5회_틀리면_잠기고_파트장이_초기화하면_풀린다() throws Exception {
        readyAa();
        for (int i = 0; i < 4; i++) {
            tryLogin("S11111", "wrong").andExpect(status().isUnauthorized());
        }
        tryLogin("S11111", "wrong").andExpect(status().isTooManyRequests());
        tryLogin("S11111", PASSWORD).andExpect(status().isTooManyRequests());

        String temporary = json(send(post("/api/admin/aa/" + aa.getId() + "/password"), leader, null))
                .get("password").asText();
        tryLogin("S11111", temporary).andExpect(status().isOk());
    }

    @Test
    void AA의_휴가는_다른_AA에게_맡길_수_없고_AA로_지정되면_기존_담당에서_빠진다() throws Exception {
        designate(aa);
        assign(mine, others);
        assertThat(approvers.count()).isEqualTo(2);

        designate(mine);

        assertThat(approvers.count()).isEqualTo(1);
        send(put("/api/admin/aa/" + aa.getId() + "/approvals"), leader, "{\"workerIds\":[" + mine.getId() + "]}")
                .andExpect(status().isBadRequest());
        send(post("/api/admin/aa/" + aa.getId()), leader, null).andExpect(status().isConflict());
        send(get("/api/admin/aa"), leader, null)
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.employeeNo=='S11111')].approvalWorkerIds[0]").value(others.getId().intValue()));
    }
}
