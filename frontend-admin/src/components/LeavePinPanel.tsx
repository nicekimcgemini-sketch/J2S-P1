import { useEffect, useState } from 'react';
import { KeyRound } from 'lucide-react';
import { LeavePinStatus, leaveApi } from '../services/api';
import { AlertBanner, Button, Panel } from './dashboard';

function describe(status: LeavePinStatus): string {
  if (!status.issued) return '아직 발급하지 않았습니다. 발급해야 현장 PC에서 휴가를 신청할 수 있습니다.';
  if (status.locked) return 'PIN을 여러 번 틀려 잠겨 있습니다. 10분 뒤 풀리며, 다시 발급하면 바로 풀립니다.';
  if (status.mustChange) return '임시 PIN을 발급했습니다. 직원이 아직 새 PIN으로 바꾸지 않았습니다.';
  return '직원이 본인 PIN을 쓰고 있습니다.';
}

/** 현장 PC 휴가 등록용 임시 PIN 발급·초기화 */
export default function LeavePinPanel({ workerId }: { workerId: number }) {
  const [status, setStatus] = useState<LeavePinStatus | null>(null);
  const [pin, setPin] = useState('');
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    setPin('');
    leaveApi.getPinStatus(workerId).then(setStatus).catch(() => setError('PIN 상태 조회에 실패했습니다.'));
  }, [workerId]);

  const issue = async () => {
    setWorking(true);
    setError('');
    try {
      setPin(await leaveApi.issuePin(workerId));
      setStatus({ issued: true, mustChange: true, locked: false });
    } catch (err: any) {
      setError(err?.response?.data?.message || 'PIN 발급에 실패했습니다.');
    } finally {
      setWorking(false);
    }
  };

  return (
    <Panel title="휴가 등록 PIN" padded>
      {error && <div className="mb-3"><AlertBanner>{error}</AlertBanner></div>}
      <div className="flex flex-wrap items-center gap-3">
        <Button onClick={issue} disabled={working || !status}>
          <KeyRound className="h-3.5 w-3.5" /> {status?.issued ? 'PIN 초기화' : '임시 PIN 발급'}
        </Button>
        {pin && (
          <span role="status" className="rounded-xl border border-amber-200 bg-amber-50 px-3 py-1.5 text-[13px] text-amber-800">
            임시 PIN <strong className="ml-1 font-mono text-base tracking-widest">{pin}</strong>
            <span className="ml-2">이 화면을 벗어나면 다시 볼 수 없습니다. 본인에게 직접 알려주세요.</span>
          </span>
        )}
      </div>
      {status && <p className="mt-2.5 text-xs text-slate-500">{describe(status)}</p>}
    </Panel>
  );
}
