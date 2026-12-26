#!/usr/bin/env bash
# Test for the branch guard and for its line in .githooks/pre-commit, in made-up
# repositories, one with a worktree. It takes the guard from .claude/hooks/, or in the
# workflow's own repository from project-claude/hooks/. Takes a few seconds. Needs jq.
set -uo pipefail

source_dir=$(dirname "$(readlink -f "$0")")/..
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null GIT_EDITOR=true
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@example.invalid GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@example.invalid
failed=0

report() { # report <ok or not> <name>
    if [ "$1" = ok ]; then echo "ok      $2"; else echo "FAILED  $2: $(cat "$root/message")"; failed=1; fi
}
# The guard's own words, so that a refusal for another reason doesn't count.
refusal() { grep -q "^Branch guard: $1" "$root/message"; }

# edit <allowed, or the refusal's words> <file> <name of the case>
edit() {
    jq -n --arg f "$2" '{hook_event_name: "PreToolUse", tool_name: "Write", tool_input: {file_path: $f}}' |
        "$repo/.claude/hooks/branch-guard.sh" >"$root/message" 2>&1
    local status=$?
    if [ "$1" = allowed ]; then
        [ $status -eq 0 ] && report ok "$3" || report no "$3"
    else
        [ $status -eq 2 ] && refusal "$1" && report ok "$3" || report no "$3"
    fi
}
# commit <allowed, or the refusal's words> <name of the case> <git command that commits>
commit() {
    local expected=$1 name=$2 before status
    shift 2
    before=$(git rev-parse -q --verify HEAD)
    "$@" >"$root/message" 2>&1
    status=$?
    if [ "$expected" = allowed ]; then
        [ $status -eq 0 ] && [ "$(git rev-parse HEAD)" != "$before" ] && report ok "$name" || report no "$name"
    else
        [ $status -ne 0 ] && [ "$(git rev-parse HEAD)" = "$before" ] && refusal "$expected" && report ok "$name" || report no "$name"
    fi
}
change() { echo "$1" >file.txt && git add file.txt; }
# new_repository <folder>: with the guard, not switched on yet and without a commit.
new_repository() {
    repo=$1
    git init -q -b main "$repo" && cd "$repo" || exit 1
    mkdir -p .claude/hooks .githooks out
    cp "$source_dir"/{.claude,project-claude}/hooks/branch-guard.sh .claude/hooks/ 2>/dev/null
    # Only the guard's line: a project's own checks in that file are not this test's.
    # Something that succeeds stands in for them, so the line itself must end the hook.
    { echo "#!/bin/sh"; grep "branch-guard.sh --commit" "$source_dir/.githooks/pre-commit"; echo "exit 0"; } >.githooks/pre-commit
    chmod +x .githooks/pre-commit
    echo "out/" >.gitignore
    echo first >file.txt
    git add -A
}
# follow <new branch>: does what the guard's last refusal advises.
follow() {
    local advice
    advice=$(sed -n 's/.*first: \(git .*\)\. If git status.*/\1/p' "$root/message" | sed "s|<[^>]*>/<name>|$1|")
    eval "$advice" >"$root/message" 2>&1
    [ "$(git symbolic-ref --short HEAD)" = "$1" ]
}

# In the project's hook nothing that could end it comes before the guard.
before=$(sed '/branch-guard.sh --commit/,$d' "$source_dir/.githooks/pre-commit" | grep -vE '^[[:space:]]*(#|$|set |cd )')
[ -z "$before" ] && echo "ok      the guard is the first command of pre-commit" || { echo "FAILED  before the guard in pre-commit: $before"; failed=1; }

new_repository "$root/repo"
git commit -qm first
git config core.hooksPath .githooks

# --- On main -----------------------------------------------------------------
edit "no edits on main" "$repo/file.txt" "main: a tracked file"
edit "no edits on main" "$repo/new/deep/file.txt" "main: a new file in a new folder"
edit allowed "$repo/out/s1/notes.md" "main: a file git ignores"
edit allowed "$root/elsewhere.txt" "main: a file outside any repository"
git init -q -b main "$root/other"
edit allowed "$root/other/file.txt" "main: another repository"
change second
commit "no commits on main" "main: a commit" git commit -m second

