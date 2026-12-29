#!/usr/bin/env bash
# Stop hook: when no run has passed on this code yet, build and run the tests.
#
# - This code has passed, in this checkout or another worktree: exit 0 at once.
# - Tests fail: exit 2 with the reason as JSON on stdout, so Claude is shown the
#   failure and keeps working. Not on stderr alone: Claude Code takes "No such
#   file" there (a missing header) for a missing hook, and lets Claude stop.
# - Claude already continued once because of this hook (stop_hook_active):
#   let it stop, and warn the user if the tests still fail.
#
# By hand, for every full test run: echo '{}' | .claude/hooks/test-on-stop.sh
# With --always it runs although this code has passed. The clean checkout needs
# that: it looks for files that git ignores, which the fingerprint can't see.
#
# It tests the checkout the session works in: Claude Code runs the main folder's
# copy for a session in a worktree, and that hands over to the worktree's own. A
# run by hand tests the checkout the script lies in. A repository below a folder
# called out is not supported. Test: tools/stop-hook-test.sh
#
# Passes are recorded in the git folder, which all worktrees share, in a file
# named by a fingerprint of this script and of every file the build and tests read.
#
# The build and tests are a heavy job (~/.claude/tools/heavy.sh): they run beside
# others, but wait for a timing, which has the computer to itself, and for whatever
# else builds or tests in the same build folder. The automatic run
# doesn't wait in silence: it exits 2, so that Claude tells the user what the tests
# wait for and starts them by hand. A run by hand waits as long as it takes, so
# start it in the background.
set -uo pipefail

# This project's values, down to the line of dashes.
needs=clojure   # without this program, as in some cloud containers, the tests can't run
build_dir=out/stop-hook   # where the log and the lock go; not target/, which make app deletes
paths=(deps.edn build.clj Makefile .clj-kondo src test resources installer training-principles.md cycle-science.md docs/research/sport-training.md)
# Lints and runs the tests. The frontend is not compiled here: "This project" in
# CLAUDE.md has `make build` for steps that change src/cljs or src/cljc.
build_and_test() {
    # The tests must not use ./shared: a running app (make run, make offline)
    # holds the peak locks there, and the tests would wait for them forever.
    # Nor this computer's logins: a test that needs them would fail only on GitHub.
    # The app finds them in the home folder or in these variables. JAVA_OPTS reaches
    # only the tests; the libraries still come from the real home folder.
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    mkdir "$tmp/shared" "$tmp/home"
    timeout 300 make lint &&
        env -u ANTHROPIC_API_KEY -u GARMINTOKENS -u GARMINTOKENS_BASE64 COACH_SHARED_DIR="$tmp/shared" \
            JAVA_OPTS="${JAVA_OPTS:-} -Duser.home=$tmp/home" timeout 800 make test
}
# ---- From here on the same in every project ----

always=false
[ "${1:-}" = "--always" ] && always=true

input=$(cat)
cd "$(dirname "$(readlink -f "$0")")/../.." || exit 0

