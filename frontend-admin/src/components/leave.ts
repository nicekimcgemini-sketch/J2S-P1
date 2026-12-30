import { format, parseISO } from 'date-fns';
import { ko } from 'date-fns/locale';
import type { LeaveRequestItem, LeaveType } from '../services/api';

export const LEAVE_TYPE_LABEL: Record<LeaveType, string> = {
  MONTHLY: '월차',
  SUMMER: '여름휴가',
  CONDOLENCE: '경조휴가',
};

/** 신청 기간 — 하루면 날짜만, 여러 날이면 "시작 ~ 끝 (n일)" */
export function leavePeriod({ startOn, endOn, days }: Pick<LeaveRequestItem, 'startOn' | 'endOn' | 'days'>): string {
  const label = (iso: string) => format(parseISO(iso), 'yyyy-MM-dd (EEE)', { locale: ko });
  return days === 1 ? label(startOn) : `${label(startOn)} ~ ${label(endOn)} (${days}일)`;
}
