import axios from 'axios';

// 공개 API(QR·체크인·기기 등록)는 백엔드로 직접 호출한다
const api = axios.create({
  baseURL: import.meta.env.VITE_API_URL ?? 'http://localhost:8080/api',
});

// 관리자 API는 서버 세션 쿠키를 쓰므로 같은 출처(/api/admin)로 호출한다.
// 운영은 프론트 nginx, 로컬은 Vite dev 서버가 백엔드로 프록시한다 (다른 도메인이면 세션 쿠키가 서드파티 쿠키로 차단됨)
const adminHttp = axios.create({ baseURL: '/api' });

/** 관리자 세션이 만료(401)됐을 때 window 로 발송되는 이벤트 */
export const ADMIN_SESSION_EXPIRED_EVENT = 'admin-session-expired';

let lastAdminActivityAt = Date.now();

/** 마지막으로 관리자 API 요청이 성공한 시각 — 서버 세션의 유휴 타이머가 이 시점부터 다시 시작된다 */
export const getLastAdminActivityAt = () => lastAdminActivityAt;

adminHttp.interceptors.response.use(
  (response) => {
    lastAdminActivityAt = Date.now();
    return response;
  },
  (error) => {
    const url: string = error.config?.url ?? '';
    if (error.response?.status === 401 && !url.endsWith('/admin/login')) {
      window.dispatchEvent(new Event(ADMIN_SESSION_EXPIRED_EVENT));
    }
    return Promise.reject(error);
  },
);

export interface AdminSession {
  username: string;
  displayName: string;
  /** 파트장은 모든 기능, AA 는 권한 관리를 뺀 기능 + 맡은 직원의 휴가 승인 */
  role: 'PART_LEADER' | 'AA';
  mustChangePassword: boolean;
  /** 휴가를 승인·등록할 수 있는 직원. 파트장은 전원이라 null */
  approvableWorkerIds: number[] | null;
  sessionTimeoutSeconds: number;
}

export const authApi = {
  login: (username: string, password: string) =>
    adminHttp.post<AdminSession>('/admin/login', { username, password }).then(r => r.data),

  /** AA 본인의 비밀번호 변경 */
  changePassword: (currentPassword: string, newPassword: string) =>
    adminHttp.post('/admin/password', { currentPassword, newPassword }),

  /** 세션이 살아 있으면 세션 정보, 만료/미로그인이면 null */
  me: async (): Promise<AdminSession | null> => {
    try {
      return (await adminHttp.get<AdminSession>('/admin/me')).data;
    } catch {
      return null;
    }
  },

  logout: () => adminHttp.post('/admin/logout').catch(() => undefined),
};

export interface Device {
  id: number;
  hardwareId: string;
  deviceName: string;
  osType: string;
  status: 'PENDING' | 'APPROVED' | 'REVOKED';
  worker: { id: number; name: string; employeeNo: string };
  registeredAt: string;
  approvedAt: string | null;
}

export interface AttendanceLog {
  id: number;
  workerName: string;
  employeeNo: string;
  type: 'CHECK_IN' | 'CHECK_OUT';
  checkedAt: string;
  /** 평일 근무시간 기준 판정 (지각/조퇴/야근), 해당 없으면 null */
  flag: AttendanceFlag | null;
}

export type AttendanceFlag = 'LATE' | 'EARLY_LEAVE' | 'OVERTIME';

export interface IpWhitelistEntry {
  id: number;
  ipAddress: string;
  description: string | null;
  createdAt: string;
}

export interface DeviceStatusResponse {
  status: 'NOT_REGISTERED' | 'PENDING' | 'APPROVED' | 'REVOKED';
  workerName: string | null;
  checkedInToday: boolean;
  checkInAt: string | null;
  checkOutAt: string | null;
}

export const deviceApi = {
  getAll: () => adminHttp.get<Device[]>('/admin/devices').then(r => r.data),
  getPending: () => adminHttp.get<Device[]>('/admin/devices/pending').then(r => r.data),
  updateStatus: (id: number, status: 'APPROVED' | 'REVOKED') =>
    adminHttp.patch<Device>(`/admin/devices/${id}/status`, null, { params: { status } }).then(r => r.data),
  getStatus: (hardwareId: string) =>
    api.get<DeviceStatusResponse>('/devices/status', { params: { hardwareId } }).then(r => r.data),
  register: (hardwareId: string, employeeNo: string, name: string, deviceName: string, osType: string) =>
    api.post('/devices/register', { hardwareId, employeeNo, name, deviceName, osType }).then(r => r.data),
  remove: (id: number) => adminHttp.delete(`/admin/devices/${id}`),
};

