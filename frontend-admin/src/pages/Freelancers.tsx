import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';
import { ChevronLeft, ChevronRight, ChevronRight as Arrow, Plus, RefreshCw, Trash2 } from 'lucide-react';
import { LeaveBalance, freelanceApi } from '../services/api';
import { AlertBanner, Button, LoadingRow, PageHeader, Panel, inputClass } from '../components/dashboard';

const today = () => format(new Date(), 'yyyy-MM-dd');

/** 발생 / 사용 / 소멸 / 잔여를 한 셀에 묶어 컬럼 수를 줄인다 */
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

export default function Freelancers() {
  const [year, setYear] = useState(new Date().getFullYear());
  const [balances, setBalances] = useState<LeaveBalance[]>([]);
  const [loading, setLoading] = useState(true);
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const [name, setName] = useState('');
  const [joinedOn, setJoinedOn] = useState('');
  const [resignedOn, setResignedOn] = useState('');
  const [asOf, setAsOf] = useState(today());

  const load = async (targetYear = year) => {
    setLoading(true);
    try {
      setBalances(await freelanceApi.getBalances(targetYear));
    } catch (err: any) {
      setError(err?.response?.data?.message || '조회에 실패했습니다.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => { load(year); }, [year]);

  const handleAdd = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim() || !joinedOn) return;
    setWorking(true);
    setError('');
    setNotice('');
    try {
      await freelanceApi.create(name.trim(), joinedOn, resignedOn || null);
      setName('');
      setJoinedOn('');
      setResignedOn('');
      await load();
    } catch (err: any) {
      setError(err?.response?.data?.message || '등록에 실패했습니다.');
    } finally {
      setWorking(false);
    }
  };

  const handleRemove = async (balance: LeaveBalance) => {
    if (!window.confirm(`${balance.name} 님의 휴가·결근 기록까지 모두 삭제합니다. 계속할까요?`)) return;
    setWorking(true);
    setError('');
    try {
      await freelanceApi.remove(balance.freelancerId);
      await load();
    } catch (err: any) {
      setError(err?.response?.data?.message || '삭제에 실패했습니다.');
    } finally {
      setWorking(false);
    }
  };

  const handleRun = async () => {
    setWorking(true);
    setError('');
    setNotice('');
    try {
      const result = await freelanceApi.runGrants(asOf || undefined);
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

  const active = balances.filter(b => !b.resignedOn).length;
  const remaining = balances.reduce((sum, b) => sum + b.monthly.remaining + b.summer.remaining, 0);

  return (
    <div className="flex flex-1 flex-col gap-5 p-7">
      <PageHeader
        title="프리랜서 휴가"
        sub={`${year}년 기준 · 인원 ${balances.length}명(재직 ${active}명) · 남은 월차·여름휴가 합계 ${remaining}일 — 모든 휴가는 1일 단위이며 경조휴가는 월차·여름휴가에서 차감하지 않습니다.`}
      />

      {error && <AlertBanner>{error}</AlertBanner>}
      {notice && (
        <div className="rounded-2xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-[13px] text-emerald-800">
          {notice}
        </div>
      )}

      <Panel title="인원 등록" padded>
        <form onSubmit={handleAdd} className="flex flex-wrap items-center gap-2">
          <input
            className={`${inputClass} w-44`}
            placeholder="이름"
            maxLength={50}
            value={name}
            onChange={e => setName(e.target.value)}
          />
          <label className="text-xs text-slate-500" htmlFor="joinedOn">입사일</label>
          <input id="joinedOn" type="date" className={inputClass} value={joinedOn} onChange={e => setJoinedOn(e.target.value)} />
          <label className="text-xs text-slate-500" htmlFor="resignedOn">퇴사일</label>
          <input id="resignedOn" type="date" className={inputClass} value={resignedOn} onChange={e => setResignedOn(e.target.value)} />
          <Button type="submit" disabled={working || !name.trim() || !joinedOn}>
            <Plus className="h-3.5 w-3.5" /> 추가
          </Button>
        </form>
        <p className="mt-2.5 text-xs text-slate-500">
          퇴사일은 비워 두면 재직 중으로 봅니다. 월 중간 입사자는 입사한 달을 빼고 다음 달 만근부터 월차가 생기고,
          1일이 휴일이라 그달 첫 영업일에 입사한 경우에는 1일 입사자로 봅니다.
        </p>
      </Panel>

      <Panel title="부여·소멸 처리" padded>
        <div className="flex flex-wrap items-center gap-2">
          <label className="text-xs text-slate-500" htmlFor="asOf">기준일</label>
          <input id="asOf" type="date" className={inputClass} value={asOf} onChange={e => setAsOf(e.target.value)} />
          <Button variant="ok" onClick={handleRun} disabled={working || !asOf}>
            <RefreshCw className="h-3.5 w-3.5" /> 실행
          </Button>
        </div>
        <p className="mt-2.5 text-xs text-slate-500">
          기준일까지의 월차(전월 만근분)와 여름휴가(1/1·4/1·7/1·10/1 재직분)를 부여하고, 사용기한이 지났거나
          퇴사일이 지난 미사용분을 소멸 처리합니다. 같은 날짜로 여러 번 실행해도 중복 부여되지 않습니다.
          <strong className="font-semibold text-slate-700">시행일은 2027-01-01</strong> 이라 그 이전 날짜로는 부여되지 않습니다.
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
                  <th className="w-20 whitespace-nowrap px-3.5 py-2.5 text-right">작업</th>
                </tr>
              </thead>
              <tbody>
                {balances.map(b => (
                  <tr key={b.freelancerId} className="border-b border-slate-100 last:border-0 hover:bg-slate-50">
                    <td className="px-3.5 py-2.5">
                      <div className="font-medium text-slate-800">{b.name}</div>
                      <div className="font-mono text-[11px] text-slate-500">
                        {format(parseISO(b.joinedOn), 'yyyy-MM-dd', { locale: ko })} 입사
                        {b.resignedOn && ` · ${format(parseISO(b.resignedOn), 'yyyy-MM-dd')} 퇴사`}
                      </div>
                    </td>
                    <td className="px-3.5 py-2.5"><BalanceCell {...b.monthly} /></td>
                    <td className="px-3.5 py-2.5"><BalanceCell {...b.summer} /></td>
                    <td className="px-3.5 py-2.5 text-right font-mono tabular text-slate-600">{b.condolenceUsed}일 사용</td>
                    <td className="px-3.5 py-2.5 text-right">
                      <Link
                        to={`/admin/freelancers/${b.freelancerId}`}
                        title="상세"
                        className="mr-1 inline-flex h-7 w-7 items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-brand-50 hover:text-brand-600"
                      >
                        <Arrow className="h-3.5 w-3.5" />
                      </Link>
                      <button
                        type="button"
                        title="삭제"
                        disabled={working}
                        onClick={() => handleRemove(b)}
                        className="inline-flex h-7 w-7 items-center justify-center rounded-lg text-slate-400 transition-colors hover:bg-rose-50 hover:text-rose-600 disabled:opacity-40"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </td>
                  </tr>
                ))}
                {balances.length === 0 && (
                  <tr>
                    <td colSpan={5} className="px-6 py-10 text-center text-sm text-slate-500">등록된 인원 없음</td>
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
