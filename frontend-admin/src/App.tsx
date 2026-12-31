import { useCallback, useEffect, useRef, useState } from 'react';
import { BrowserRouter, Routes, Route, NavLink, Navigate, Outlet, useNavigate, useOutletContext } from 'react-router-dom';
import { Clock, LogOut, RotateCw } from 'lucide-react';
import KioskHome from './pages/KioskHome';
import LeaveKiosk from './pages/LeaveKiosk';
import QrScreen from './pages/QrScreen';
import CheckIn from './pages/CheckIn';
import EmployeeManagement from './pages/EmployeeManagement';
import EmployeeDetail from './pages/EmployeeDetail';
import AttendanceLogs from './pages/AttendanceLogs';
import AttendanceSummary from './pages/AttendanceSummary';
import Holidays from './pages/Holidays';
import LeaveManagement from './pages/LeaveManagement';
import IpWhitelist from './pages/IpWhitelist';
import Login from './pages/Login';
import RoleManagement from './pages/RoleManagement';
import ChangePassword from './pages/ChangePassword';
import {
  ADMIN_SESSION_EXPIRED_EVENT,
  authApi,
  getLastAdminActivityAt,
  type AdminSession,
} from './services/api';

function RequireAdmin() {
  // undefined = 서버 세션 확인 중
  const [session, setSession] = useState<AdminSession | null>();
  const [changingPassword, setChangingPassword] = useState(false);

  useEffect(() => {
    authApi.me().then(setSession);
  }, []);

  if (session === undefined) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-white text-sm text-slate-500">
        세션 확인 중...
      </div>
    );
  }
  if (!session) {
    return <Navigate to="/admin/login" replace />;
  }
  if (session.mustChangePassword || changingPassword) {
    return (
      <ChangePassword
        forced={session.mustChangePassword}
        onDone={async () => { setSession(await authApi.me()); setChangingPassword(false); }}
        onCancel={async () => {
          if (session.mustChangePassword) {
            await authApi.logout();
            setSession(null);
          }
          setChangingPassword(false);
        }}
      />
    );
  }
  return <AdminLayout session={session} onChangePassword={() => setChangingPassword(true)} />;
}

/** 파트장만 볼 수 있는 화면 (서버도 같은 조건으로 막는다) */
function PartLeaderOnly({ children }: { children: JSX.Element }) {
  const { role } = useOutletContext<AdminSession>();
  return role === 'PART_LEADER' ? children : <Navigate to="/admin/employees" replace />;
}

/**
 * 서버 세션 유휴 만료까지 남은 시간. 서버 세션은 관리자 API 요청이 있을 때만 연장되므로
 * 마지막 요청 성공 시각을 기준으로 계산하고, 0이 되면 서버에 한 번 더 확인한 뒤 만료 처리한다.
 */
function SessionCountdown({ timeoutSeconds, onExpired }: { timeoutSeconds: number; onExpired: () => void }) {
  const [remaining, setRemaining] = useState(timeoutSeconds);
  const checking = useRef(false);

  const verify = useCallback(async () => {
    if (checking.current) return;
    checking.current = true;
    // 다른 탭에서 관리자 화면을 쓰고 있었다면 세션이 연장돼 있을 수 있다
    const session = await authApi.me();
    checking.current = false;
    if (!session) onExpired();
  }, [onExpired]);

  useEffect(() => {
    const tick = () => {
      const left = Math.ceil((getLastAdminActivityAt() + timeoutSeconds * 1000 - Date.now()) / 1000);
      setRemaining(Math.max(0, left));
      if (left <= 0) verify();
    };
    tick();
    const t = setInterval(tick, 1000);
    return () => clearInterval(t);
  }, [timeoutSeconds, verify]);

  const mm = String(Math.floor(remaining / 60)).padStart(2, '0');
  const ss = String(remaining % 60).padStart(2, '0');

  return (
    <button
      type="button"
      onClick={verify}
      title="클릭하면 세션을 연장합니다"
      className={[
        'flex items-center gap-1.5 whitespace-nowrap rounded-lg px-2 py-1 font-mono tabular text-xs transition-colors hover:bg-slate-100',
        remaining <= 60 ? 'text-amber-600' : 'text-slate-500',
      ].join(' ')}
    >
      <RotateCw className="h-3.5 w-3.5" strokeWidth={2} />
      자동 로그아웃 {mm}:{ss}
    </button>
  );
}

function Clock24() {
  const [now, setNow] = useState(new Date());
  useEffect(() => {
    const t = setInterval(() => setNow(new Date()), 1000);
    return () => clearInterval(t);
  }, []);
  return (
    <span className="flex items-center gap-1.5 font-mono tabular text-xs text-slate-500">
      <Clock className="h-3.5 w-3.5" strokeWidth={2} />
      {now.toLocaleString('ko-KR', { hour12: false })}
    </span>
  );
}

