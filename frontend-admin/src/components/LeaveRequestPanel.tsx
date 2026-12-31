import { useCallback, useEffect, useState } from 'react';
import { useOutletContext } from 'react-router-dom';
import { Check, X } from 'lucide-react';
import { AdminSession, LeaveRequestItem, leaveApi } from '../services/api';
import { CONDOLENCE_LABELS } from '../services/leaveRules';
import { AlertBanner, Button, Panel, inputClass } from './dashboard';
import { LEAVE_TYPE_LABEL, leavePeriod } from './leave';

/** 직원이 현장 PC에서 낸 휴가 신청의 승인·반려. 승인하면 onChanged 로 현황을 다시 읽게 한다 */
export default function LeaveRequestPanel({ onChanged }: { onChanged: () => void }) {
  const { role } = useOutletContext<AdminSession>();
  const [requests, setRequests] = useState<LeaveRequestItem[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');
  const [rejecting, setRejecting] = useState<number | null>(null);
  const [reason, setReason] = useState('');

  const load = useCallback(async () => {
    try {
      setRequests(await leaveApi.getPendingRequests());
      setLoaded(true);
    } catch (err: any) {
      setError(err?.response?.data?.message || '휴가 신청 조회에 실패했습니다.');
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const run = async (action: () => Promise<unknown>) => {
    setWorking(true);
    setError('');
    try {
      await action();
      setRejecting(null);
      setReason('');
      onChanged();
    } catch (err: any) {
      setError(err?.response?.data?.message || '처리에 실패했습니다.');
    } finally {
      await load();   // 다른 관리자가 먼저 처리했을 수도 있어 실패해도 다시 읽는다
      setWorking(false);
    }
  };

  return (
    <Panel title={loaded ? `승인 대기 ${requests.length}건` : '승인 대기'}>
      {error && <div className="p-3"><AlertBanner>{error}</AlertBanner></div>}
      {requests.length === 0 && loaded && (
        <p className="px-4 py-5 text-center text-[13px] text-slate-500">{role === 'AA' ? '내가 승인을 맡은 직원의 대기 중인 신청이 없습니다.' : '승인을 기다리는 휴가 신청이 없습니다.'}</p>
      )}
      <ul>
        {requests.map(r => (
          <li key={r.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 border-b border-slate-100 px-4 py-3 text-[13px] last:border-0">
            <span className="min-w-32 font-medium text-slate-800">
              {r.workerName}
              <span className="ml-1.5 font-mono text-[11px] font-normal text-slate-500">{r.employeeNo}</span>
            </span>
            <span className="font-semibold text-brand-700">{LEAVE_TYPE_LABEL[r.type]}</span>
            <span className="font-mono text-xs text-slate-700">{leavePeriod(r)}</span>
            <span className="flex-1 text-slate-600">
              {[r.reason && `${CONDOLENCE_LABELS[r.reason]} (발생 ${r.occurredOn})`, r.note].filter(Boolean).join(' · ')}
            </span>
            {rejecting === r.id ? (
              <form
                className="flex items-center gap-2"
                onSubmit={e => { e.preventDefault(); run(() => leaveApi.rejectRequest(r.id, reason.trim())); }}
              >
                <input
                  autoFocus
                  className={`${inputClass} w-56`}
                  placeholder="반려 사유 (직원에게 보입니다)"
                  aria-label="반려 사유"
                  maxLength={200}
                  value={reason}
                  onChange={e => setReason(e.target.value)}
                />
                <Button type="submit" size="sm" variant="crit" disabled={working || !reason.trim()}>반려</Button>
                <Button size="sm" variant="ghost" onClick={() => { setRejecting(null); setReason(''); }}>닫기</Button>
              </form>
            ) : (
              <span className="flex items-center gap-2">
                <Button size="sm" variant="ok" disabled={working} onClick={() => run(() => leaveApi.approveRequest(r.id))}>
                  <Check className="h-3.5 w-3.5" /> 승인
                </Button>
                <Button size="sm" variant="ghost" disabled={working} onClick={() => { setRejecting(r.id); setReason(''); }}>
                  <X className="h-3.5 w-3.5" /> 반려
                </Button>
              </span>
            )}
          </li>
        ))}
      </ul>
    </Panel>
  );
}
