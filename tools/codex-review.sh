#!/usr/bin/env bash
# Have OpenAI's Codex review a step: the diff against main and its plan.
#
#   tools/codex-review.sh s10 docs/plans/s10-plan.md          review, result in out/s10/codex/
#   tools/codex-review.sh --check s10 docs/plans/s10-plan.md  export and test the fence only
#
# Codex runs in the fence of tools/codex-fence.sh, which says what it can see and
# reach there and what stays open. It can't change the export it reviews.
#
# Tests: tools/codex-review-test.sh
set -euo pipefail

# shellcheck source=tools/codex-fence.sh
source "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")/codex-fence.sh"

usage="usage: tools/codex-review.sh [--check] <step> <plan>"
check_only=false
if [ "${1:-}" = "--check" ]; then
    check_only=true
    shift
fi
[ $# -eq 2 ] || die "$usage"
step=$1
enter_checkout "$step"
plan=${2#"$checkout"/}
# Older results must not pass for this review's, also when the script stops early.
$check_only || rm -f "$result/review.md" "$result/review.log" "$result/relay.log"

# --- Export and fence ---------------------------------------------------------

prepare
make_diff
[ -s "$work/step.diff" ] || die "the diff against main is empty"
export_files
[[ -f $export_dir/$plan && $(realpath "$export_dir/$plan") == "$(realpath "$export_dir")"/* ]] ||
    die "the plan $plan is missing from the files git tracks or would track"
close_fence read-only

if $check_only; then
    echo "codex-review: check only. The export is made and the fence holds. Codex was not started."
    exit 0
fi

# --- Review ------------------------------------------------------------------

# The project's own from the export, which has nothing that git ignores.
reviewer=$export_dir/.claude/agents/reviewer.md
[ -f "$reviewer" ] || reviewer=$HOME/.claude/agents/reviewer.md
[ -f "$reviewer" ] || die "reviewer.md is in neither .claude/agents/ nor ~/.claude/agents/"
{
    awk 'NR == 1 && /^---$/ { front = 1; next } front && /^---$/ { front = 0; next } !front' "$reviewer"
    cat <<PROMPT

The plan is /review/$plan and the diff is /review/step.diff. The code in /review already contains the change.
Don't read CLAUDE.md, STATUS.md or HISTORY.md. You can't run the tests here.
Points that the plan's notes call deliberate or known are not findings, unless the notes are wrong.
PROMPT
} >"$work/prompt"

mkdir -p "$result"
run_codex high "$result/review.log"
cp "$work/relay.log" "$result/relay.log"

# --- Result ------------------------------------------------------------------

problem=$(codex_problem "$result/review.log")
[ -z "$problem" ] || die "no review: $problem"
cp "$work/answer" "$result/review.md"

echo "Codex review of $step: model ${model:-unknown}, $((seconds / 60)) min $((seconds % 60)) s, saved in $result/review.md"
if ! snapshot "$work/now.diff" || ! cmp -s "$work/step.diff" "$work/now.diff"; then
    echo "WARNING: the diff has changed since this review started; the review is of the older one."
fi
echo
cat "$result/review.md"
