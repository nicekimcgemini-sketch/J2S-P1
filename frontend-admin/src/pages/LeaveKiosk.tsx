import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';
import { ArrowLeft, CheckCircle2, KeyRound, LogOut, UserCheck, X } from 'lucide-react';
import {
  CondolenceReason,
  LeaveKioskOverview,
  LeaveKioskSession,
  LeaveType,
  leaveKioskApi,
} from '../services/api';
import { CONDOLENCE_LABELS, CONDOLENCE_REASONS } from '../services/leaveRules';
import { AlertBanner, LoadingRow, Panel, StatusPill } from '../components/dashboard';
import { AutumnLeaves } from '../components/decor';
import { LEAVE_TYPE_LABEL, leavePeriod } from '../components/leave';

const HOME = '/qr';
/** 자리를 뜬 사람의 화면이 남지 않도록 조작이 없으면 처음 화면으로 돌아간다 (서버 만료 5분보다 짧게) */
const IDLE_SECONDS = 90;

const fieldClass =
  'w-full rounded-xl border border-slate-300 bg-white px-4 py-3 text-base text-slate-900 outline-none transition-colors placeholder:text-slate-400 focus:border-brand-500 focus:ring-2 focus:ring-brand-200';
const primaryClass =
  'inline-flex w-full items-center justify-center gap-2 rounded-xl bg-brand-600 px-6 py-3.5 text-base font-semibold text-white transition-colors hover:bg-brand-700 disabled:opacity-50';

const day = (iso: string) => format(parseISO(iso), 'M월 d일 (EEE)', { locale: ko });

function messageOf(err: any, fallback: string): string {
  const data = err?.response?.data;
  if (data?.code === 'IP_NOT_ALLOWED') {
    return `이 PC에서는 휴가를 등록할 수 없습니다. 관리자에게 이 PC의 IP(${data.ip})를 알려주세요.`;
  }
  if (!err?.response) return '서버에 연결할 수 없습니다. 인터넷 연결을 확인하고 다시 시도해주세요.';
  return data?.message || fallback;
}

/** 공용 PC라 브라우저가 비밀번호 저장을 권하지 않도록 password 타입 대신 글자만 가린다 */
function PinInput({ id, value, onChange }: { id: string; value: string; onChange: (value: string) => void }) {
  return (
    <input
      id={id}
      type="text"
      inputMode="numeric"
      autoComplete="off"
      maxLength={6}
      placeholder="숫자 6자리"
      className={`${fieldClass} font-mono tracking-[0.3em] placeholder:font-sans placeholder:tracking-normal`}
      style={{ WebkitTextSecurity: 'disc' } as React.CSSProperties}
      value={value}
      onChange={e => onChange(e.target.value.replace(/\D/g, ''))}
    />
  );
}

function AuthCard({ icon: Icon, title, body, children }: {
  icon: typeof KeyRound; title: string; body: string; children: React.ReactNode;
}) {
  return (
    <div className="relative flex min-h-screen flex-col items-center justify-center gap-5 overflow-hidden bg-slate-100 px-4 py-10">
      <AutumnLeaves />
      <div className="relative flex w-full max-w-md flex-col gap-5 rounded-3xl border border-slate-200 bg-white p-8 shadow-sm shadow-slate-900/5">
        <div className="flex flex-col items-center gap-3 text-center">
          <span className="flex h-14 w-14 items-center justify-center rounded-full bg-brand-100 text-brand-700">
            <Icon className="h-7 w-7" />
          </span>
          <h1 className="font-display text-2xl font-bold text-slate-900">{title}</h1>
          <p className="text-[14px] leading-relaxed text-slate-600">{body}</p>
        </div>
        {children}
      </div>
      <Link to={HOME} className="relative inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-sm font-medium text-slate-600 hover:text-slate-900">
        <ArrowLeft className="h-4 w-4" /> 처음 화면으로
      </Link>
    </div>
  );
}

function LoginStep({ notice, onLogin }: { notice: string; onLogin: (session: LeaveKioskSession) => void }) {
  const [employeeNo, setEmployeeNo] = useState('');
  const [pin, setPin] = useState('');
  const [working, setWorking] = useState(false);
  const [error, setError] = useState(notice);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setWorking(true);
    setError('');
    try {
      onLogin(await leaveKioskApi.login(employeeNo, pin));
    } catch (err) {
      setPin('');
      setError(messageOf(err, '본인 확인에 실패했습니다.'));
      setWorking(false);
    }
  };

  return (
    <AuthCard icon={UserCheck} title="휴가 등록 본인 확인" body="사번과 PIN을 입력해주세요. PIN이 없으면 관리자에게 발급을 요청하세요.">
      <form onSubmit={submit} className="flex flex-col gap-4" autoComplete="off">
        {error && <AlertBanner>{error}</AlertBanner>}
        <div className="flex flex-col gap-1.5">
          <label htmlFor="employeeNo" className="text-[13px] font-semibold text-slate-700">사번</label>
          <input
            id="employeeNo"
            autoFocus
            autoComplete="off"
            maxLength={6}
            placeholder="예: S12345"
            className={`${fieldClass} font-mono`}
            value={employeeNo}
            onChange={e => setEmployeeNo(e.target.value.toUpperCase().trim())}
          />
        </div>
        <div className="flex flex-col gap-1.5">
          <label htmlFor="pin" className="text-[13px] font-semibold text-slate-700">PIN</label>
          <PinInput id="pin" value={pin} onChange={setPin} />
        </div>
        <button type="submit" className={primaryClass} disabled={working || !employeeNo || pin.length !== 6}>
          {working ? '확인 중...' : '확인'}
        </button>
      </form>
    </AuthCard>
  );
}

