#!/usr/bin/env node
/**
 * 휴가 규칙 기준 점검. check.ps1 / check.sh 가 호출한다.
 *
 * scripts/leave-rules.json 이 규칙의 단일 출처이고, 실제 동작과의 대조는
 * backend 의 LeaveRulesSpecTest 가 이 파일을 읽어서 한다.
 * 여기서는 기준 파일 자체가 성한지와, 코드·설정과 어긋나지 않는지를 본다.
 *
 *   1. 기준 파일이 있고 JSON 으로 읽히는지
 *   2. rules / cases / leaveTypes / condolenceReasons 가 비어 있지 않고 사례 형식이 맞는지
 *   3. 시행일이 application.yml 의 기본값과 같은지 (다르면 배포된 동작과 기준이 갈린다)
 *   4. 기준을 대조하는 테스트가 아직 있고 이 파일을 읽고 있는지 (테스트만 지우면 고정이 풀린다)
 *   5. 관리자 화면이 쓰는 사본이 기준 파일과 같은지
 *
 * 5번이 필요한 이유: 프론트 컨테이너의 Docker 빌드 컨텍스트가 frontend-admin/ 이라 scripts/ 가
 * 들어가지 않는다. 그래서 화면은 같은 내용의 사본을 import 하고, 어긋나면 여기서 막는다.
 * 규칙을 고친 뒤에는 `node scripts/check-leave-rules.mjs --sync` 로 사본을 맞춘다.
 */

import { readFileSync, existsSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = join(dirname(fileURLToPath(import.meta.url)), '..');
const SPEC = join(repoRoot, 'scripts', 'leave-rules.json');
const YML = join(repoRoot, 'backend', 'src', 'main', 'resources', 'application.yml');
/** 관리자 화면이 import 하는 사본 (Docker 빌드 컨텍스트 안에 있어야 한다) */
const MIRROR = join(repoRoot, 'frontend-admin', 'src', 'services', 'leave-rules.generated.json');
const SYNC = process.argv.includes('--sync');

const SPEC_TEST = join(
  repoRoot, 'backend', 'src', 'test', 'java', 'com', 'j2s', 'attendance', 'service',
  'LeaveRulesSpecTest.java',
);

const problems = [];
const fail = (message) => problems.push(message);

// 1. 기준 파일
if (!existsSync(SPEC)) {
  console.error('[FAIL] 기준 파일이 없습니다: scripts/leave-rules.json');
  process.exit(1);
}

let spec;
try {
  spec = JSON.parse(readFileSync(SPEC, 'utf8'));
} catch (err) {
  console.error(`[FAIL] scripts/leave-rules.json 을 JSON 으로 읽지 못했습니다: ${err.message}`);
  process.exit(1);
}

// 2. 내용
const nonEmptyArray = (key) => Array.isArray(spec[key]) && spec[key].length > 0;

if (!nonEmptyArray('rules')) fail('rules 가 비어 있습니다 — 규칙 문장을 지우지 마세요.');
if (!nonEmptyArray('leaveTypes')) fail('leaveTypes 가 비어 있습니다.');
if (!nonEmptyArray('expirySamples')) fail('expirySamples 가 비어 있습니다.');
if (!nonEmptyArray('cases')) fail('cases 가 비어 있습니다 — 부여일 사례가 있어야 기준이 고정됩니다.');

if (!nonEmptyArray('condolenceReasons')) {
  fail('condolenceReasons 가 비어 있습니다.');
} else {
  for (const [index, reason] of spec.condolenceReasons.entries()) {
    if (!reason.code || !reason.label || !Number.isInteger(reason.days) || reason.days < 1) {
      fail(`condolenceReasons[${index}]: code / label / days(1 이상 정수) 가 필요합니다.`);
    }
  }
}

const DATE = /^\d{4}-\d{2}-\d{2}$/;
if (!DATE.test(spec.effectiveFrom ?? '')) {
  fail(`effectiveFrom 이 yyyy-MM-dd 형식이 아닙니다: ${JSON.stringify(spec.effectiveFrom)}`);
}

for (const [index, testCase] of (spec.cases ?? []).entries()) {
  const where = `cases[${index}] (${testCase.name ?? '이름 없음'})`;
  for (const key of ['name', 'joinedOn', 'asOf']) {
    if (!testCase[key]) fail(`${where}: ${key} 가 없습니다.`);
  }
  for (const key of ['monthlyGrants', 'summerGrants', 'holidays']) {
    if (!Array.isArray(testCase[key])) fail(`${where}: ${key} 가 배열이 아닙니다.`);
  }
  for (const date of [testCase.joinedOn, testCase.asOf, testCase.resignedOn].filter(Boolean)) {
    if (!DATE.test(date)) fail(`${where}: 날짜 형식이 잘못됐습니다 — ${date}`);
  }
  for (const date of [...(testCase.monthlyGrants ?? []), ...(testCase.summerGrants ?? [])]) {
    if (!DATE.test(date)) fail(`${where}: 부여일 형식이 잘못됐습니다 — ${date}`);
  }
}

// 3. 시행일이 설정 기본값과 같은지
if (!existsSync(YML)) {
  fail('backend/src/main/resources/application.yml 을 찾지 못했습니다.');
} else {
  const yml = readFileSync(YML, 'utf8');
  const matched = yml.match(/effective-from:\s*"\$\{FREELANCE_LEAVE_EFFECTIVE_FROM:([^}]*)\}"/);
  if (!matched) {
    fail('application.yml 에서 app.freelance-leave.effective-from 을 찾지 못했습니다.');
  } else if (matched[1] !== spec.effectiveFrom) {
    fail(`시행일이 다릅니다 — 기준 파일 ${spec.effectiveFrom} vs application.yml ${matched[1] || '(비어 있음)'}`);
  }
}

// 4. 대조 테스트가 남아 있는지
if (!existsSync(SPEC_TEST)) {
  fail('LeaveRulesSpecTest 가 없습니다 — 이 테스트가 있어야 기준이 코드와 대조됩니다.');
} else if (!readFileSync(SPEC_TEST, 'utf8').includes('leave-rules.json')) {
  fail('LeaveRulesSpecTest 가 더 이상 scripts/leave-rules.json 을 읽지 않습니다.');
}

// 5. 화면이 쓰는 사본이 기준과 같은지
const mirrorText = `${JSON.stringify(spec, null, 2)}
`;
if (SYNC) {
  writeFileSync(MIRROR, mirrorText, 'utf8');
  console.log('frontend-admin/src/services/leave-rules.generated.json 를 기준 파일에 맞췄습니다.');
} else if (!existsSync(MIRROR)) {
  fail('화면용 사본이 없습니다 — `node scripts/check-leave-rules.mjs --sync` 로 만들어주세요.');
} else if (readFileSync(MIRROR, 'utf8') !== mirrorText) {
  fail('화면용 사본이 기준 파일과 다릅니다 — `node scripts/check-leave-rules.mjs --sync` 로 맞춰주세요.');
}

// 결과
if (problems.length > 0) {
  for (const problem of problems) console.error(`  - ${problem}`);
  console.error(`\n휴가 규칙 기준 점검 실패 (${problems.length}건).`);
  process.exit(1);
}

console.log(
  `규칙 ${spec.rules.length}개 · 사례 ${spec.cases.length}개 · 경조 사유 ${spec.condolenceReasons.length}개 · 시행일 ${spec.effectiveFrom}`,
);
console.log('동작 대조는 backend 의 LeaveRulesSpecTest 가 mvn test 에서 수행합니다.');
