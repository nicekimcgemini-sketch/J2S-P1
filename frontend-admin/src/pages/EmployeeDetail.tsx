import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';
import { ArrowLeft, Plus, Trash2, X } from 'lucide-react';
import {
  Absence,
  CondolenceReason,
  LeaveBalance,
  LeaveHistory,
  LeaveMember,
  LeaveType,
  authApi,
  leaveApi,
} from '../services/api';
import { CONDOLENCE_REASONS } from '../services/leaveRules';
import { AlertBanner, Button, LoadingRow, Panel, StatusPill, inputClass } from '../components/dashboard';
import LeavePinPanel from '../components/LeavePinPanel';
import { LEAVE_TYPE_LABEL } from '../components/leave';

const EXPIRY_LABEL: Record<string, string> = {
  YEAR_END: '기한 경과',
  RESIGNED: '퇴사',
};

const day = (iso: string) => format(parseISO(iso), 'yyyy-MM-dd (EEE)', { locale: ko });

function BalanceCard({ title, detail }: { title: string; detail: LeaveBalance['monthly'] }) {
  return (
    <div className="flex-1 rounded-2xl border border-slate-200 bg-white p-4">
      <div className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">{title}</div>
      <div className="mt-1.5 flex items-baseline gap-1.5">
        <span className="font-mono text-2xl font-bold tabular text-slate-900">{detail.remaining}</span>
        <span className="text-xs text-slate-500">일 남음</span>
      </div>
      <div className="mt-2 font-mono text-[11px] tabular text-slate-500">
        발생 {detail.granted} · 사용 {detail.used} · 소멸 {detail.expired}
      </div>
    </div>
  );
}