function ChangePinStep({ token, workerName, onDone, onExpired }: {
  token: string; workerName: string; onDone: () => void; onExpired: (message: string) => void;
}) {
  const [pin, setPin] = useState('');
  const [confirm, setConfirm] = useState('');
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (pin !== confirm) {
      setError('두 번 입력한 PIN이 서로 다릅니다.');
      return;
    }
    setWorking(true);
    setError('');
    try {
      await leaveKioskApi.changePin(token, pin);
      onDone();
    } catch (err: any) {
      const message = messageOf(err, 'PIN 변경에 실패했습니다.');
      if (err?.response?.status === 401) onExpired(message);
      else setError(message);
      setWorking(false);
    }
  };

  return (
    <AuthCard icon={KeyRound} title="새 PIN 정하기" body={`${workerName}님, 임시 PIN으로 들어오셨습니다. 앞으로 쓸 PIN을 정해주세요.`}>
      <form onSubmit={submit} className="flex flex-col gap-4" autoComplete="off">
        {error && <AlertBanner>{error}</AlertBanner>}
        <div className="flex flex-col gap-1.5">
          <label htmlFor="newPin" className="text-[13px] font-semibold text-slate-700">새 PIN</label>
          <PinInput id="newPin" value={pin} onChange={setPin} />
        </div>
        <div className="flex flex-col gap-1.5">
          <label htmlFor="confirmPin" className="text-[13px] font-semibold text-slate-700">새 PIN 다시 입력</label>
          <PinInput id="confirmPin" value={confirm} onChange={setConfirm} />
        </div>
        <button type="submit" className={primaryClass} disabled={working || pin.length !== 6 || confirm.length !== 6}>
          {working ? '저장 중...' : 'PIN 저장'}
        </button>
      </form>
    </AuthCard>
  );
}

function Remaining({ label, value, hint }: { label: string; value: number; hint: string }) {
  return (
    <div className="flex-1 rounded-2xl border border-slate-200 bg-white p-4 shadow-sm shadow-slate-900/5">
      <div className="text-[12.5px] font-semibold text-slate-600">{label}</div>
      <div className="mt-1 flex items-baseline gap-1.5">
        <span className="font-mono text-3xl font-bold tabular text-emerald-700">{value}</span>
        <span className="text-sm text-slate-600">일 남음</span>
      </div>
      <div className="mt-1 text-[12px] text-slate-500">{hint}</div>
    </div>
  );
}

