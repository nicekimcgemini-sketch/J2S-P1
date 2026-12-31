import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, CalendarPlus, QrCode } from 'lucide-react';
import { qrApi } from '../services/api';

const KEEP_WARM_INTERVAL = 5 * 60_000;

const ACTIONS = [
  {
    to: '/qr/check',
    icon: QrCode,
    label: '출근',
    hint: '퇴근할 때도 여기를 누르세요',
    tile: 'bg-point-blue text-white',
  },
  {
    to: '/qr/leave',
    icon: CalendarPlus,
    label: '휴가 등록',
    hint: '사번과 PIN으로 본인 확인 후 신청',
    tile: 'bg-point-orange text-black',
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
    <div className="flex min-h-screen flex-col bg-white px-6 py-10 sm:px-12">
      <span className="font-display text-[22px] font-extrabold tracking-tight text-slate-900">업무관리</span>

      <div className="mx-auto flex w-full max-w-6xl flex-1 flex-col justify-center gap-12 py-10 lg:flex-row lg:items-center lg:justify-between">
        <h1 className="font-display text-5xl font-bold leading-[1.2] tracking-tight text-slate-900 lg:text-6xl">
          무엇을<br />하시겠어요?
        </h1>

        <div className="flex w-full flex-wrap gap-6 sm:w-auto">
          {ACTIONS.map(({ to, icon: Icon, label, hint, tile }) => (
            <Link
              key={to}
              to={to}
              className={`group flex aspect-[1.586] w-full flex-col justify-between rounded-2xl p-6 sm:aspect-[5/8] sm:w-64 sm:p-7 outline-none transition-transform hover:-translate-y-1.5 focus-visible:ring-4 focus-visible:ring-slate-900 focus-visible:ring-offset-4 motion-reduce:transform-none ${tile}`}
            >
              <Icon className="h-16 w-16 sm:h-24 sm:w-24" strokeWidth={1.5} />
              <span className="flex flex-col gap-2">
                <span className="flex items-center justify-between text-[34px] font-bold leading-none tracking-tight">
                  {label}
                  <ArrowRight className="h-7 w-7 transition-transform group-hover:translate-x-1 motion-reduce:transform-none" strokeWidth={2.25} />
                </span>
                <span className="break-keep text-[14.5px] font-medium leading-snug">{hint}</span>
              </span>
            </Link>
          ))}
        </div>
      </div>
    </div>
  );
}
