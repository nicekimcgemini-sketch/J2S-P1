import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { Activity, CalendarPlus, QrCode } from 'lucide-react';
import { qrApi } from '../services/api';
import { AutumnLeaves } from '../components/decor';

const KEEP_WARM_INTERVAL = 5 * 60_000;

const ACTIONS = [
  {
    to: '/qr/check',
    icon: QrCode,
    label: '출근',
    hint: '퇴근할 때도 여기를 누르세요',
    circle: 'bg-brand-600 hover:bg-brand-700 focus-visible:ring-brand-300',
  },
  {
    to: '/qr/leave',
    icon: CalendarPlus,
    label: '휴가 등록',
    hint: '사번과 PIN으로 본인 확인 후 신청',
    circle: 'bg-emerald-600 hover:bg-emerald-700 focus-visible:ring-emerald-300',
  },
];

/** 현장 PC 첫 화면 — 출근(QR)과 휴가 등록 중에 고른다 */
export default function KioskHome() {
  // 백엔드는 요청이 없으면 꺼졌다가 다시 켜지는 데 20초쯤 걸린다. 버튼을 눌렀을 때 기다리지 않도록 가끔 깨워 둔다.
  useEffect(() => {
    const wake = () => { qrApi.status('keep-warm').catch(() => undefined); };
    wake();
    const timer = setInterval(wake, KEEP_WARM_INTERVAL);
    return () => clearInterval(timer);
  }, []);

  return (
    <div className="relative flex min-h-screen flex-col items-center justify-center gap-10 overflow-hidden bg-slate-100 px-4 py-10">
      <AutumnLeaves
        leaves={[
          { top: '-4%', right: '-3%', size: 190, rotate: 14, color: 'text-brand-300', opacity: 0.5 },
          { top: '10%', left: '6%', size: 54, rotate: -20, color: 'text-amber-300', opacity: 0.55 },
          { bottom: '-5%', left: '-4%', size: 170, rotate: -12, color: 'text-brand-400', opacity: 0.45 },
          { bottom: '16%', right: '8%', size: 50, rotate: 28, color: 'text-rose-300', opacity: 0.5 },
        ]}
      />
      <div className="relative flex flex-col items-center gap-2 text-center">
        <span className="flex items-center gap-2 text-[13px] font-medium text-slate-500">
          <Activity className="h-4 w-4 text-brand-600" strokeWidth={2} />
          업무관리
        </span>
        <h1 className="font-display text-3xl font-bold text-slate-900">무엇을 하시겠어요?</h1>
      </div>

      <div className="relative flex flex-wrap items-start justify-center gap-8 sm:gap-14">
        {ACTIONS.map(({ to, icon: Icon, label, hint, circle }) => (
          <div key={to} className="flex w-56 flex-col items-center gap-4 text-center">
            <Link
              to={to}
              className={`flex h-52 w-52 flex-col items-center justify-center gap-3 rounded-full text-white shadow-lg shadow-slate-900/10 outline-none transition-colors focus-visible:ring-4 ${circle}`}
            >
              <Icon className="h-14 w-14" strokeWidth={1.75} />
              <span className="text-2xl font-bold">{label}</span>
            </Link>
            <p className="text-[13.5px] text-slate-600">{hint}</p>
          </div>
        ))}
      </div>
    </div>
  );
}
