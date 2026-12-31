import { useCallback, useEffect, useState } from 'react';
import { KeyRound, UserMinus, UserPlus } from 'lucide-react';
import { AaMember, LeaveMember, aaApi, leaveApi } from '../services/api';
import { AlertBanner, Button, LoadingRow, PageHeader, Panel, StatusPill, inputClass } from '../components/dashboard';

const sameIds = (a: Set<number>, b: number[]) => a.size === b.length && b.every(id => a.has(id));
const messageOf = (err: any, fallback: string) => err?.response?.data?.message || fallback;

/** AA 한 명 — 휴가 승인을 맡길 AP 를 고르고 저장한다 */
function AaPanel({ aa, employees, working, onSave, onReset, onRevoke }: {
  aa: AaMember;
  /** AA 가 아닌 재직 직원 */
  employees: LeaveMember[];
  working: boolean;
  onSave: (workerIds: number[]) => void;
  onReset: () => void;
  onRevoke: () => void;
}) {
  const [selected, setSelected] = useState(new Set(aa.approvalWorkerIds));
  const [confirming, setConfirming] = useState(false);

  useEffect(() => { setSelected(new Set(aa.approvalWorkerIds)); }, [aa.approvalWorkerIds]);

  const toggle = (id: number) => setSelected(prev => {
    const next = new Set(prev);
    if (!next.delete(id)) next.add(id);
    return next;
  });
  const all = employees.length > 0 && employees.every(e => selected.has(e.id));

  return (
    <Panel
      title={
        <span className="flex flex-wrap items-center gap-2.5">
          {aa.name}
          <span className="font-mono text-[13px] font-normal text-slate-500">{aa.employeeNo}</span>
          {aa.locked && <StatusPill tone="crit">로그인 잠김</StatusPill>}
          {!aa.locked && aa.mustChangePassword && <StatusPill tone="warn">임시 비밀번호</StatusPill>}
        </span>
      }
      actions={
        confirming ? (
          <span className="flex flex-wrap items-center gap-2 text-[13px] text-slate-700">
            AA에서 해제할까요? 맡은 승인 권한도 사라집니다.
            <Button size="sm" variant="crit" disabled={working} onClick={onRevoke}>해제</Button>
            <Button size="sm" variant="ghost" onClick={() => setConfirming(false)}>취소</Button>
          </span>
        ) : (
          <span className="flex items-center gap-2">
            <Button size="sm" variant="ghost" disabled={working} onClick={onReset}>
              <KeyRound className="h-3.5 w-3.5" /> 비밀번호 초기화
            </Button>
            <Button size="sm" variant="ghost" disabled={working} onClick={() => setConfirming(true)}>
              <UserMinus className="h-3.5 w-3.5" /> AA 해제
            </Button>
          </span>
        )
      }
      padded
    >
      <fieldset disabled={working}>
        <legend className="mb-3 text-[13px] font-semibold text-slate-700">
          휴가 승인을 맡길 AP <span className="font-normal text-slate-500">{selected.size}명 선택</span>
        </legend>
        {employees.length === 0 ? (
          <p className="text-[13px] text-slate-500">맡길 수 있는 일반직원이 없습니다.</p>
        ) : (
          <>
            <label className="mb-2 flex w-fit cursor-pointer items-center gap-2 text-[13px] text-slate-600">
              <input
                type="checkbox"
                className="accent-brand-500"
                checked={all}
                onChange={() => setSelected(all ? new Set() : new Set(employees.map(e => e.id)))}
              />
              전체 선택
            </label>
            <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
              {employees.map(e => (
                <label
                  key={e.id}
                  className={`flex cursor-pointer items-center gap-2.5 rounded-xl border px-3.5 py-2.5 text-[13.5px] transition-colors ${
                    selected.has(e.id) ? 'border-slate-900' : 'border-slate-200 hover:border-slate-400'
                  }`}
                >
                  <input type="checkbox" className="accent-brand-500" checked={selected.has(e.id)} onChange={() => toggle(e.id)} />
                  <span className="font-medium text-slate-800">{e.name}</span>
                  <span className="font-mono text-[11.5px] text-slate-500">{e.employeeNo}</span>
                </label>
              ))}
            </div>
          </>
        )}
        <div className="mt-4">
          <Button disabled={working || sameIds(selected, aa.approvalWorkerIds)} onClick={() => onSave([...selected])}>
            승인 권한 저장
          </Button>
        </div>
      </fieldset>
    </Panel>
  );
}

