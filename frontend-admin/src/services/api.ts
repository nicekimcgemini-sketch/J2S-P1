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
  sessionTimeoutSeconds: number;
}

export const authApi = {
  /** 아이디/비밀번호가 틀리면 null */
  login: async (username: string, password: string): Promise<AdminSession | null> => {
    try {
      return (await adminHttp.post<AdminSession>('/admin/login', { username, password })).data;
    } catch {
      return null;
    }
  },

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
  | 'MISSING_CHECK_IN' | 'MISSING_CHECK_OUT' | 'WORKING' | 'NOT_YET' | 'WEEKEND_WORK' | 'HOLIDAY_WORK';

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

// --- 프리랜서 휴가 관리 ---

export interface Freelancer {
  id: number;
  name: string;
  joinedOn: string;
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

/** 사유별 인정 일수 — 백엔드 CondolenceReason 과 같은 값을 쓴다 */
export const CONDOLENCE_REASONS: { value: CondolenceReason; label: string; days: number }[] = [
  { value: 'SELF_MARRIAGE', label: '본인의 결혼', days: 5 },
  { value: 'SPOUSE_DEATH', label: '배우자의 사망', days: 5 },
  { value: 'CHILD_DEATH', label: '자녀의 사망', days: 5 },
  { value: 'PARENT_DEATH', label: '본인 및 배우자의 부모 사망', days: 3 },
  { value: 'GRANDPARENT_DEATH', label: '본인 및 배우자의 조부모·외조부모 사망', days: 1 },
  { value: 'SIBLING_DEATH', label: '본인 및 배우자의 형제·자매 사망', days: 1 },
];

export interface LeaveBalanceDetail {
  granted: number;
  used: number;
  expired: number;
  remaining: number;
}

export interface LeaveBalance {
  freelancerId: number;
  name: string;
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

export const freelanceApi = {
  getAll: () => adminHttp.get<Freelancer[]>('/admin/freelancers').then(r => r.data),
  get: (id: number) => adminHttp.get<Freelancer>(`/admin/freelancers/${id}`).then(r => r.data),
  create: (name: string, joinedOn: string, resignedOn: string | null) =>
    adminHttp.post<Freelancer>('/admin/freelancers', { name, joinedOn, resignedOn }).then(r => r.data),
  update: (id: number, name: string, joinedOn: string, resignedOn: string | null) =>
    adminHttp.put<Freelancer>(`/admin/freelancers/${id}`, { name, joinedOn, resignedOn }).then(r => r.data),
  remove: (id: number) => adminHttp.delete(`/admin/freelancers/${id}`),

  getAbsences: (id: number) => adminHttp.get<Absence[]>(`/admin/freelancers/${id}/absences`).then(r => r.data),
  addAbsence: (id: number, absentOn: string, note: string | null) =>
    adminHttp.post<Absence>(`/admin/freelancers/${id}/absences`, { absentOn, note }).then(r => r.data),
  removeAbsence: (id: number, date: string) =>
    adminHttp.delete(`/admin/freelancers/${id}/absences`, { params: { date } }),

  use: (id: number, type: LeaveType, usedOn: string, note: string | null) =>
    adminHttp.post(`/admin/freelancers/${id}/leaves`, { type, usedOn, note }).then(r => r.data),
  cancel: (id: number, date: string) =>
    adminHttp.delete(`/admin/freelancers/${id}/leaves`, { params: { date } }),

  getCondolenceEvents: (id: number) =>
    adminHttp.get<CondolenceEvent[]>(`/admin/freelancers/${id}/condolence-leaves`).then(r => r.data),
  useCondolence: (id: number, reason: CondolenceReason, occurredOn: string, startOn: string) =>
    adminHttp.post(`/admin/freelancers/${id}/condolence-leaves`, { reason, occurredOn, startOn }).then(r => r.data),
  addCondolenceDay: (id: number, eventId: number, date: string) =>
    adminHttp.post(`/admin/freelancers/${id}/condolence-leaves/${eventId}/days`, null, { params: { date } })
      .then(r => r.data),

  getBalances: (year?: number) =>
    adminHttp.get<LeaveBalance[]>('/admin/freelancers/leave-balances', { params: { year } }).then(r => r.data),
  getBalance: (id: number, year?: number) =>
    adminHttp.get<LeaveBalance>(`/admin/freelancers/${id}/leave-balance`, { params: { year } }).then(r => r.data),
  getHistory: (id: number, year?: number) =>
    adminHttp.get<LeaveHistory>(`/admin/freelancers/${id}/leave-history`, { params: { year } }).then(r => r.data),

  runGrants: (asOf?: string) =>
    adminHttp.post<LeaveGrantRun>('/admin/freelancers/leave-grants/run', null, { params: { asOf } }).then(r => r.data),
};

export const qrApi = {
  generate: () => api.get<{ token: string; expiresAt: string; expiresInSeconds: number }>('/qr/generate').then(r => r.data),
  status: (token: string) =>
    api.get<{ active: boolean }>('/qr/status', { params: { token } }).then(r => r.data),
};