const navItems: { to: string; label: string; partLeaderOnly?: boolean }[] = [
  { to: '/admin/employees', label: '직원관리' },
  { to: '/admin/logs', label: '출퇴근 통계' },
  { to: '/admin/summary', label: '근태 요약' },
  { to: '/admin/leaves', label: '휴가관리' },
  { to: '/admin/ip-whitelist', label: '허용 IP 관리' },
  { to: '/admin/holidays', label: '공휴일 관리' },
  { to: '/admin/roles', label: '권한 관리', partLeaderOnly: true },
];

function AdminLayout({ session, onChangePassword }: { session: AdminSession; onChangePassword: () => void }) {
  const navigate = useNavigate();

  const handleLogout = async () => {
    await authApi.logout();
    navigate('/admin/login', { replace: true });
  };

  const handleExpired = useCallback(() => {
    navigate('/admin/login', { replace: true, state: { expired: true } });
  }, [navigate]);

  // 어느 관리자 API든 401 을 받으면 세션이 만료된 것이다
  useEffect(() => {
    window.addEventListener(ADMIN_SESSION_EXPIRED_EVENT, handleExpired);
    return () => window.removeEventListener(ADMIN_SESSION_EXPIRED_EVENT, handleExpired);
  }, [handleExpired]);

  return (
    <div className="flex min-h-screen flex-col bg-white text-slate-900">
      <header className="sticky top-0 z-30 border-b border-slate-200 bg-white">
        <div className="mx-auto flex min-h-[72px] w-full max-w-[1440px] flex-wrap items-center gap-x-9 px-7">
          <NavLink to="/admin/employees" className="font-display text-[22px] font-extrabold tracking-tight text-slate-900">
            업무관리
          </NavLink>

          <nav className="flex flex-1 items-stretch gap-7 overflow-x-auto">
            {navItems.filter(item => !item.partLeaderOnly || session.role === 'PART_LEADER').map(item => (
              <NavLink
                key={item.to}
                to={item.to}
                className={({ isActive }) =>
                  [
                    'flex h-[72px] items-center whitespace-nowrap border-b-[3px] border-t-[3px] border-t-transparent text-[16px] transition-colors',
                    isActive
                      ? 'border-b-slate-900 font-bold text-slate-900'
                      : 'border-b-transparent font-medium text-slate-500 hover:text-slate-900',
                  ].join(' ')
                }
              >
                {item.label}
              </NavLink>
            ))}
          </nav>

          <div className="flex items-center gap-3">
            <SessionCountdown timeoutSeconds={session.sessionTimeoutSeconds} onExpired={handleExpired} />
            <span className="hidden 2xl:flex"><Clock24 /></span>
            {session.role === 'AA' ? (
              <button
                onClick={onChangePassword}
                title="비밀번호 변경"
                className="whitespace-nowrap text-[13px] font-semibold text-slate-900 underline-offset-4 hover:underline"
              >
                {session.displayName} <span className="font-normal text-slate-500">AA</span>
              </button>
            ) : (
              <span className="whitespace-nowrap text-[13px] font-semibold text-slate-900">{session.displayName}</span>
            )}
            <button
              onClick={handleLogout}
              className="flex items-center gap-1.5 whitespace-nowrap text-[13px] font-semibold text-slate-700 transition-colors hover:text-slate-900"
            >
              <LogOut className="h-4 w-4" strokeWidth={2} />
              로그아웃
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto flex w-full max-w-[1440px] flex-1 flex-col">
        <Outlet context={session} />
      </main>
    </div>
  );
}

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<Navigate to="/qr" replace />} />
        <Route path="/qr" element={<KioskHome />} />
        <Route path="/qr/check" element={<QrScreen />} />
        <Route path="/qr/leave" element={<LeaveKiosk />} />
        <Route path="/checkin" element={<CheckIn />} />

        <Route path="/admin/login" element={<Login />} />
        <Route path="/admin" element={<RequireAdmin />}>
          <Route index element={<Navigate to="/admin/employees" replace />} />
          <Route path="employees" element={<EmployeeManagement />} />
          <Route path="employees/:id" element={<EmployeeDetail />} />
          {/* 예전 주소로 저장해 둔 즐겨찾기용 */}
          <Route path="devices" element={<Navigate to="/admin/employees" replace />} />
          <Route path="ip-whitelist" element={<IpWhitelist />} />
          <Route path="logs" element={<AttendanceLogs />} />
          <Route path="summary" element={<AttendanceSummary />} />
          <Route path="holidays" element={<Holidays />} />
          <Route path="leaves" element={<LeaveManagement />} />
          <Route path="roles" element={<PartLeaderOnly><RoleManagement /></PartLeaderOnly>} />
        </Route>
      </Routes>
    </BrowserRouter>
  );
}
