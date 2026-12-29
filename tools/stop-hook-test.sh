#!/usr/bin/env bash
# Test for which checkout the stop hook tests, and that two runs in one folder wait
# for each other, in a made-up repository with a worktree and a trial. It takes the
# hook from .claude/hooks/test-on-stop.sh, or in the workflow's own repository from
# development-workflow.md. A made-up build takes the place of the project's part, and
# a stand-in that of heavy.sh, so nothing is built and nothing waits for a real heavy
# job. Takes a few seconds. Needs jq.
set -uo pipefail

source_dir=$(dirname "$(readlink -f "$0")")/..
root=$(readlink -f "$(mktemp -d)")
trap 'rm -rf "$root"' EXIT
export HOME=$root/home GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@example.invalid GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@example.invalid
unset CLAUDE_HEAVY_JOB
failed=0

report() { # report <ok or not> <name>
    if [ "$1" = ok ]; then echo "ok      $2"; else echo "FAILED  $2: exit $status, tested: $(cat "$root/tested"), said: $(cat "$root/message")"; failed=1; fi
}

mkdir -p "$HOME/.claude/tools"
cat >"$HOME/.claude/tools/heavy.sh" <<'E'
#!/usr/bin/env bash
[ "$1" = --now ] && shift
CLAUDE_HEAVY_JOB=1 exec "$@"
E
chmod +x "$HOME/.claude/tools/heavy.sh"

main=$root/main tree=$root/tree trial=$root/tree/out/s1/trial
git init -q -b main "$main" && cd "$main" || exit 1
mkdir -p .claude/hooks src
# The project's hook, or in the workflow's repository the one in the document, with a
# made-up project's part: it notes where it ran, and fails if that checkout is "broken".
hook=$source_dir/.claude/hooks/test-on-stop.sh
{ if [ -e "$hook" ]; then cat "$hook"; else
    awk '/^### /{ here = /test-on-stop\.sh/ } !here { next } /^```$/ { exit } code; /^```bash$/ { code = 1 }' "$source_dir/development-workflow.md"
fi; } | awk -v tested="$root/tested" '/^# ---- From here on/ { print "needs=; build_dir=build/debug; paths=(src)"
    print "build_and_test() { pwd >>\"" tested "\"; [ ! -e src/broken ]; }"; found = 1 } { print } END { exit !found }' \
    >.claude/hooks/test-on-stop.sh || { echo "FAILED  no hook with the line below the project's part"; exit 1; }
chmod +x .claude/hooks/test-on-stop.sh
printf 'out/\nbuild/\n' >.gitignore
echo first >src/code
git add -A && git commit -qm first
git worktree add -q -b step/s1 "$tree"
# The worktree's copy notes when it runs, to tell it from the main folder's: first
# directly, then again as a heavy job.
sed -i "2i echo \"\${CLAUDE_HEAVY_JOB:-directly}\" >>'$root/own-copy'" "$tree/.claude/hooks/test-on-stop.sh"
git -C "$tree" worktree add -q --detach "$trial"
git init -q "$root/other"

# stop <the session's folder, or nothing for a run by hand> [more fields as JSON]
# Always the main folder's copy, as Claude Code does. The code of every checkout
# changes first, each in its own way, so that no earlier pass counts.
runs=0
stop() {
    runs=$((runs + 1))
    for checkout in "$main" "$tree" "$trial"; do echo "$checkout $runs" >"$checkout/src/code"; done
    : >"$root/tested"
    rm -f "$root/own-copy"
    if [ -n "$1" ]; then
        jq -n --arg cwd "$1" --argjson more "${2:-{\}}" '{hook_event_name: "Stop", cwd: $cwd} + $more'
    else
        echo '{}'
    fi | "$main/.claude/hooks/test-on-stop.sh" >"$root/message" 2>&1
    status=$?
}
# tests <the checkout that has to be tested> <exit status> <name of the case>
tests() {
    [ "$(cat "$root/tested")" = "$1" ] && [ $status -eq "$2" ] && report ok "$3" || report no "$3"
}

# --- Which checkout ------------------------------------------------------------
stop "$tree"; tests "$tree" 0 "a session in a worktree: the worktree"
[ "$(head -n 1 "$root/own-copy")" = directly ] && report ok "with the worktree's own copy of the hook" || report no "with the worktree's own copy of the hook"
stop "$tree/src"; tests "$tree" 0 "in a subfolder of a worktree: the worktree"
stop "$trial"; tests "$tree" 0 "in a trial under out/: the worktree around it"
stop "$main"; tests "$main" 0 "a session in the main folder: the main folder"
stop "$root/other"; tests "$main" 0 "in another repository: the script's checkout"
stop "$root/gone"; tests "$main" 0 "in a folder that is gone: the script's checkout"
stop ""; tests "$main" 0 "a run by hand: the script's checkout"

# --- What the worktree's copy is told ------------------------------------------
touch "$tree/src/broken"
stop "$tree"; tests "$tree" 2 "the worktree's tests fail: Claude goes on"
stop "$tree" '{"stop_hook_active": true}'; tests "$tree" 0 "they fail again: Claude may stop"
grep -qF "Full log: $tree/build/debug/" "$root/message" && report ok "and the user is told, with the log's place" || report no "and the user is told, with the log's place"
stop "$trial"
grep -qF "| $tree/.claude/hooks/test-on-stop.sh --always" "$root/message" && grep -qF "Full log: $tree/build/debug/" "$root/message" &&
    report ok "the message names the worktree's hook and log, wherever the session stands" ||
    report no "the message names the worktree's hook and log, wherever the session stands"
rm "$tree/src/broken"
mv "$tree/.claude/hooks/test-on-stop.sh" "$root/away"
stop "$tree"
[ $status -eq 1 ] && [ ! -s "$root/tested" ] && grep -q "tests did not run" "$root/message" &&
    report ok "a worktree without the hook: says that nothing was tested" || report no "a worktree without the hook: says that nothing was tested"
mv "$root/away" "$tree/.claude/hooks/test-on-stop.sh"

# --- One run at a time in a folder ---------------------------------------------
exec 8>"$main/build/debug/.claude-tests-lock"
flock 8 # as another run does, or a build that must not run beside the tests
stop "$main"
[ $status -eq 2 ] && [ ! -s "$root/tested" ] && grep -q "have not run yet. They wait for: another run" "$root/message" &&
    report ok "another run in the folder: hands back to Claude" || report no "another run in the folder: hands back to Claude"
stop "$tree"; tests "$tree" 0 "and a worktree doesn't wait for it"
(sleep 2; echo "the other run ends" >>"$root/tested"; flock -u 8) &
stop ""; tests "the other run ends
$main" 0 "a run by hand waits until it has ended"
grep -q "^Waiting for: another run" "$root/message" && report ok "and says so" || report no "and says so"

# --- Without heavy.sh ------------------------------------------------------------
rm "$HOME/.claude/tools/heavy.sh"
stop "$main"; tests "$main" 0 "no heavy.sh: the tests run all the same"
stop ""; tests "$main" 0 "and by hand"
touch "$main/src/broken"
stop "$main"; tests "$main" 2 "and a failure is still handed to Claude"

# --- Without the program that the tests need --------------------------------------
sed -i "s/^needs=;/needs=no-such-program;/" "$main/.claude/hooks/test-on-stop.sh"
stop "$main"; tests "" 1 "a missing program: no tests, and Claude may stop"
grep -q "no-such-program is not installed" "$root/message" && report ok "and says so" || report no "and says so"

[ $failed -eq 0 ] && echo "All cases as expected." || echo "Some cases FAILED."
exit $failed
