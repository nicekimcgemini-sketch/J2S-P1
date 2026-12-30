import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';
import { ChevronLeft, ChevronRight, RefreshCw, ScrollText } from 'lucide-react';
import { LeaveBalance, LeaveMember, leaveApi } from '../services/api';
import { LEAVE_EFFECTIVE_FROM, LEAVE_RULES } from '../services/leaveRules';
import { AlertBanner, Button, LoadingRow, PageHeader, Panel, inputClass } from '../components/dashboard';
import LeaveRequestPanel from '../components/LeaveRequestPanel';

const today = () => format(new Date(), 'yyyy-MM-dd');

/** 잔여를 주 수치로, 발생·사용·소멸은 보조 텍스트로 한 셀에 묶는다 */
function BalanceCell({ granted, used, expired, remaining }: LeaveBalance['monthly']) {
  return (
    <div className="flex items-baseline gap-2">
      <span className="font-mono text-[15px] font-semibold tabular text-emerald-700">{remaining}</span>
      <span className="font-mono text-[11px] tabular text-slate-500">
        발생 {granted} · 사용 {used}
        {expired > 0 && <span className="text-rose-600"> · 소멸 {expired}</span>}
      </span>
    </div>
  );
}

export default function LeaveManagement() {
  const [year, setYear] = useState(new Date().getFullYear());
  const [members, setMembers] = useState<LeaveMember[]>([]);
  const [balances, setBalances] = useState<LeaveBalance[]>([]);
  const [loading, setLoading] = useState(true);
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [asOf, setAsOf] = useState(today());
  const [joinedDrafts, setJoinedDrafts] = useState<Record<number, string>>({});

  const load = async (targetYear = year) => {
    setLoading(true);
    try {
      const [memberList, balanceList] = await Promise.all([
        leaveApi.getMembers(),
        leaveApi.getBalances(targetYear),
      ]);
      setMembers(memberList);
      setBalances(balanceList);
    } catch (err: any) {
      setError(err?.response?.data?.message || '조회에 실패했습니다.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { load(year); }, [year]);

  const run = async (action: () => Promise<unknown>, fallback: string) => {
    setWorking(true);
    setError('');
    setNotice('');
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

  const handleSetJoinedOn = async (member: LeaveMember) => {
    const joinedOn = joinedDrafts[member.id];
    if (!joinedOn) return;
    if (await run(() => leaveApi.setProfile(member.id, joinedOn, null), '입사일 저장에 실패했습니다.')) {
      setJoinedDrafts(drafts => {
        const next = { ...drafts };
        delete next[member.id];
        return next;
      });
    }
  };

  const handleRun = async () => {
    setWorking(true);
    setError('');
    setNotice('');
    try {
      const result = await leaveApi.runGrants(asOf || undefined);
      const granted = result.monthlyGranted + result.summerGranted;
      const expired = result.expiredByYearEnd + result.expiredByResignation;
      setNotice(
        granted === 0 && expired === 0
          ? `${result.asOf} 기준으로 새로 부여하거나 소멸시킬 휴가가 없습니다.`
          : `${result.asOf} 기준 — 월차 ${result.monthlyGranted}일, 여름휴가 ${result.summerGranted}일 부여 / ` +
            `기한 경과 ${result.expiredByYearEnd}일, 퇴사 ${result.expiredByResignation}일 소멸.`
      );
      await load();
    } catch (err: any) {
      setError(err?.response?.data?.message || '부여 처리에 실패했습니다.');
    } finally {
      setWorking(false);
    }
  };

  const pending = members.filter(member => !member.joinedOn);
  const active = balances.filter(balance => !balance.resignedOn).length;
  const remaining = balances.reduce((sum, b) => sum + b.monthly.remaining + b.summer.remaining, 0);

  return (
    <div className="flex flex-1 flex-col gap-5 p-7">
      <PageHeader
        title="휴가관리"
        sub={`직원관리에 등록된 직원 ${members.length}명 중 휴가 대상 ${balances.length}명(재직 ${active}명) · ${year}년 남은 월차·여름휴가 합계 ${remaining}일`}
      />

      {error && <AlertBanner>{error}</AlertBanner>}
      {notice && (
        <div className="rounded-2xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-[13px] text-emerald-800">
          {notice}
        </div>
      )}

      <LeaveRequestPanel onChanged={() => load()} />

      <Panel
        title="휴가 규칙"
        actions={
          <span className="flex items-center gap-1.5 font-mono text-[11px] text-slate-500">
            <ScrollText className="h-3.5 w-3.5" strokeWidth={2} />
            시행일 {LEAVE_EFFECTIVE_FROM}
          </span>
        }
        padded
      >
        <ul className="grid gap-x-8 gap-y-1.5 text-[13px] leading-relaxed text-slate-700 md:grid-cols-2">
          {LEAVE_RULES.map(rule => (
            <li key={rule} className="flex gap-2">
              <span aria-hidden="true" className="mt-[7px] h-1 w-1 flex-none rounded-full bg-brand-500" />
              <span>{rule}</span>
            </li>
          ))}
        </ul>
        <p className="mt-3 border-t border-slate-100 pt-2.5 text-xs text-slate-500">
          이 목록은 검증 하네스의 기준 파일(<code className="font-mono">scripts/leave-rules.json</code>)을 그대로 읽어
          보여줍니다. 규칙을 바꾸려면 그 파일을 고치고 하네스를 통과시켜야 하므로, 화면과 실제 계산이 어긋나지 않습니다.
        </p>
      </Panel>

      {pending.length > 0 && (
        <Panel title={`입사일 미입력 ${pending.length}명`} padded>
          <p className="mb-3 text-xs text-slate-500">
            기기는 등록됐지만 입사일이 없어 아직 휴가 대상이 아닙니다. 입사일을 채우면 다음 부여 처리부터 월차·여름휴가가 쌓입니다.
          </p>
          <div className="flex flex-col gap-2">
            {pending.map(member => (
              <div key={member.id} className="flex flex-wrap items-center gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2">
                <span className="min-w-28 text-[13px] font-medium text-slate-800">{member.name}</span>
                <span className="min-w-20 font-mono text-[11px] text-slate-500">{member.employeeNo}</span>
                <input
                  type="date"
                  className={inputClass}
                  aria-label={`${member.name} 입사일`}
                  value={joinedDrafts[member.id] ?? ''}
                  onChange={e => setJoinedDrafts(drafts => ({ ...drafts, [member.id]: e.target.value }))}
                />
                <Button
                  size="sm"
                  disabled={working || !joinedDrafts[member.id]}
                  onClick={() => handleSetJoinedOn(member)}
                >
                  입사일 저장
                </Button>
              </div>
            ))}
          </div>
        </Panel>
      )}

      <Panel title="부여·소멸 처리" padded>
        <div className="flex flex-wrap items-center gap-2">
          <label className="text-xs text-slate-500" htmlFor="asOf">기준일</label>
          <input id="asOf" type="date" className={inputClass} value={asOf} onChange={e => setAsOf(e.target.value)} />
          <Button variant="ok" onClick={handleRun} disabled={working || !asOf}>
            <RefreshCw className="h-3.5 w-3.5" /> 실행
          </Button>
        </div>
        <p className="mt-2.5 text-xs text-slate-500">
          기준일까지의 월차(전월 재직분)와 여름휴가(1/1·4/1·7/1·10/1 재직분)를 부여하고, 사용기한이 지났거나
          퇴사일이 지난 미사용분을 소멸 처리합니다. 같은 날짜로 여러 번 실행해도 중복 부여되지 않습니다.
        </p>
      </Panel>

      <Panel
        title="개인별 현황"
        actions={
          <div className="flex items-center gap-1">
            <Button variant="ghost" size="sm" onClick={() => setYear(y => y - 1)} title="이전 해">
              <ChevronLeft className="h-3.5 w-3.5" />
            </Button>
            <span className="w-16 text-center text-[13px] font-bold tabular text-slate-700">{year}년</span>
            <Button variant="ghost" size="sm" onClick={() => setYear(y => y + 1)} title="다음 해">
              <ChevronRight className="h-3.5 w-3.5" />
            </Button>
          </div>
        }
      >
        {loading ? (
          <LoadingRow />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full border-collapse text-[13px]">
              <thead>
                <tr className="border-b border-slate-100 bg-slate-50 text-left text-[11px] font-semibold uppercase tracking-wide text-slate-500">
                  <th className="whitespace-nowrap px-3.5 py-2.5">인원</th>
                  <th className="whitespace-nowrap px-3.5 py-2.5">월차 (잔여)</th>
                  <th className="whitespace-nowrap px-3.5 py-2.5">여름휴가 (잔여)</th>
                  <th className="whitespace-nowrap px-3.5 py-2.5 text-right">경조휴가</th>
                  <th className="w-16 whitespace-nowrap px-3.5 py-2.5 text-right">상세</th>
                </tr>
              </thead>
              <tbody>
                {balances.map(balance => (
                  <tr key={balance.workerId} className="border-b border-slate-100 last:border-0 hover:bg-slate-50">
                    <td className="px-3.5 py-2.5">
                      <div className="font-medium text-slate-800">
                        {balance.name}
                        <span className="ml-1.5 font-mono text-[11px] font-normal text-slate-500">{balance.employeeNo}</span>
                      </div>
                      <div className="font-mono text-[11px] text-slate-500">
                        {format(parseISO(balance.joinedOn), 'yyyy-MM-dd', { locale: ko })} 입사
                        {balance.resignedOn && ` · ${format(parseISO(balance.resignedOn), 'yyyy-MM-dd')} 퇴사`}
                      </div>
                    </td>
                    <td className="px-3.5 py-2.5"><BalanceCell {...balance.monthly} /></td>
                    <td className="px-3.5 py-2.5"><BalanceCell {...balance.summer} /></td>
                    <td className="px-3.5 py-2.5 text-right font-mono tabular text-slate-600">{balance.condolenceUsed}일 사용</td>
                    <td className="px-3.5 py-2.5 text-right">
                      <Link
                        to={`/admin/employees/${balance.workerId}`}
                        title="직원 상세"
                        className="inline-flex h-7 w-7 items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-brand-50 hover:text-brand-600"
                      >
                        <ChevronRight className="h-3.5 w-3.5" />
                      </Link>
                    </td>
                  </tr>
                ))}
                {balances.length === 0 && (
                  <tr>
                    <td colSpan={5} className="px-6 py-10 text-center text-sm text-slate-500">
                      휴가 대상자 없음 — 직원관리에서 직원의 기기를 승인한 뒤 위에서 입사일을 채워주세요.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        )}
      </Panel>
    </div>
  );
}