function LeaveStep({ token, onExpired, onLogout }: {
  token: string; onExpired: (message: string) => void; onLogout: () => void;
}) {
  const [data, setData] = useState<LeaveKioskOverview | null>(null);
  const [type, setType] = useState<LeaveType>('MONTHLY');
  const [startOn, setStartOn] = useState('');
  const [reason, setReason] = useState<CondolenceReason>('PARENT_DEATH');
  const [occurredOn, setOccurredOn] = useState('');
  const [note, setNote] = useState('');
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  /** 성공하면 true. 인증이 끝났으면 로그인 화면으로 보낸다 */
  const run = useCallback(async (action: () => Promise<unknown>, fallback: string) => {
    setWorking(true);
    setError('');
    setNotice('');
    try {
      await action();
      setData(await leaveKioskApi.me(token));
      return true;
    } catch (err: any) {
      const message = messageOf(err, fallback);
      if (err?.response?.status === 401) onExpired(message);
      else setError(message);
      return false;
    } finally {
      setWorking(false);
    }
  }, [token, onExpired]);

  useEffect(() => { run(async () => undefined, '조회에 실패했습니다.'); }, [run]);

  const condolence = type === 'CONDOLENCE';

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const ok = await run(() => leaveKioskApi.apply(token, {
      type,
      startOn,
      reason: condolence ? reason : null,
      occurredOn: condolence ? occurredOn : null,
      note: note.trim() || null,
    }), '휴가 신청에 실패했습니다.');
    if (ok) {
      setNotice(`${day(startOn)}${condolence ? '부터' : ''} ${LEAVE_TYPE_LABEL[type]}를 신청했습니다. 관리자가 승인하면 확정됩니다.`);
      setStartOn('');
      setOccurredOn('');
      setNote('');
    }
  };

  const cancel = async (id: number) => {
    if (await run(() => leaveKioskApi.cancel(token, id), '신청 취소에 실패했습니다.')) {
      setNotice('신청을 취소했습니다.');
    }
  };

  const balance = data?.balance;

  return (
    <div className="min-h-screen bg-slate-100 px-4 py-8">
      <div className="mx-auto flex w-full max-w-3xl flex-col gap-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="font-display text-2xl font-bold text-slate-900">
              {balance ? `${balance.name}님의 휴가` : '휴가 등록'}
            </h1>
            <p className="mt-0.5 text-[13px] text-slate-600">조작이 없으면 {IDLE_SECONDS}초 뒤 자동으로 처음 화면으로 돌아갑니다.</p>
          </div>
          <button
            onClick={onLogout}
            className="inline-flex items-center gap-2 rounded-xl border border-slate-300 bg-white px-5 py-3 text-sm font-semibold text-slate-700 transition-colors hover:bg-slate-50"
          >
            <LogOut className="h-4 w-4" /> 마치기
          </button>
        </div>

        {error && <AlertBanner>{error}</AlertBanner>}
        {notice && (
          <div role="status" className="flex items-center gap-2 rounded-2xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800">
            <CheckCircle2 className="h-5 w-5 flex-none" /> {notice}
          </div>
        )}

        {!data || !balance ? (
          !error && <LoadingRow />
        ) : (
          <>
            {!balance.joinedOn && (
              <AlertBanner>입사일이 등록되지 않아 휴가를 신청할 수 없습니다. 관리자에게 입사일 등록을 요청해주세요.</AlertBanner>
            )}
            <div className="flex flex-wrap gap-3">
              <Remaining label={`${balance.year}년 월차`} value={balance.monthly.remaining} hint={`발생 ${balance.monthly.granted}일 · 사용 ${balance.monthly.used}일`} />
              <Remaining label={`${balance.year}년 여름휴가`} value={balance.summer.remaining} hint={`발생 ${balance.summer.granted}일 · 사용 ${balance.summer.used}일`} />
            </div>

            <Panel title="휴가 신청" padded>
              <form onSubmit={submit} className="flex flex-col gap-4">
                <div className="grid grid-cols-3 gap-2" role="group" aria-label="휴가 종류">
                  {(Object.keys(LEAVE_TYPE_LABEL) as LeaveType[]).map(t => (
                    <button
                      key={t}
                      type="button"
                      aria-pressed={type === t}
                      onClick={() => setType(t)}
                      className={`rounded-xl border px-3 py-3 text-base font-semibold transition-colors ${
                        type === t
                          ? 'border-brand-600 bg-brand-600 text-white'
                          : 'border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
                      }`}
                    >
                      {LEAVE_TYPE_LABEL[t]}
                    </button>
                  ))}
                </div>

                {condolence && (
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div className="flex flex-col gap-1.5">
                      <label htmlFor="reason" className="text-[13px] font-semibold text-slate-700">사유</label>
                      <select id="reason" className={fieldClass} value={reason} onChange={e => setReason(e.target.value as CondolenceReason)}>
                        {CONDOLENCE_REASONS.map(r => (
                          <option key={r.code} value={r.code}>{r.label} ({r.days}일)</option>
                        ))}
                      </select>
                    </div>
                    <div className="flex flex-col gap-1.5">
                      <label htmlFor="occurredOn" className="text-[13px] font-semibold text-slate-700">사유 발생일</label>
                      <input id="occurredOn" type="date" className={fieldClass} value={occurredOn} onChange={e => setOccurredOn(e.target.value)} />
                    </div>
                  </div>
                )}

                <div className="grid gap-4 sm:grid-cols-2">
                  <div className="flex flex-col gap-1.5">
                    <label htmlFor="startOn" className="text-[13px] font-semibold text-slate-700">
                      {condolence ? '사용 시작일' : '사용일'}
                    </label>
                    <input
                      id="startOn"
                      type="date"
                      className={fieldClass}
                      min={condolence ? undefined : format(new Date(), 'yyyy-MM-dd')}
                      value={startOn}
                      onChange={e => setStartOn(e.target.value)}
                    />
                  </div>
                  <div className="flex flex-col gap-1.5">
                    <label htmlFor="note" className="text-[13px] font-semibold text-slate-700">메모 (선택)</label>
                    <input id="note" maxLength={200} autoComplete="off" className={fieldClass} value={note} onChange={e => setNote(e.target.value)} />
                  </div>
                </div>

                <p className="text-[13px] text-slate-600">
                  {condolence
                    ? '시작일부터 사유별 일수만큼 주말·휴일을 빼고 이어서 배정됩니다. 월차·여름휴가는 줄지 않습니다.'
                    : '한 번에 하루씩 신청합니다. 여러 날을 쉬려면 날짜마다 신청해주세요.'}
                </p>
                <button
                  type="submit"
                  className={primaryClass}
                  disabled={working || !balance.joinedOn || !startOn || (condolence && !occurredOn)}
                >
                  {working ? '처리 중...' : '휴가 신청'}
                </button>
              </form>
            </Panel>

            <Panel title="신청 현황">
              {data.requests.length === 0 ? (
                <p className="px-4 py-6 text-center text-sm text-slate-500">승인을 기다리는 신청이 없습니다.</p>
              ) : (
                <ul>
                  {data.requests.map(r => (
                    <li key={r.id} className="flex flex-wrap items-center gap-3 border-b border-slate-100 px-4 py-3 text-sm last:border-0">
                      {r.status === 'PENDING' ? <StatusPill tone="warn">승인 대기</StatusPill> : <StatusPill tone="crit">반려</StatusPill>}
                      <span className="font-semibold text-slate-800">{LEAVE_TYPE_LABEL[r.type]}</span>
                      <span className="text-slate-700">{leavePeriod(r)}</span>
                      <span className="flex-1 text-[13px] text-slate-600">
                        {r.status === 'REJECTED' ? `사유: ${r.rejectReason}` : r.reason ? CONDOLENCE_LABELS[r.reason] : r.note}
                      </span>
                      {r.status === 'PENDING' && (
                        <button
                          onClick={() => cancel(r.id)}
                          disabled={working}
                          className="inline-flex items-center gap-1 rounded-lg border border-slate-300 px-3 py-2 text-[13px] font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
                        >
                          <X className="h-3.5 w-3.5" /> 신청 취소
                        </button>
                      )}
                    </li>
                  ))}
                </ul>
              )}
            </Panel>

            <Panel title="확정된 휴가">
              {data.usages.length === 0 ? (
                <p className="px-4 py-6 text-center text-sm text-slate-500">올해 확정된 휴가가 없습니다.</p>
              ) : (
                <ul>
                  {data.usages.map(u => (
                    <li key={u.id} className="flex flex-wrap items-center gap-3 border-b border-slate-100 px-4 py-3 text-sm last:border-0">
                      <StatusPill tone="ok">확정</StatusPill>
                      <span className="font-semibold text-slate-800">{LEAVE_TYPE_LABEL[u.type]}</span>
                      <span className="text-slate-700">{day(u.usedOn)}</span>
                      <span className="flex-1 text-[13px] text-slate-600">{u.note}</span>
                    </li>
                  ))}
                </ul>
              )}
              <p className="border-t border-slate-100 px-4 py-3 text-[12.5px] text-slate-500">확정된 휴가를 취소하려면 관리자에게 문의해주세요.</p>
            </Panel>
          </>
        )}
      </div>
    </div>
  );
}