# Hand over to the checkout of the session's folder, if it is another one of this
# repository. A trial's checkout under out/ counts as the one around it. The folder
# is where the session stands: nothing tells a worktree it works in from one it only
# looks into, so stopping there leaves the session's own code to the next stop.
common_dir() { git -C "$1" rev-parse --path-format=absolute --git-common-dir 2>/dev/null; }
folder=$(jq -r '.cwd // empty' <<<"$input" 2>/dev/null)
folder=${folder%%/out/*}
if [ -n "$folder" ] && [ "$(common_dir "$folder")" = "$(common_dir .)" ]; then
    checkout=$(git -C "$folder" rev-parse --show-toplevel)
    if [ "$checkout" != "$(git rev-parse --show-toplevel)" ]; then
        copy=$checkout/.claude/hooks/test-on-stop.sh
        [ -x "$copy" ] && exec "$copy" <<<"$input"
        echo "Stop hook: the tests did not run, as there is no $copy. Merge main into that branch." >&2
        exit 1
    fi
fi

active=$(jq -r '.stop_hook_active // false' <<<"$input" 2>/dev/null)

heavy=$HOME/.claude/tools/heavy.sh
self=.claude/hooks/test-on-stop.sh
log="$build_dir/claude-stop-hook.log"
fail_stamp="$build_dir/.claude-tests-failed"
passes="$(git rev-parse --path-format=absolute --git-common-dir)/claude-tests-passed"

# Hash of every tracked or untracked (not ignored) file the build and tests
# read. A deleted file drops out of the list, which changes the hash too.
# Sorted, as git lists a file elsewhere once it is added.
fingerprint() {
    git ls-files -co --exclude-standard -z -- "${paths[@]}" "$self" \
        | LC_ALL=C sort -zu | xargs -0 -r sha256sum 2>/dev/null | sha256sum | cut -d' ' -f1
}

by_hand=true
[ "$(jq -r '.hook_event_name // ""' <<<"$input" 2>/dev/null)" = "Stop" ] && by_hand=false

mkdir -p "$build_dir"
# One build at a time in this build folder: a lock for runs of this script, a look at
# the processes for a build or test that was started without it. Before the
# fingerprint: whoever waited here then finds what the other run recorded.
build_program() {   # the program that builds or tests in the build folder, if any
    local pid folder name in
    folder=$(readlink -f "$build_dir")
    for pid in $(pgrep -r R,S,D -x 'cmake|ctest|ninja|make'); do
        name=$(cat "/proc/$pid/comm" 2>/dev/null) in=$(readlink "/proc/$pid/cwd")
        # A cmake that configures works from the top folder, for whichever preset.
        if [[ $in/ == "$folder"/* || $name:$in == "cmake:$PWD" ]]; then echo "$name"; return; fi
    done
    return 1
}
if [ "${CLAUDE_HEAVY_JOB:-}" = 1 ]; then
    exec 9>"$build_dir/.claude-tests-lock"
    told=
    while true; do
        if ! flock -n 9; then
            other="another run of these tests, or a build that holds their lock, in $PWD"
        elif program=$(build_program); then
            other="$program, which already builds or tests in $PWD"
        else
            break
        fi
        $by_hand || { echo "$other"; exit 75; }   # 75: as heavy.sh --now says that it would wait
        [ "$other" = "$told" ] || echo "Waiting for: $other" >&2
        told=$other
        sleep 1 9>&-
    done
fi
code=$(fingerprint)

if ! $always && passed=$(cat "$passes/$code" 2>/dev/null); then
    echo "The tests have passed on this code: $passed"
    exit 0
fi

# Not a failure of the code, so Claude may stop. In an automatic run only the user
# sees this line; CLAUDE.md tells Claude to say it too.
if [ -n "${needs:-}" ] && ! command -v "$needs" >/dev/null; then
    echo "Stop hook: the tests did not run, as $needs is not installed here. Install it, or tell the user that this code is not tested." >&2
    exit 1
fi

# A run by hand already waits or tests here, and Claude is told when it ends. Not
# for an automatic run of another session (--now): that one tells only its own Claude.
if ! $by_hand && [ "${CLAUDE_HEAVY_JOB:-}" != 1 ]; then
    for run in $(pgrep -f '^bash .*/heavy\.sh ([^-].*\| *)?[^ |]*\.claude/hooks/test-on-stop\.sh'); do
        [ "$(readlink "/proc/$run/cwd")" = "$PWD" ] && exit 0
    done
fi

if ! $always && [ "$(cat "$fail_stamp" 2>/dev/null)" = "$code" ]; then
    unchanged=" (code unchanged since that run)"
elif [ "${CLAUDE_HEAVY_JOB:-}" != 1 ]; then
    # Start over as a heavy job: by then the code may have changed, or passed in
    # another worktree. Without heavy.sh, as in some cloud containers, there is no
    # timing to wait for: a run by hand starts at once, an automatic one too.
    if [ ! -x "$heavy" ]; then
        heavy=$(mktemp) && trap 'rm -f "$heavy"' EXIT
        printf '#!/usr/bin/env bash\n[ "$1" = --now ] && shift\nCLAUDE_HEAVY_JOB=1 exec "$@"\n' >"$heavy"
        chmod +x "$heavy"
        if $by_hand; then "$heavy" "$self" "$@" <<<"$input"; exit; fi
    fi
    $by_hand && exec "$heavy" "$self" "$@" <<<"$input"
    out=$("$heavy" --now "$self" "$@" <<<"$input")
    status=$?
    if [ $status -ne 75 ]; then
        [ -z "$out" ] || printf '%s\n' "$out"
        exit $status
    fi
    if [ "$active" = "true" ]; then
        jq -n --arg m "Stop hook: the tests have not run yet. They wait for: $out" '{systemMessage: $m}'
        exit 0
    fi
    jq -n --arg r "Stop hook: the tests have not run yet. They wait for: $out
Now start them in the background, where they wait their turn: echo '{}' | $(printf %q "$PWD/$self")
Then tell the user in one or two plain sentences that the tests wait, for which job in which folder, since when and about how much longer, if that is known. Then stop. You are told when they end." \
        '{decision: "block", reason: $r}'
    exit 2
else
    unchanged=""
    rm -f "$fail_stamp"   # the log it belongs to is overwritten now
    build_and_test >"$log" 2>&1 9>&-   # what it leaves running must not keep the lock
    status=$?
    # An edit during the run: nobody knows which version was tested.
    same=true
    [ "$(fingerprint)" = "$code" ] || same=false
    if [ $status -eq 0 ]; then
        if ! $same; then
            echo "Stop hook: the tests passed, but the code changed during the run, so the pass doesn't count." >&2
            exit 1
        fi
        if mkdir -p "$passes" && echo "$(date '+%F %H:%M') in $PWD, log: $log" >"$passes/$code"; then
            echo "The tests pass. Log: $PWD/$log"
        else
            echo "The tests pass, but the pass could not be recorded in $passes. Log: $PWD/$log"
        fi
        exit 0
    fi
    if $same; then
        echo "$code" >"$fail_stamp"
        rm -f "$passes/$code"   # an older pass on this code no longer counts
    fi
fi

if [ "$active" = "true" ]; then
    jq -n --arg m "Stop hook: the build or tests fail$unchanged. Full log: $PWD/$log" \
        '{systemMessage: $m}'
    exit 0
fi

{
    echo "Stop hook: the build or tests fail$unchanged. Fix this before stopping."
    echo "If you must stop anyway (for example, to ask the user something), say that the tests fail and why."
    echo "If the failure was not caused by the code (a killed run, a flaky test), run this script again: echo '{}' | $(printf %q "$PWD/$self") --always"
    echo "Full log: $PWD/$log. Last 40 lines, passing tests left out:"
    grep -vE '^ +Start +[0-9]+: |Test +#[0-9]+: .*Passed' "$log" | tail -n 40
} | jq -Rs '{decision: "block", reason: .}'
exit 2