# --- On the app's branch, and on one of the work's own -------------------------
git switch -q -c claude/some-name-1a2b3c
edit "no edits on claude/some-name-1a2b3c" "$repo/file.txt" "claude/...: an edit"
commit "no commits on claude/some-name-1a2b3c" "claude/...: a commit" git commit -m second
git switch -q -c step/s1-first
edit allowed "$repo/file.txt" "step/...: an edit"
commit allowed "step/...: a commit" git commit -m second

# --- The file's checkout counts, not the script's ------------------------------
git worktree add -q -b claude/tree "$root/tree" main
edit "no edits on claude/tree" "$root/tree/file.txt" "a worktree on claude/..., the script's folder on step/..."
git switch -q main
git -C "$root/tree" switch -q -c fix/tree
edit allowed "$root/tree/file.txt" "a worktree on fix/..., the script's folder on main"

# --- Merges, rebases and detached checkouts ------------------------------------
commit allowed "main: a merge without conflicts" git merge --no-ff -m merge step/s1-first
git switch -q -c fix/one && change one && git commit -qm one
git switch -q -c fix/two main && change two && git commit -qm two
git switch -q main && git merge -q --no-ff -m merge fix/one
git merge --no-ff -m merge fix/two >/dev/null 2>&1   # stops on a conflict
edit allowed "$repo/file.txt" "main: an edit that solves a merge's conflict"
change both
commit allowed "main: the commit that ends it" git commit -m merge
git switch -q -c fix/three fix/one && change three && git commit -qm three
git rebase main >/dev/null 2>&1   # stops on a conflict
change all
commit allowed "a stopped rebase: a commit by hand" git commit -m three   # --continue asks no hook
git rebase --continue >/dev/null 2>&1
git switch -q --detach main
edit "no edits on a detached checkout" "$repo/file.txt" "detached: an edit"
git worktree add -q --detach out/s1/trial main
edit allowed "$repo/out/s1/trial/file.txt" "detached under out/, a trial: an edit"
change detached
commit "no commits on a detached checkout" "detached: a commit" git commit -m detached
git reset -q --hard
commit allowed "detached: a merge without conflicts" git merge --no-ff -m merge fix/three

# --- What git doesn't ask the hook about: the script's header says so ----------
git switch -q main
git switch -q -c fix/four && echo four >four.txt && git add four.txt && git commit -qm four && git switch -q main
commit allowed "main: a cherry-pick" git cherry-pick fix/four
commit allowed "main: a revert" git revert --no-edit HEAD

# --- Following the advice, with a local main that lies behind ------------------
git clone -q --bare "$repo" "$root/origin.git" && git remote add origin "$root/origin.git"
git switch -q -c fix/five && git commit -q --allow-empty -m five && git push -q origin fix/five:main && git switch -q main
edit "no edits on main" "$repo/file.txt" "main behind origin: an edit"
follow fix/six && [ "$(git rev-parse HEAD)" = "$(git rev-parse fix/five)" ] &&
    report ok "the advice opens a branch from origin's main" || report no "the advice opens a branch from origin's main"

# --- And with a local main that has a commit origin lacks ----------------------
git switch -q main && git merge -q --ff-only origin/main
git -c core.hooksPath=/dev/null commit -q --allow-empty -m "not pushed"
edit "no edits on main" "$repo/file.txt" "main ahead of origin: an edit"
follow fix/seven && [ "$(git rev-parse HEAD)" = "$(git rev-parse main)" ] && [ "$(git rev-parse main)" != "$(git rev-parse origin/main)" ] &&
    report ok "the advice opens a branch from the local main" || report no "the advice opens a branch from the local main"

# --- A repository without a commit, and without a remote -----------------------
new_repository "$root/new"
git config core.hooksPath .githooks
commit allowed "the first commit, on main" git commit -m first
change second
commit "no commits on main" "the second one" git commit -m second
git reset -q --hard
git switch -q -c claude/ahead && git -c core.hooksPath=/dev/null commit -q --allow-empty -m ahead
edit "no edits on claude/ahead" "$repo/file.txt" "no remote: an edit"
follow fix/one && [ "$(git rev-parse HEAD)" = "$(git rev-parse main)" ] && [ "$(git rev-parse main)" != "$(git rev-parse claude/ahead)" ] &&
    report ok "the advice opens a branch from main, not from the open one" || report no "the advice opens a branch from main, not from the open one"

[ $failed -eq 0 ] && echo "All cases as expected." || echo "Some cases FAILED."
exit $failed