/** 현장 PC 휴가 등록 — 본인 확인 → (임시 PIN이면 새 PIN) → 신청. 토큰은 이 화면의 메모리에만 둔다 */
export default function LeaveKiosk() {
  const navigate = useNavigate();
  const [session, setSession] = useState<LeaveKioskSession | null>(null);
  const [notice, setNotice] = useState('');
  const tokenRef = useRef<string | null>(null);
  tokenRef.current = session?.token ?? null;

  // 어떤 방법으로 화면을 떠나든 서버 쪽 로그인도 끝낸다
  useEffect(() => () => {
    if (tokenRef.current) leaveKioskApi.logout(tokenRef.current);
  }, []);

  // 조작이 없으면 처음 화면으로
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>;
    const reset = () => {
      clearTimeout(timer);
      timer = setTimeout(() => navigate(HOME, { replace: true }), IDLE_SECONDS * 1000);
    };
    const events = ['pointerdown', 'pointermove', 'keydown', 'wheel'] as const;
    events.forEach(name => window.addEventListener(name, reset));
    reset();
    return () => {
      clearTimeout(timer);
      events.forEach(name => window.removeEventListener(name, reset));
    };
  }, [navigate]);

  const handleExpired = useCallback((message: string) => {
    setNotice(message);
    setSession(null);
  }, []);

  if (!session) {
    return <LoginStep notice={notice} onLogin={setSession} />;
  }
  if (session.mustChangePin) {
    return (
      <ChangePinStep
        token={session.token}
        workerName={session.workerName}
        onDone={() => setSession({ ...session, mustChangePin: false })}
        onExpired={handleExpired}
      />
    );
  }
  return (
    <LeaveStep token={session.token} onExpired={handleExpired} onLogout={() => navigate(HOME, { replace: true })} />
  );
}
