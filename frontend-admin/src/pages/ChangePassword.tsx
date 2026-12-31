import { useState } from 'react';
import { authApi } from '../services/api';
import { AlertBanner, Button, inputClassLg } from '../components/dashboard';

/** AA 비밀번호 변경. 임시 비밀번호로 로그인했으면 이 화면을 마쳐야 다른 화면을 쓸 수 있다 */
export default function ChangePassword({ forced, onDone, onCancel }: {
  forced: boolean; onDone: () => void; onCancel: () => void;
}) {
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [confirm, setConfirm] = useState('');
  const [working, setWorking] = useState(false);
  const [error, setError] = useState('');

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (next !== confirm) {
      setError('두 번 입력한 새 비밀번호가 서로 다릅니다.');
      return;
    }
    setWorking(true);
    setError('');
    try {
      await authApi.changePassword(current, next);
      onDone();
    } catch (err: any) {
      setError(err?.response?.data?.message || '비밀번호 변경에 실패했습니다.');
      setWorking(false);
    }
  };

  const field = (id: string, label: string, value: string, onChange: (v: string) => void, autoComplete: string) => (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-[13px] font-semibold text-slate-700">{label}</label>
      <input id={id} type="password" autoComplete={autoComplete} className={inputClassLg} value={value} onChange={e => onChange(e.target.value)} />
    </div>
  );

  return (
    <div className="flex min-h-screen items-center justify-center bg-white px-4">
      <form onSubmit={submit} className="flex w-full max-w-sm flex-col gap-4">
        <h1 className="font-display text-[38px] font-bold leading-tight tracking-tight text-slate-900">
          {forced ? '새 비밀번호 정하기' : '비밀번호 변경'}
        </h1>
        <p className="text-[14px] text-slate-500">글자와 숫자를 섞어 10자 이상으로 정해주세요.</p>
        {error && <AlertBanner>{error}</AlertBanner>}
        {field('currentPassword', forced ? '임시 비밀번호' : '현재 비밀번호', current, setCurrent, 'current-password')}
        {field('newPassword', '새 비밀번호', next, setNext, 'new-password')}
        {field('confirmPassword', '새 비밀번호 다시 입력', confirm, setConfirm, 'new-password')}
        <Button type="submit" size="lg" disabled={working || !current || !next || !confirm}>
          {working ? '저장 중...' : '저장'}
        </Button>
        <Button size="lg" variant="ghost" type="button" onClick={onCancel}>{forced ? '로그아웃' : '취소'}</Button>
      </form>
    </div>
  );
}