export interface AttendanceLogQuery {
  startDate?: string;
  endDate?: string;
  employeeNo?: string;
  name?: string;
}

export type DailyStatus =
  | 'NORMAL' | 'LATE' | 'EARLY_LEAVE' | 'OVERTIME' | 'ABSENT'
  | 'MISSING_CHECK_IN' | 'MISSING_CHECK_OUT' | 'WORKING' | 'NOT_YET' | 'WEEKEND_WORK' | 'HOLIDAY_WORK' | 'LEAVE';

/** 일별 근태 요약 한 행 (작업자 × 날짜) */
export interface DailyAttendance {
  date: string;
  workerName: string;
  employeeNo: string;
  checkInAt: string | null;
  checkOutAt: string | null;
  /** 출근~퇴근 분에서 휴게 구간과 겹친 breakMinutes 를 뺀 값. 출퇴근 중 하나라도 없으면 null */
  workMinutes: number | null;
  breakMinutes: number | null;
  /** 등록된 휴일이면 그 이름 */
  holidayName: string | null;
  statuses: DailyStatus[];
}

export const attendanceApi = {
  getDailySummary: (query: AttendanceLogQuery) =>
    adminHttp.get<DailyAttendance[]>('/admin/attendance/daily', { params: query }).then(r => r.data),
  getLogs: (query: AttendanceLogQuery) =>
    adminHttp.get<AttendanceLog[]>('/admin/attendance/logs', {
      params: query,
    }).then(r => r.data),
  deleteLog: (id: number) => adminHttp.delete(`/admin/attendance/logs/${id}`),
  checkIn: (hardwareId: string, qrToken: string) =>
    api.post('/attendance/check-in', { hardwareId, qrToken }),
  checkOut: (hardwareId: string, qrToken: string) =>
    api.post('/attendance/check-out', { hardwareId, qrToken }),
};

export const ipWhitelistApi = {
  getAll: () => adminHttp.get<IpWhitelistEntry[]>('/admin/ip-whitelist').then(r => r.data),
  add: (ipAddress: string, description: string) =>
    adminHttp.post<IpWhitelistEntry>('/admin/ip-whitelist', { ipAddress, description }).then(r => r.data),
  remove: (id: number) => adminHttp.delete(`/admin/ip-whitelist/${id}`),
};

export interface Holiday {
  id: number;
  date: string;
  name: string;
  createdAt: string;
}

export const holidayApi = {
  getAll: (year?: number) => adminHttp.get<Holiday[]>('/admin/holidays', { params: { year } }).then(r => r.data),
  add: (date: string, name: string) => adminHttp.post<Holiday>('/admin/holidays', { date, name }).then(r => r.data),
  remove: (id: number) => adminHttp.delete(`/admin/holidays/${id}`),
};

// --- 휴가관리 (명부는 직원관리와 같은 작업자) ---

/** 휴가 대상자 = 작업자. 입사일이 null 이면 아직 휴가 대상이 아니다 */
export interface LeaveMember {
  id: number;
  name: string;
  employeeNo: string;
  joinedOn: string | null;
  resignedOn: string | null;
  createdAt: string;
}

export type LeaveType = 'MONTHLY' | 'SUMMER' | 'CONDOLENCE';
export type GrantStatus = 'AVAILABLE' | 'USED' | 'EXPIRED';
export type ExpiryReason = 'YEAR_END' | 'RESIGNED';

export type CondolenceReason =
  | 'SELF_MARRIAGE'
  | 'SPOUSE_DEATH'
  | 'CHILD_DEATH'
  | 'PARENT_DEATH'
  | 'GRANDPARENT_DEATH'
  | 'SIBLING_DEATH';

export interface LeaveBalanceDetail {
  granted: number;
  used: number;
  expired: number;
  remaining: number;
}