/** 직원 상세 — 휴가 사용·결근·PIN·재직 정보 */
export default function EmployeeDetail() {
  const { id } = useParams();
  const workerId = Number(id);
  const [year, setYear] = useState(new Date().getFullYear());

  const [member, setMember] = useState<LeaveMember | null>(null);
  const [balance, setBalance] = useState<LeaveBalance | null>(null);
  const [history, setHistory] = useState<LeaveHistory>({ grants: [], usages: [] });
  const [absences, setAbsences] = useState<Absence[]>([]);
  /** AA 는 파트장이 맡긴 직원의 휴가만 등록·취소할 수 있다 */
  const [canApprove, setCanApprove] = useState(false);
  const [loading, setLoading] = useState(true);
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');

  const [leaveType, setLeaveType] = useState<LeaveType>('MONTHLY');
  const [usedOn, setUsedOn] = useState('');
  const [absentOn, setAbsentOn] = useState('');
  const [reason, setReason] = useState<CondolenceReason>('PARENT_DEATH');
  const [occurredOn, setOccurredOn] = useState('');
  const [startOn, setStartOn] = useState('');
  const [joinedOn, setJoinedOn] = useState('');
  const [resignedOn, setResignedOn] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [person, bal, hist, abs, session] = await Promise.all([
        leaveApi.getMember(workerId),
        leaveApi.getBalance(workerId, year),
        leaveApi.getHistory(workerId, year),
        leaveApi.getAbsences(workerId),
        authApi.me(),
      ]);
      setMember(person);
      setJoinedOn(person.joinedOn ?? '');
      setResignedOn(person.resignedOn ?? '');
      setBalance(bal);
      setHistory(hist);
      setAbsences(abs);
      setCanApprove(!!session && (session.approvableWorkerIds?.includes(workerId) ?? true));
    } catch (err: any) {
      setError(err?.response?.data?.message || '조회에 실패했습니다.');
    } finally {
      setLoading(false);
    }
  }, [workerId, year]);

  useEffect(() => { load(); }, [load]);

  const run = async (action: () => Promise<unknown>, fallback: string) => {
    setWorking(true);
    setError('');
    try {
      await action();
      await load();
      return true;
    } catch (err: any) {
      setError(err?.response?.data?.message || fallback);
      return false;
    } finally {
      setWorking(false);
    }
  };

  const handleUse = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!usedOn) return;
    if (await run(() => leaveApi.use(workerId, leaveType, usedOn, null), '휴가 사용 등록에 실패했습니다.')) {
      setUsedOn('');
    }
  };

  const handleCondolence = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!occurredOn || !startOn) return;
    if (await run(() => leaveApi.useCondolence(workerId, reason, occurredOn, startOn), '경조휴가 등록에 실패했습니다.')) {
      setOccurredOn('');
      setStartOn('');
    }
  };

  const handleAbsence = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!absentOn) return;
    if (await run(() => leaveApi.addAbsence(workerId, absentOn, null), '결근 등록에 실패했습니다.')) {
      setAbsentOn('');
    }
  };

  const handleProfile = () =>
    run(() => leaveApi.setProfile(workerId, joinedOn, resignedOn || null), '입사일·퇴사일 저장에 실패했습니다.');

  if (loading && !member) {
    return <div className="flex flex-1 flex-col gap-5 p-7"><LoadingRow /></div>;
  }

  return (
    <div className="flex flex-1 flex-col gap-5 p-7">
      <div className="flex items-start justify-between gap-4">
        <div className="flex items-center gap-3">
          <Link
            to="/admin/employees"
            title="목록으로"
            className="inline-flex h-8 w-8 items-center justify-center rounded-xl border border-slate-200 text-slate-500 transition-colors hover:bg-slate-50 hover:text-slate-900"
          >
            <ArrowLeft className="h-4 w-4" />
          </Link>
          <div>
            <h1 className="font-display text-[34px] font-bold leading-tight tracking-tight text-slate-900">
              {member?.name}
              <span className="ml-2.5 font-mono text-[15px] font-normal tracking-normal text-slate-500">{member?.employeeNo}</span>
            </h1>
            <p className="mt-0.5 font-mono text-[13px] text-slate-500">
              {member?.joinedOn ? `${format(parseISO(member.joinedOn), 'yyyy-MM-dd')} 입사` : '입사일 미입력'}
              {member?.resignedOn && ` · ${format(parseISO(member.resignedOn), 'yyyy-MM-dd')} 퇴사`}
            </p>
          </div>
          {member?.resignedOn ? <StatusPill tone="crit">퇴사</StatusPill> : <StatusPill tone="ok">재직</StatusPill>}
        </div>
        <select
          className={inputClass}
          value={year}
          onChange={e => setYear(Number(e.target.value))}
          aria-label="기준 연도"
        >
          {[year + 1, year, year - 1, year - 2].filter((v, i, a) => a.indexOf(v) === i).sort((a, b) => b - a).map(y => (
            <option key={y} value={y}>{y}년</option>
          ))}
        </select>
      </div>

      {error && <AlertBanner>{error}</AlertBanner>}

      {balance && (
        <div className="flex flex-wrap gap-3">
          <BalanceCard title={`${year}년 월차`} detail={balance.monthly} />
          <BalanceCard title={`${year}년 여름휴가`} detail={balance.summer} />
          <div className="flex-1 rounded-2xl border border-slate-200 bg-white p-4">
            <div className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">{year}년 경조휴가</div>
            <div className="mt-1.5 flex items-baseline gap-1.5">
              <span className="font-mono text-2xl font-bold tabular text-slate-800">{balance.condolenceUsed}</span>
              <span className="text-xs text-slate-500">일 사용</span>
            </div>
            <div className="mt-2 text-[11px] text-slate-500">월차·여름휴가에서 차감하지 않음</div>
          </div>
        </div>
      )}

      <Panel title="휴가 사용 등록" padded>
        {!canApprove && (
          <p className="mb-3 text-[13px] text-slate-700">이 직원의 휴가 승인 권한이 없어 등록·취소할 수 없습니다. 파트장에게 요청해주세요.</p>
        )}
        <form onSubmit={handleUse} className="flex flex-wrap items-center gap-2">
          <select className={inputClass} value={leaveType} onChange={e => setLeaveType(e.target.value as LeaveType)} aria-label="휴가 종류">
            <option value="MONTHLY">월차</option>
            <option value="SUMMER">여름휴가</option>
          </select>
          <input type="date" className={inputClass} value={usedOn} onChange={e => setUsedOn(e.target.value)} aria-label="사용일" />
          <Button type="submit" disabled={working || !canApprove || !usedOn}>
            <Plus className="h-3.5 w-3.5" /> 사용 등록
          </Button>
        </form>

        <form onSubmit={handleCondolence} className="mt-3 flex flex-wrap items-center gap-2 border-t border-slate-100 pt-3">
          <select
            className={`${inputClass} w-72`}
            value={reason}
            onChange={e => setReason(e.target.value as CondolenceReason)}
            aria-label="경조사 사유"
          >
            {CONDOLENCE_REASONS.map(r => (
              <option key={r.code} value={r.code}>{r.label} ({r.days}일)</option>
            ))}
          </select>
          <label className="text-xs text-slate-500" htmlFor="occurredOn">발생일</label>
          <input id="occurredOn" type="date" className={inputClass} value={occurredOn} onChange={e => setOccurredOn(e.target.value)} />
          <label className="text-xs text-slate-500" htmlFor="startOn">사용 시작일</label>
          <input id="startOn" type="date" className={inputClass} value={startOn} onChange={e => setStartOn(e.target.value)} />
          <Button type="submit" variant="ghost" disabled={working || !canApprove || !occurredOn || !startOn}>
            <Plus className="h-3.5 w-3.5" /> 경조휴가 등록
          </Button>
        </form>
        <p className="mt-2.5 text-xs text-slate-500">
          휴가는 1일 단위로만 등록합니다(반차 없음). 경조휴가는 사용 시작일부터 사유별 인정 일수만큼 영업일로 배정되며
          주말·공휴일은 일수에 넣지 않습니다.
        </p>
      </Panel>

      <Panel title="결근 등록" padded>
        <form onSubmit={handleAbsence} className="flex flex-wrap items-center gap-2">
          <input type="date" className={inputClass} value={absentOn} onChange={e => setAbsentOn(e.target.value)} aria-label="결근일" />
          <Button type="submit" variant="crit" disabled={working || !absentOn}>
            <Plus className="h-3.5 w-3.5" /> 결근 등록
          </Button>
          {absences.length > 0 && (
            <span className="ml-1 text-xs text-slate-500">
              등록된 결근 {absences.length}일:
              {absences.slice(0, 6).map(a => (
                <button
                  key={a.id}
                  type="button"
                  title="결근 취소"
                  disabled={working}
                  onClick={() => run(() => leaveApi.removeAbsence(workerId, a.absentOn), '결근 취소에 실패했습니다.')}
                  className="ml-1.5 inline-flex items-center gap-1 rounded-lg bg-rose-50 px-2 py-0.5 font-mono text-[11px] text-rose-700 transition-colors hover:bg-rose-100 disabled:opacity-40"
                >
                  {format(parseISO(a.absentOn), 'MM-dd')}
                  <X className="h-3 w-3" />
                </button>
              ))}
              {absences.length > 6 && <span className="ml-1.5">외 {absences.length - 6}일</span>}
            </span>
          )}
        </form>
        <p className="mt-2.5 text-xs text-slate-500">
          결근은 기록으로만 남습니다 — 월차 부여에는 영향을 주지 않습니다(만근 조건 없음).
        </p>
      </Panel>

      <LeavePinPanel workerId={workerId} />

      <Panel title="입사일·퇴사일" padded>
        <div className="flex flex-wrap items-center gap-2">
          <label className="text-xs text-slate-500" htmlFor="joinedOn">입사일</label>
          <input id="joinedOn" type="date" className={inputClass} value={joinedOn} onChange={e => setJoinedOn(e.target.value)} />
          <label className="text-xs text-slate-500" htmlFor="resignedOn">퇴사일</label>
          <input id="resignedOn" type="date" className={inputClass} value={resignedOn} onChange={e => setResignedOn(e.target.value)} />
          <Button variant="ghost" onClick={handleProfile} disabled={working || !joinedOn}>
            저장
          </Button>
          {member?.resignedOn && (
            <Button
              variant="ghost"
              onClick={() => { setResignedOn(''); run(() => leaveApi.setProfile(workerId, member.joinedOn as string, null), '퇴사일 해제에 실패했습니다.'); }}
              disabled={working}
            >
              재직으로 되돌리기
            </Button>
          )}
        </div>
        <p className="mt-2.5 text-xs text-slate-500">
          입사일이 있어야 휴가가 부여되며, 재직 중이면 퇴사일은 비워 둡니다. 퇴사일 당일까지는 휴가를 쓸 수 있고 다음 날부터 남은 월차·여름휴가가 소멸합니다. 이름·사번은 기기를 등록할 때 정해집니다.
        </p>
      </Panel>

      <Panel title="사용 내역">
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-[13px]">
            <thead>
              <tr className="border-b border-slate-100 bg-slate-50 text-left text-[11px] font-semibold uppercase tracking-wide text-slate-500">
                <th className="whitespace-nowrap px-5 py-3">사용일</th>
                <th className="whitespace-nowrap px-5 py-3">종류</th>
                <th className="px-5 py-3">메모</th>
                <th className="w-16 whitespace-nowrap px-5 py-3 text-right">작업</th>
              </tr>
            </thead>
            <tbody>
              {history.usages.map(usage => (
                <tr key={usage.id} className="border-b border-slate-100 last:border-0 hover:bg-slate-50">
                  <td className="whitespace-nowrap px-5 py-3 font-mono text-xs text-slate-600">{day(usage.usedOn)}</td>
                  <td className="whitespace-nowrap px-5 py-3">
                    <span className={`rounded-full px-2 py-0.5 text-[11px] font-semibold ${
                      usage.type === 'CONDOLENCE' ? 'bg-slate-200 text-slate-700' : 'bg-brand-100 text-brand-700'
                    }`}>
                      {LEAVE_TYPE_LABEL[usage.type]}
                    </span>
                  </td>
                  <td className="px-5 py-3 text-slate-600">
                    {usage.note}
                    {usage.condolenceOccurredOn && (
                      <span className="ml-1.5 font-mono text-[11px] text-slate-500">
                        (발생 {format(parseISO(usage.condolenceOccurredOn), 'yyyy-MM-dd')})
                      </span>
                    )}
                  </td>
                  <td className="px-5 py-3 text-right">
                    <button
                      type="button"
                      title="사용 취소"
                      disabled={working || !canApprove}
                      onClick={() => run(() => leaveApi.cancel(workerId, usage.usedOn), '사용 취소에 실패했습니다.')}
                      className="inline-flex h-7 w-7 items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-rose-50 hover:text-rose-600 disabled:opacity-40"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </td>
                </tr>
              ))}
              {history.usages.length === 0 && (
                <tr>
                  <td colSpan={4} className="px-6 py-10 text-center text-sm text-slate-500">{year}년 사용 내역 없음</td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </Panel>

      <Panel title="부여·소멸 이력">
        <div className="overflow-x-auto">
          <table className="w-full border-collapse text-[13px]">
            <thead>
              <tr className="border-b border-slate-100 bg-slate-50 text-left text-[11px] font-semibold uppercase tracking-wide text-slate-500">
                <th className="whitespace-nowrap px-5 py-3">부여일</th>
                <th className="whitespace-nowrap px-5 py-3">종류</th>
                <th className="whitespace-nowrap px-5 py-3">대상월</th>
                <th className="whitespace-nowrap px-5 py-3">사용기한</th>
                <th className="whitespace-nowrap px-5 py-3">상태</th>
              </tr>
            </thead>
            <tbody>
              {history.grants.map(grant => (
                <tr key={grant.id} className="border-b border-slate-100 last:border-0 hover:bg-slate-50">
                  <td className="whitespace-nowrap px-5 py-3 font-mono text-xs text-slate-600">{day(grant.grantedOn)}</td>
                  <td className="whitespace-nowrap px-5 py-3 font-medium text-slate-800">{LEAVE_TYPE_LABEL[grant.type]}</td>
                  <td className="whitespace-nowrap px-5 py-3 font-mono text-xs text-slate-500">
                    {grant.targetMonth ? format(parseISO(grant.targetMonth), 'yyyy-MM') : '—'}
                  </td>
                  <td className="whitespace-nowrap px-5 py-3 font-mono text-xs text-slate-500">
                    {format(parseISO(grant.expiresOn), 'yyyy-MM-dd')}
                  </td>
                  <td className="whitespace-nowrap px-5 py-3">
                    {grant.status === 'AVAILABLE' && <StatusPill tone="ok">미사용</StatusPill>}
                    {grant.status === 'USED' && <span className="text-xs text-slate-500">사용</span>}
                    {grant.status === 'EXPIRED' && (
                      <StatusPill tone="crit">
                        소멸{grant.expiryReason ? ` · ${EXPIRY_LABEL[grant.expiryReason]}` : ''}
                      </StatusPill>
                    )}
                  </td>
                </tr>
              ))}
              {history.grants.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-6 py-10 text-center text-sm text-slate-500">
                    {year}년 부여 이력 없음 — 휴가관리 화면에서 부여·소멸 처리를 실행하세요.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </Panel>
    </div>
  );
}
