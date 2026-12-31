import { useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { authApi } from '../services/api';
import { AlertBanner, Button, inputClassLg } from '../components/dashboard';

export default function Login() {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const navigate = useNavigate();
  const expired = (useLocation().state as { expired?: boolean } | null)?.expired === true;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setError('');
    try {
      await authApi.login(username, password);
      navigate('/admin/employees', { replace: true });
    } catch (err: any) {
      setError(err?.response?.data?.message || '서버에 연결할 수 없습니다. 잠시 후 다시 시도해주세요.');
      setLoading(false);
    }
  };

  return (
    <div className="relative flex min-h-screen items-center justify-center bg-white px-4">
      <form
        onSubmit={handleSubmit}
        className="flex w-full max-w-sm flex-col gap-3"
      >
        <span className="text-[15px] font-bold text-slate-500">업무관리</span>
        <h1 className="mb-5 font-display text-[40px] font-bold leading-tight tracking-tight text-slate-900">관리자 로그인</h1>

        {expired && !error && (
          <p className="rounded-xl bg-amber-50 px-3.5 py-2.5 text-[13px] text-amber-700">
            일정 시간 동안 활동이 없어 자동 로그아웃되었습니다. 다시 로그인해 주세요.
          </p>
        )}

        <input
          className={inputClassLg}
          placeholder="아이디 (AA는 사번)"
          value={username}
          onChange={e => setUsername(e.target.value)}
          autoFocus
        />
        <input
          className={inputClassLg}
          type="password"
          placeholder="비밀번호"
          value={password}
          onChange={e => setPassword(e.target.value)}
        />

        {error && <AlertBanner>{error}</AlertBanner>}

        <Button type="submit" size="lg" disabled={loading} className="mt-1.5 w-full">
          {loading ? '확인 중...' : '로그인'}
        </Button>
      </form>
    </div>
  );
}
