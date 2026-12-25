#!/usr/bin/env bash
# Stop hook: when the code differs from the last tested version, lint and
# run the tests (about 70 s).
#
# - The executor subagent is still building: exit 0, the code is half-written.
# - Code unchanged since the last pass: exit 0 at once.
# - Tests fail: exit 2 with the reason as JSON on stdout, so Claude is shown the
#   failure and keeps working. Not on stderr alone: Claude Code takes "No such
#   file" there (a missing header) for a missing hook, and lets Claude stop.
# - Claude already continued once because of this hook (stop_hook_active):
#   let it stop, and warn the user if the tests still fail.
#
# Results are keyed by a fingerprint of every file the lint and tests read.
# Stamps live in target/, so deleting it (make app does) resets them.
# Running this script by hand (echo '{}' | .claude/hooks/test-on-stop.sh)
# records a pass the same way, so the hook won't repeat it.
#
# The frontend is not compiled here: "This project" in CLAUDE.md has `make build`
# for steps that change src/cljs or src/cljc.
set -uo pipefail

input=$(cat)
cd "${CLAUDE_PROJECT_DIR:-$(git rev-parse --show-toplevel)}" || exit 0

active=$(jq -r '.stop_hook_active // false' <<<"$input" 2>/dev/null)

# background_tasks lists what is still running when Claude stops.
if jq -e 'any(.background_tasks[]?; .agent_type == "executor")' <<<"$input" >/dev/null 2>&1; then
    exit 0
fi

build_dir=target
log="$build_dir/claude-stop-hook.log"
pass_stamp="$build_dir/.claude-tests-passed"
fail_stamp="$build_dir/.claude-tests-failed"

# Hash of every tracked or untracked (not ignored) file the lint and tests
# read. A deleted file drops out of the list, which changes the hash too.
paths=(deps.edn Makefile .clj-kondo src test resources training-principles.md cycle-science.md)
fingerprint=$(git ls-files -co --exclude-standard -z -- "${paths[@]}" \
    | xargs -0 -r sha256sum 2>/dev/null | sha256sum | cut -d' ' -f1)

[ "$(cat "$pass_stamp" 2>/dev/null)" = "$fingerprint" ] && exit 0

if [ "$(cat "$fail_stamp" 2>/dev/null)" = "$fingerprint" ]; then
    unchanged=" (code unchanged since that run)"
else
    unchanged=""
    mkdir -p "$build_dir"
    # The tests must not use ./shared: a running app (make run, make offline)
    # holds the peak locks there, and the tests would wait for them forever.
    shared=$(mktemp -d)
    trap 'rm -rf "$shared"' EXIT
    {
        timeout 300 make lint &&
            COACH_SHARED_DIR="$shared" timeout 800 make test
    } >"$log" 2>&1
    if [ $? -eq 0 ]; then
        echo "$fingerprint" >"$pass_stamp"
        rm -f "$fail_stamp"
        exit 0
    fi
    echo "$fingerprint" >"$fail_stamp"
fi

if [ "$active" = "true" ]; then
    jq -n --arg m "Stop hook: the lint or tests fail$unchanged. Full log: $log" \
        '{systemMessage: $m}'
    exit 0
fi

{
    echo "Stop hook: the lint or tests fail$unchanged. Fix this before stopping."
    echo "If you must stop anyway (for example, to ask the user something), say that the tests fail and why."
    echo "If the failure was not caused by the code (a killed run, a flaky test), delete $fail_stamp and run this script again: echo '{}' | .claude/hooks/test-on-stop.sh"
    echo "Full log: $log. Last 40 lines:"
    tail -n 40 "$log"
} | jq -Rs '{decision: "block", reason: .}'
exit 2
