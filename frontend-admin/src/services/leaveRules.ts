/**
 * 휴가 규칙을 하네스의 기준 파일에서 그대로 읽어온다.
 *
 * 화면에 규칙을 다시 적어 두면 기준과 어긋나므로 `scripts/leave-rules.json` 을 직접 import 한다.
 * 같은 파일을 backend 의 LeaveRulesSpecTest 가 읽어 실제 동작과 대조하고,
 * `scripts/check-leave-rules.mjs` 가 형식과 설정 일치를 확인한다.
 */
import spec from '../../../scripts/leave-rules.json';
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