export interface LeaveBalance {
  workerId: number;
  name: string;
  employeeNo: string;
  joinedOn: string;
  resignedOn: string | null;
  year: number;
  monthly: LeaveBalanceDetail;
  summer: LeaveBalanceDetail;
  condolenceUsed: number;
}

export interface LeaveGrantItem {
  id: number;
  type: LeaveType;
  grantedOn: string;
  expiresOn: string;
  targetMonth: string | null;
  status: GrantStatus;
  expiryReason: ExpiryReason | null;
  expiredAt: string | null;
}

export interface LeaveUsageItem {
  id: number;
  type: LeaveType;
  usedOn: string;
  note: string | null;
  condolenceReason: CondolenceReason | null;
  condolenceOccurredOn: string | null;
}

export interface LeaveHistory {
  grants: LeaveGrantItem[];
  usages: LeaveUsageItem[];
}

export interface Absence {
  id: number;
  absentOn: string;
  note: string | null;
  createdAt: string;
}

export interface CondolenceEvent {
  id: number;
  reason: CondolenceReason;
  occurredOn: string;
  createdAt: string;
}

export interface LeaveGrantRun {
  asOf: string;
  monthlyGranted: number;
  summerGranted: number;
  expiredByYearEnd: number;
  expiredByResignation: number;
}

export type LeaveRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELED';

/** 직원이 현장 PC에서 낸 휴가 신청 */
export interface LeaveRequestItem {
  id: number;
  workerId: number;
  workerName: string;
  employeeNo: string;
  type: LeaveType;
  startOn: string;
  endOn: string;
  days: number;
  /** 경조휴가만 */
  reason: CondolenceReason | null;
  occurredOn: string | null;
  note: string | null;
  status: LeaveRequestStatus;
  rejectReason: string | null;
  createdAt: string;
}

export interface LeavePinStatus {
  issued: boolean;
  /** 임시 PIN 이라 직원이 아직 바꾸지 않음 */
  mustChange: boolean;
  locked: boolean;
}

export interface LeaveKioskSession {
  token: string;
  workerName: string;
  mustChangePin: boolean;
  expiresInSeconds: number;
}

export interface LeaveKioskOverview {
  /** 입사일이 없으면 joinedOn 이 null */
  balance: Omit<LeaveBalance, 'joinedOn'> & { joinedOn: string | null };
  /** 승인 대기·반려된 신청 */
  requests: LeaveRequestItem[];
  /** 올해 이후 확정된 휴가 */
  usages: LeaveUsageItem[];
}

export interface LeaveApplication {
  type: LeaveType;
  startOn: string;
  reason: CondolenceReason | null;
  occurredOn: string | null;
  note: string | null;
}

const leaveToken = (token: string) => ({ headers: { 'X-Leave-Token': token } });

/** 직원 휴가 등록 (PIN 인증, 접속 IP 제한 없음). 쿠키를 쓰지 않으므로 백엔드로 직접 호출한다 */
export const leaveKioskApi = {
  login: (employeeNo: string, pin: string) =>
    api.post<LeaveKioskSession>('/kiosk/leaves/login', { employeeNo, pin }).then(r => r.data),
  changePin: (token: string, newPin: string) => api.post('/kiosk/leaves/pin', { newPin }, leaveToken(token)),
  logout: (token: string) => api.post('/kiosk/leaves/logout', null, leaveToken(token)).catch(() => undefined),
  me: (token: string) => api.get<LeaveKioskOverview>('/kiosk/leaves/me', leaveToken(token)).then(r => r.data),
  apply: (token: string, application: LeaveApplication) =>
    api.post<LeaveRequestItem>('/kiosk/leaves/requests', application, leaveToken(token)).then(r => r.data),
  cancel: (token: string, id: number) => api.delete(`/kiosk/leaves/requests/${id}`, leaveToken(token)),
};

export interface AaMember {
  workerId: number;
  name: string;
  employeeNo: string;
  mustChangePassword: boolean;
  locked: boolean;
  /** 휴가 승인을 맡은 AP */
  approvalWorkerIds: number[];
}

