#!/usr/bin/env bash
# Branch guard: every piece of work gets a branch of its own before its first
# edit (CLAUDE.md, "Branch first"). Nobody works on main, or on a claude/...
# branch, whose name the app made up and which says nothing about the work.
#
# Two callers, so that the rule is written once:
# - Claude Code, before Edit and Write (.claude/settings.json), with the call as
#   JSON on stdin. Judged by the checkout the file lies in, not by this script's:
#   a session in a worktree runs the main folder's copy. Allowed everywhere:
#   files git ignores, files of other repositories or of none, and a detached
#   checkout under out/, where trials are built. Elsewhere a detached checkout is
#   refused, as a worktree session is on one after its merge. Needs jq: without
#   it every edit is allowed.
# - git, before a commit (.githooks/pre-commit), as "branch-guard.sh --commit".
#   This also catches edits made by shell commands, which the first can't see. A
#   detached checkout is refused too, as no branch would hold the commit.
#
# A merge or rebase that stopped on a conflict may be finished where it is.
# git runs no pre-commit for a merge, a cherry-pick or a revert without conflicts.
#
# In a repository without a commit everything is allowed, the first commit on main
# too, as there is no main yet to branch from.
#
# Exit 0 allows, exit 2 refuses with the reason on stderr, which Claude is shown,
# and with the command that opens a branch: from origin/main, or from the local main
# if there is no origin or main is not pushed.
#
# The same in every project: it comes from project-claude/ of the workflow's
# repository, and a newer version replaces it as a whole.
# Test: tools/branch-guard-test.sh
set -uo pipefail

# From origin/main, as the local main stays behind when a worktree session merges. From
# the local one if there is no origin, or if it has commits that are not pushed.
refuse() {
    local fetch= from=main
    if git rev-parse -q --verify origin/main >/dev/null && [ -z "$(git rev-list -n 1 origin/main..main 2>/dev/null)" ]; then
        fetch="git fetch origin && " from=origin/main
    fi
    echo "Branch guard: $1 Open a branch for this work first: ${fetch}git switch --no-track -c <step|fix|docs|chore|plan>/<name> $from. If git status shows changes that are not yours, leave this folder as it is and use a worktree: git worktree add --no-track -b <branch> <folder> $from." >&2
    exit 2
}

if [ "${1:-}" = "--commit" ]; then
    what="no commits"
else
    what="no edits"
    file=$(jq -r '.tool_input.file_path // empty' 2>/dev/null)
    [ -n "$file" ] || exit 0
    file=$(realpath -m -- "$file")
    folder=$(dirname "$file")
    while [ ! -d "$folder" ]; do folder=$(dirname "$folder"); done   # a new file in a new folder

    common_dir() { git -C "$1" rev-parse --path-format=absolute --git-common-dir 2>/dev/null; }
    repository=$(common_dir "$folder") || exit 0
    [ "$repository" = "$(common_dir "$(dirname "$(readlink -f "$0")")")" ] || exit 0
    cd "$folder" || exit 0
    git check-ignore -q -- "$file" && exit 0
fi

git_dir=$(git rev-parse --absolute-git-dir) || exit 0
[ -e "$git_dir/MERGE_HEAD" ] || [ -d "$git_dir/rebase-merge" ] && exit 0

git rev-parse -q --verify HEAD >/dev/null || exit 0   # no commit yet, so no main to branch from
if ! branch=$(git symbolic-ref -q --short HEAD); then
    [ "$what" = "no edits" ] && [[ $(git rev-parse --show-toplevel) = */out/* ]] && exit 0
    refuse "$what on a detached checkout."
fi
case $branch in
    main | claude/*) refuse "$what on $branch." ;;
esac
exit 0
