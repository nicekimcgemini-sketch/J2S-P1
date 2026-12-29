/**
 * 휴가 규칙을 하네스의 기준 파일에서 읽어온다.
 *
 * 화면에 규칙을 다시 적어 두면 기준과 어긋나므로 `scripts/leave-rules.json` 의 내용을 그대로 쓴다.
 * 다만 프론트 컨테이너의 Docker 빌드 컨텍스트가 `frontend-admin/` 이라 `scripts/` 가 들어가지
 * 않으므로, 같은 내용의 사본(`leave-rules.generated.json`)을 import 한다. 사본이 기준 파일과
 * 어긋나면 하네스의 '휴가 규칙 기준' 단계가 막는다 — 규칙을 고친 뒤에는
 * `node scripts/check-leave-rules.mjs --sync` 로 사본을 맞춘다.
 *
 * 같은 기준 파일을 backend 의 LeaveRulesSpecTest 가 읽어 실제 동작과 대조한다.
 */
import spec from './leave-rules.generated.json';
import type { CondolenceReason } from './api';

export interface CondolenceReasonSpec {
  code: CondolenceReason;
  label: string;
  days: number;
}

/** 화면에 그대로 보여줄 규칙 문장 */
export const LEAVE_RULES: string[] = spec.rules;

/** 이 날짜보다 앞선 부여일은 건너뛴다 */
export const LEAVE_EFFECTIVE_FROM: string = spec.effectiveFrom;

export const CONDOLENCE_REASONS = spec.condolenceReasons as CondolenceReasonSpec[];

export const CONDOLENCE_LABELS: Record<string, string> = Object.fromEntries(
  CONDOLENCE_REASONS.map(reason => [reason.code, reason.label]),
);