/** AA 지정과 휴가 승인 권한 할당 (파트장 전용) */
export const aaApi = {
  getAll: () => adminHttp.get<AaMember[]>('/admin/aa').then(r => r.data),
  /** 임시 비밀번호를 돌려준다 (다시 조회할 수 없음) */
  designate: (workerId: number) => adminHttp.post<{ password: string }>(`/admin/aa/${workerId}`).then(r => r.data.password),
  resetPassword: (workerId: number) =>
    adminHttp.post<{ password: string }>(`/admin/aa/${workerId}/password`).then(r => r.data.password),
  setApprovals: (workerId: number, workerIds: number[]) => adminHttp.put(`/admin/aa/${workerId}/approvals`, { workerIds }),
  revoke: (workerId: number) => adminHttp.delete(`/admin/aa/${workerId}`),
};

export const leaveApi = {
  getPendingRequests: () => adminHttp.get<LeaveRequestItem[]>('/admin/leaves/requests').then(r => r.data),
  approveRequest: (id: number) => adminHttp.post(`/admin/leaves/requests/${id}/approve`),
  rejectRequest: (id: number, reason: string) => adminHttp.post(`/admin/leaves/requests/${id}/reject`, { reason }),
  getPinStatus: (id: number) => adminHttp.get<LeavePinStatus>(`/admin/leaves/members/${id}/pin`).then(r => r.data),
  issuePin: (id: number) => adminHttp.post<{ pin: string }>(`/admin/leaves/members/${id}/pin`).then(r => r.data.pin),

  getMembers: () => adminHttp.get<LeaveMember[]>('/admin/leaves/members').then(r => r.data),
  getMember: (id: number) => adminHttp.get<LeaveMember>(`/admin/leaves/members/${id}`).then(r => r.data),
  setProfile: (id: number, joinedOn: string, resignedOn: string | null) =>
    adminHttp.put<LeaveMember>(`/admin/leaves/members/${id}/profile`, { joinedOn, resignedOn }).then(r => r.data),
  resetLeaveData: (id: number) => adminHttp.delete(`/admin/leaves/members/${id}/leave-data`),

  getAbsences: (id: number) => adminHttp.get<Absence[]>(`/admin/leaves/members/${id}/absences`).then(r => r.data),
  addAbsence: (id: number, absentOn: string, note: string | null) =>
    adminHttp.post<Absence>(`/admin/leaves/members/${id}/absences`, { absentOn, note }).then(r => r.data),
  removeAbsence: (id: number, date: string) =>
    adminHttp.delete(`/admin/leaves/members/${id}/absences`, { params: { date } }),

  use: (id: number, type: LeaveType, usedOn: string, note: string | null) =>
    adminHttp.post(`/admin/leaves/members/${id}/usages`, { type, usedOn, note }).then(r => r.data),
  cancel: (id: number, date: string) =>
    adminHttp.delete(`/admin/leaves/members/${id}/usages`, { params: { date } }),

  getCondolenceEvents: (id: number) =>
    adminHttp.get<CondolenceEvent[]>(`/admin/leaves/members/${id}/condolence-events`).then(r => r.data),
  useCondolence: (id: number, reason: CondolenceReason, occurredOn: string, startOn: string) =>
    adminHttp.post(`/admin/leaves/members/${id}/condolence-events`, { reason, occurredOn, startOn }).then(r => r.data),
  addCondolenceDay: (id: number, eventId: number, date: string) =>
    adminHttp.post(`/admin/leaves/members/${id}/condolence-events/${eventId}/days`, null, { params: { date } })
      .then(r => r.data),

  getBalances: (year?: number) =>
    adminHttp.get<LeaveBalance[]>('/admin/leaves/balances', { params: { year } }).then(r => r.data),
  getBalance: (id: number, year?: number) =>
    adminHttp.get<LeaveBalance>(`/admin/leaves/members/${id}/balance`, { params: { year } }).then(r => r.data),
  getHistory: (id: number, year?: number) =>
    adminHttp.get<LeaveHistory>(`/admin/leaves/members/${id}/history`, { params: { year } }).then(r => r.data),

  runGrants: (asOf?: string) =>
    adminHttp.post<LeaveGrantRun>('/admin/leaves/grants/run', null, { params: { asOf } }).then(r => r.data),
};

export const qrApi = {
  generate: () => api.get<{ token: string; expiresAt: string; expiresInSeconds: number }>('/qr/generate').then(r => r.data),
  status: (token: string) =>
    api.get<{ active: boolean }>('/qr/status', { params: { token } }).then(r => r.data),
};
