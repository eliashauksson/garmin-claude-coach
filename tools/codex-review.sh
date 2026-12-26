#!/usr/bin/env bash
# Have OpenAI's Codex review a step: its plan and the diff against main (or REVIEW_BASE).
#
#   tools/codex-review.sh s10 docs/plans/s10-plan.md          review, result in out/s10/codex/
#   tools/codex-review.sh --check s10 docs/plans/s10-plan.md  export and test the fence only
#   REVIEW_BASE=step/s9-name tools/codex-review.sh s10 ...    a step on top of one not yet merged
#
# Codex runs in the fence of tools/codex-fence.sh, which says what it can see and
# reach there and what stays open. It can't change the export it reviews.
# It gets the plan and the changes of program code and tests in its prompt, so
# that it has little to read. Model and effort are set in tools/codex-fence.sh.
#
# Tests: tools/codex-review-test.sh
set -euo pipefail

# shellcheck source=tools/codex-fence.sh
source "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")/codex-fence.sh"

usage="usage: tools/codex-review.sh [--check] <step> <plan>"
# ADAPT: changed files that Codex doesn't review, as they aren't program code or
# tests. A * also matches a slash.
left_out=('*.md' 'docs/*'
    '*.png' '*.jpg' '*.jpeg' '*.gif' '*.svg' '*.webp' '*.ico' '*.pdf'
    '*.lock' '*package-lock.json' '*pnpm-lock.yaml' '*go.sum')
# ADAPT: but these are reviewed all the same: files that the program itself reads,
# such as prompts, and the expected results of tests.
program_files=('training-principles.md' 'cycle-science.md' 'resources/*.md' 'src/*.md' 'test/*.md')
prompt_limit=150000 # bytes of plan and diff in the prompt; with more, Codex reads the files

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
[ -s "$work/step.diff" ] || die "the diff against $review_base is empty"

is_left_out() { # is_left_out <path>
    local pattern
    # shellcheck disable=SC2053 # these are patterns
    for pattern in "${program_files[@]}"; do [[ $1 != $pattern ]] || return 1; done
    # shellcheck disable=SC2053
    for pattern in "${left_out[@]}"; do [[ $1 != $pattern ]] || return 0; done
    return 1
}
# Sort the changed files of the last snapshot into reviewed and skipped, and
# write the diff of the reviewed ones to $1, empty if there are none.
review_diff() { # review_diff <file>
    local path
    snapshot_git diff --cached --merge-base --no-ext-diff --no-renames --name-only -z "$review_base" \
        -- . ':(exclude)docs/plans' >"$work/changed" || return 1
    reviewed=() skipped=()
    while IFS= read -r -d '' path; do
        if is_left_out "$path"; then skipped+=("$path"); else reviewed+=(":(literal)$path"); fi
    done <"$work/changed"
    : >"$1"
    [ ${#reviewed[@]} -eq 0 ] ||
        snapshot_git diff --cached --merge-base --no-ext-diff --no-color "$review_base" -- "${reviewed[@]}" >"$1"
}
review_diff "$work/review.diff" || die "could not make the diff for the prompt"
$check_only || [ ${#reviewed[@]} -gt 0 ] ||
    die "nothing for Codex to review: only documents, pictures or lock files have changed"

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
    echo
    if [ $(($(wc -c <"$export_dir/$plan") + $(wc -c <"$work/review.diff"))) -lt "$prompt_limit" ]; then
        echo "The plan (/review/$plan) and the diff are at the end of this message."
        in_prompt=true
    else
        echo "The plan is /review/$plan and the diff is /review/step.diff."
        in_prompt=false
    fi
    cat <<'PROMPT'
The code in /review already contains the change.
Don't read CLAUDE.md, STATUS.md or HISTORY.md. You can't run the tests here.
Points that the plan's notes call deliberate or known are not findings, unless the notes are wrong.
Don't read the plan or the diff again. Read other code only to confirm or rule out a definite suspicion, the smallest range that does, and nothing twice.
At most ten findings, each under 80 words, with no summary of the change.
PROMPT
    if [ ${#skipped[@]} -gt 0 ]; then
        echo "These files have changed too, but are no program code and not for you to review:$(printf ' %q' "${skipped[@]}")"
        $in_prompt || echo "Skip them in the diff."
    fi
    if $in_prompt; then
        printf '\n<plan>\n'
        cat "$export_dir/$plan"
        printf '\n</plan>\n\n<diff>\n'
        cat "$work/review.diff"
        printf '</diff>\n'
    fi
} >"$work/prompt"

mkdir -p "$result"
ask_limits
[ -n "$used_5h" ] || echo "codex-review: Codex did not say how much of its limits is used. Going on."
run_codex "$review_effort" "$review_model" "$result/review.log"
cp "$work/relay.log" "$result/relay.log"

# --- Result ------------------------------------------------------------------

problem=$(codex_problem "$result/review.log")
[ -n "$problem" ] || cp "$work/answer" "$result/review.md"
report_usage "$result/review.log"
[ -z "$problem" ] || die "no review: $problem"

echo "Codex review of $step: model ${model:-unknown}, $((seconds / 60)) min $((seconds % 60)) s, saved in $result/review.md"
# Documents and pictures may change meanwhile: they are not what Codex reviewed.
if ! snapshot "$work/now.diff" || ! review_diff "$work/now-review.diff" ||
    ! cmp -s "$work/review.diff" "$work/now-review.diff"; then
    echo "WARNING: the diff has changed since this review started; the review is of the older one."
fi
echo
cat "$result/review.md"