/** 권한 관리 (파트장 전용) — AA 지정과 휴가 승인 권한 할당 */
export default function RoleManagement() {
  const [aas, setAas] = useState<AaMember[]>([]);
  const [members, setMembers] = useState<LeaveMember[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [issued, setIssued] = useState<{ name: string; employeeNo: string; password: string } | null>(null);
  const [candidate, setCandidate] = useState('');

  const load = useCallback(async () => {
    try {
      const [aaList, memberList] = await Promise.all([aaApi.getAll(), leaveApi.getMembers()]);
      setAas(aaList);
      setMembers(memberList);
      setLoaded(true);
    } catch (err) {
      setError(messageOf(err, '조회에 실패했습니다.'));
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const run = async (action: () => Promise<void>, fallback: string) => {
    setWorking(true);
    setError('');
    setNotice('');
    setIssued(null);
    try {
      await action();
      await load();
    } catch (err) {
      setError(messageOf(err, fallback));
    } finally {
      setWorking(false);
    }
  };

  const today = new Date().toLocaleDateString('sv-SE');
  const employees = members
    .filter(m => !aas.some(a => a.workerId === m.id) && !(m.resignedOn && m.resignedOn < today))
    .sort((a, b) => a.name.localeCompare(b.name, 'ko'));

  const designate = (e: React.FormEvent) => {
    e.preventDefault();
    const member = employees.find(m => m.id === Number(candidate));
    if (!member) return;
    run(async () => {
      const password = await aaApi.designate(member.id);
      setIssued({ name: member.name, employeeNo: member.employeeNo, password });
      setCandidate('');
    }, 'AA 지정에 실패했습니다.');
  };

  return (
    <div className="flex flex-1 flex-col gap-5 p-7">
      <PageHeader
        title="권한 관리"
        sub="AA는 사번으로 관리자 화면에 로그인해 권한 관리를 뺀 기능을 씁니다. 휴가 승인은 여기서 맡긴 직원만 할 수 있습니다."
      />

      {error && <AlertBanner>{error}</AlertBanner>}
      {notice && <p role="status" className="rounded-xl bg-emerald-50 px-3.5 py-2.5 text-[13px] text-emerald-800">{notice}</p>}
      {issued && (
        <div role="status" className="flex flex-col gap-1 rounded-2xl border-2 border-slate-900 px-5 py-4 text-[14px] text-slate-700">
          <span>
            {issued.name}님의 아이디 <strong className="font-mono text-slate-900">{issued.employeeNo}</strong>, 임시 비밀번호{' '}
            <strong className="select-all font-mono text-lg tracking-wide text-slate-900">{issued.password}</strong>
          </span>
          <span className="text-[13px] text-slate-500">
            이 화면을 벗어나면 다시 볼 수 없습니다. 본인에게 직접 알려주세요. 첫 로그인 때 새 비밀번호로 바꿉니다.
          </span>
        </div>
      )}

      {!loaded ? (
        !error && <LoadingRow />
      ) : (
        <>
          <Panel title="AA 지정" padded>
            <form onSubmit={designate} className="flex flex-wrap items-center gap-2">
              <select className={`${inputClass} w-60`} value={candidate} onChange={e => setCandidate(e.target.value)} aria-label="AA로 지정할 직원">
                <option value="">직원 선택</option>
                {employees.map(m => <option key={m.id} value={m.id}>{m.name} ({m.employeeNo})</option>)}
              </select>
              <Button type="submit" disabled={working || !candidate}>
                <UserPlus className="h-3.5 w-3.5" /> AA로 지정
              </Button>
            </form>
            <p className="mt-2.5 text-xs text-slate-500">
              직원관리에 등록된 직원만 지정할 수 있습니다. AA 본인의 휴가는 파트장만 승인합니다.
            </p>
          </Panel>

          {aas.length === 0 && (
            <p className="py-8 text-center text-sm text-slate-500">지정된 AA가 없습니다. 지금은 모든 휴가를 파트장이 승인합니다.</p>
          )}
          {aas.map(aa => (
            <AaPanel
              key={aa.workerId}
              aa={aa}
              employees={employees}
              working={working}
              onSave={ids => run(async () => {
                await aaApi.setApprovals(aa.workerId, ids);
                setNotice(`${aa.name}님에게 ${ids.length}명의 휴가 승인 권한을 맡겼습니다.`);
              }, '승인 권한 저장에 실패했습니다.')}
              onReset={() => run(async () => {
                const password = await aaApi.resetPassword(aa.workerId);
                setIssued({ name: aa.name, employeeNo: aa.employeeNo, password });
              }, '비밀번호 초기화에 실패했습니다.')}
              onRevoke={() => run(async () => {
                await aaApi.revoke(aa.workerId);
                setNotice(`${aa.name}님을 AA에서 해제했습니다.`);
              }, 'AA 해제에 실패했습니다.')}
            />
          ))}
        </>
      )}
    </div>
  );
}
