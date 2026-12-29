#!/usr/bin/env bash
# J2S-P1 검증 하네스 (bash 버전). 커밋/배포 전에 실행해서 두 모듈이 모두 정상인지 확인한다.
#
#   rules          : 휴가 규칙 기준 파일(scripts/leave-rules.json) 점검 — 설정·테스트와 어긋나지 않는지 확인
#   backend        : Maven Wrapper 로 단위/슬라이스 테스트 실행 (H2, Supabase 접속 불필요)
#   frontend-admin : tsc --noEmit 타입체크 + vite 프로덕션 빌드
#
# 사용법:
#   ./scripts/check.sh                # 전체
#   ./scripts/check.sh --rules        # 휴가 규칙 기준만
#   ./scripts/check.sh --backend      # 백엔드만
#   ./scripts/check.sh --frontend     # frontend-admin 만
#   ./scripts/check.sh --frontend --skip-build   # 타입체크만, vite build 생략

set -uo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

run_rules=0
run_backend=0
run_frontend=0
skip_build=0

if [ "$#" -eq 0 ]; then
    run_rules=1; run_backend=1; run_frontend=1
else
    for arg in "$@"; do
        case "$arg" in
            --rules) run_rules=1 ;;
            --backend) run_backend=1 ;;
            --frontend) run_frontend=1 ;;
            --skip-build) skip_build=1 ;;
            *) echo "알 수 없는 옵션: $arg" >&2; exit 2 ;;
        esac
    done
fi

declare -a step_names=()
declare -a step_results=()

run_step() {
    local name="$1" dir="$2"; shift 2
    echo ""
    echo "==> $name"
    if (cd "$dir" && "$@"); then
        step_names+=("$name"); step_results+=("OK")
        echo "[OK] $name"
    else
        step_names+=("$name"); step_results+=("FAIL")
        echo "[FAIL] $name"
    fi
}

ensure_node_modules() {
    local dir="$1" label="$2"
    if [ ! -d "$dir/node_modules" ]; then
        run_step "$label: npm install" "$dir" npm install
    fi
}

# 규칙이 코드에서만 굴러다니면 조용히 바뀌므로, 기준은 scripts/leave-rules.json 하나에만 두고
# 실제 동작과의 대조는 backend 의 FreelanceLeaveRulesSpecTest 가 한다 (아래 mvn test 에 포함).
if [ "$run_rules" -eq 1 ]; then
    run_step "휴가 규칙 기준 (scripts/leave-rules.json)" "$repo_root" node scripts/check-leave-rules.mjs
fi

if [ "$run_backend" -eq 1 ]; then
    run_step "backend: mvn test (H2, Supabase 미접속)" "$repo_root/backend" ./mvnw -B test
fi

if [ "$run_frontend" -eq 1 ]; then
    fe_dir="$repo_root/frontend-admin"
    ensure_node_modules "$fe_dir" "frontend-admin"
    run_step "frontend-admin: typecheck" "$fe_dir" npm run typecheck
    if [ "$skip_build" -eq 0 ]; then
        run_step "frontend-admin: build" "$fe_dir" npm run build
    fi
fi

echo ""
echo "================ 결과 요약 ================"
fail_count=0
for i in "${!step_names[@]}"; do
    if [ "${step_results[$i]}" = "OK" ]; then
        echo "[OK]   ${step_names[$i]}"
    else
        echo "[FAIL] ${step_names[$i]}"
        fail_count=$((fail_count + 1))
    fi
done

echo ""
if [ "$fail_count" -gt 0 ]; then
    echo "${fail_count}개 단계 실패."
    exit 1
else
    echo "모든 검증 통과."
    exit 0
fi
