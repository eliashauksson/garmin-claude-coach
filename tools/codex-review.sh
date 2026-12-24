#!/usr/bin/env bash
# Have OpenAI's Codex review a step: the diff against main and its plan.
#
#   tools/codex-review.sh s10 docs/plans/s10-plan.md          review, result in out/s10/codex/
#   tools/codex-review.sh --check s10 docs/plans/s10-plan.md  export and test the fence only
#
# Codex sees a copy of the files git tracks (or would track) and step.diff, and
# runs inside a fence made with bwrap. The project folder with its ignored files
# (data/, shared/, out/) and the rest of the home folder don't exist in there.
# Of /etc it sees only certificates and what programs need to start: no user or
# host names. Of ~/.codex it gets a temporary copy of the login (auth.json) and nothing else.
# If Codex renews the login, the new one goes back to the real folder. There is no
# network in there either, except through codex-review-relay.js, which connects
# to OpenAI's hosts only: a running dashboard and other servers can't be reached.
# Before every review the fence is tested; if a private path is visible or a
# server on this computer can be reached, the script stops and Codex is not
# started. Codex's own sandbox can't start inside the fence, and its settings
# can't be relied on, so neither is used.
#
# Left open: commands that Codex runs can read its login, but can send it nowhere
# except to OpenAI. They can also change it; a changed login is taken back only if
# nothing but its tokens and their date differ.
#
# Tests: tools/codex-review-test.sh
set -euo pipefail

die() {
    echo "codex-review: $*" >&2
    exit 1
}

usage="usage: tools/codex-review.sh [--check] <step> <plan>"
check_only=false
if [ "${1:-}" = "--check" ]; then
    check_only=true
    shift
fi
[ $# -eq 2 ] || die "$usage"
step=$1
[[ $step =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || die "'$step' is not a step name. $usage"

relay=$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")/codex-review-relay.js
checkout=$(git rev-parse --show-toplevel)
cd "$checkout"
plan=${2#"$checkout"/}
result=out/$step/codex
# Results are deleted and written there: not in a folder that a link leads to.
[ "$(realpath -m "$result")" = "$(realpath "$checkout")/$result" ] || die "a link in $result leads elsewhere"
# Older results must not pass for this review's, also when the script stops early.
$check_only || rm -f "$result/review.md" "$result/review.log" "$result/relay.log"
# The script may run in a worktree; the private data is in the main checkout.
main_checkout=$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")

command -v bwrap >/dev/null || die "bwrap is missing (Ubuntu package: bubblewrap)"
codex=$(command -v codex) || die "codex is missing (npm package: @openai/codex)"
codex=$(readlink -f "$codex")
package=${codex%%/@openai/codex/*}/@openai/codex
[[ $codex == "$package"/* ]] || die "$codex is not in an npm package folder @openai/codex"
login=$(readlink -m "$HOME/.codex/auth.json")
[ -f "$login" ] || die "there is no login (~/.codex/auth.json): run codex login"

canary=""
helpers=() # processes to end with the script
work=$(mktemp -d)

# Put a login that Codex renewed back into the real folder. mv takes the file
# out of the folder Codex can write to before it is looked at.
restore_login() {
    local new=$work/login.new temporary
    [ -e "$work/login" ] || return 0
    if ! mv -T "$work/codex/auth.json" "$new" || [ -L "$new" ] || [ ! -f "$new" ]; then
        echo "codex-review: WARNING: Codex left no usable login; the real one stays as it is." >&2
    elif cmp -s "$work/login" "$new"; then
        return 0
    elif ! node -e '// Only the tokens and their date may differ: not the account, no key added, no token gone.
        const fixed = (file) => {
            const { last_refresh, tokens, ...login } = JSON.parse(require("fs").readFileSync(file, "utf8"));
            const { id_token, access_token, refresh_token, ...account } = tokens;
            const present = [id_token, access_token, refresh_token].map((token) => {
                if (token !== undefined && (typeof token !== "string" || token === "")) throw new Error("broken token");
                return token !== undefined;
            });
            return { login, account, present };
        };
        require("assert").deepStrictEqual(fixed(process.argv[1]), fixed(process.argv[2]))' \
        "$work/login" "$new" 2>/dev/null; then
        echo "codex-review: WARNING: Codex left a broken login or one of another account; the real one stays as it is." >&2
    elif ! cmp -s "$work/login" "$login"; then
        echo "codex-review: WARNING: Codex renewed its login, but the real one has changed too and stays as it is." >&2
    else
        # mktemp makes it with mode 600; in the same folder, so that mv is atomic
        temporary=$(mktemp "$login.XXXXXX") && cat "$new" >"$temporary" && mv -f "$temporary" "$login" ||
            echo "codex-review: WARNING: could not save the login that Codex renewed. Run codex login if Codex asks for it." >&2
    fi
}

cleanup() {
    if [ ${#helpers[@]} -gt 0 ]; then
        kill "${helpers[@]}" 2>/dev/null || true
        wait "${helpers[@]}" 2>/dev/null || true
    fi
    restore_login || true
    [ -z "$canary" ] || rm -f "$canary"
    rm -rf "${work:?}"
}
trap cleanup EXIT
export_dir=$work/export
mkdir "$export_dir" "$work/objects" "$work/net" "$work/codex"

# --- 1. Export ---------------------------------------------------------------

# git, with the working tree staged in a temporary index. New blobs go into a
# temporary folder too, so the user's index and repository stay as they are.
objects=$(git rev-parse --path-format=absolute --git-path objects)
snapshot_git() {
    GIT_INDEX_FILE=$work/index GIT_OBJECT_DIRECTORY=$work/objects \
        GIT_ALTERNATE_OBJECT_DIRECTORIES=$objects git "$@"
}

# Stage the working tree as it is now and write the step's diff to $1.
# cp -p: git needs the index's own time to notice files changed just before it.
snapshot() {
    cp -p "$(git rev-parse --git-path index)" "$work/index" &&
        snapshot_git add -A &&
        snapshot_git diff --cached --merge-base --no-ext-diff --no-color main \
            -- . ':(exclude)docs/plans' >"$1"
}

# Stop on files git ignores although they are tracked, and on links to elsewhere.
check_export() {
    local link status=0
    (cd "$export_dir" && find . \( -type f -o -type l \) -printf '%P\0') >"$work/files"
    git check-ignore --no-index -z --stdin <"$work/files" >"$work/ignored" || status=$?
    [ "$status" -ne 0 ] || die "the export has files that git ignores: $(tr '\0' ' ' <"$work/ignored")"
    [ "$status" -eq 1 ] || die "could not check the export for ignored files"

    find "$export_dir" -type l -print0 >"$work/links"
    while IFS= read -r -d '' link; do
        [[ $(realpath -m "$link") == "$(realpath "$export_dir")"/* ]] ||
            die "the link ${link#"$export_dir"/} leads out of the export"
    done <"$work/links"
}

snapshot "$work/step.diff" || die "could not make the diff against main"
[ -s "$work/step.diff" ] || die "the diff against main is empty"
# The files themselves, not git's version of them, which can have other line
# endings. Entries with mode 160000 are repositories inside this one: left out.
snapshot_git ls-files -s -z | sed -z '/^160000 /d; s/^[^\t]*\t//' |
    xargs -0 -r cp -P --parents -t "$export_dir" -- || die "could not copy the files"
check_export
[[ -f $export_dir/$plan && $(realpath "$export_dir/$plan") == "$(realpath "$export_dir")"/* ]] ||
    die "the plan $plan is missing from the files git tracks or would track"
if [ -e "$export_dir/step.diff" ] || [ -L "$export_dir/step.diff" ]; then
    die "the repository has a step.diff of its own, the name the review needs for the diff"
fi
cp "$work/step.diff" "$export_dir/step.diff"

# --- 2. Fence ----------------------------------------------------------------

# Wait up to 10 s until a helper has made its socket or written its file.
wait_for() { # wait_for <pid> <path>
    local _
    for _ in {1..200}; do
        if [ -S "$2" ] || [ -s "$2" ]; then return 0; fi
        kill -0 "$1" 2>/dev/null || return 1
        sleep 0.05
    done
    return 1
}

node "$relay" out "$work/net/sock" "$work/relay.log" 2>"$work/relay.err" &
relay_pid=$!
helpers+=("$relay_pid")
wait_for "$relay_pid" "$work/net/sock" || die "the relay did not start, Codex was not started: $(cat "$work/relay.err")"

cp "$login" "$work/codex/auth.json"
chmod 600 "$work/codex/auth.json"
cp "$work/codex/auth.json" "$work/login"

# Run a command in the fence. The test below and the review both use it.
relay_port=3128 # inside the fence, which has its own 127.0.0.1
fence() {
    bwrap --unshare-pid --unshare-ipc --unshare-net --unshare-uts --hostname fence --die-with-parent --new-session \
        --ro-bind /usr /usr \
        --symlink usr/bin /bin --symlink usr/sbin /sbin \
        --symlink usr/lib /lib --symlink usr/lib64 /lib64 \
        --ro-bind /etc/ssl/certs /etc/ssl/certs --ro-bind /etc/ld.so.cache /etc/ld.so.cache \
        --ro-bind-try /etc/alternatives /etc/alternatives \
        --ro-bind "$work/net" /run/relay --ro-bind "$relay" /run/relay.js \
        --proc /proc --dev /dev \
        --tmpfs /tmp --tmpfs "$HOME" \
        --ro-bind "$package" "$package" \
        --bind "$work/codex" "$HOME/.codex" \
        --ro-bind "$export_dir" /review --chdir /review \
        --clearenv --setenv HOME "$HOME" --setenv PATH /usr/bin:/bin \
        --setenv HTTPS_PROXY "http://127.0.0.1:$relay_port" \
        --setenv https_proxy "http://127.0.0.1:$relay_port" \
        node /run/relay.js in /run/relay/sock "$relay_port" "$@"
}

# --- 3. Test the fence -------------------------------------------------------

mkdir -p "$main_checkout/out"
canary=$(mktemp "$main_checkout/out/codex-canary.XXXXXX")

# A server on this computer, which must be out of reach inside the fence.
node -e 'const server = require("net").createServer((socket) => socket.end());
server.listen(0, "127.0.0.1", () => require("fs").writeFileSync(process.argv[1], `${server.address().port}`))' \
    "$work/port" &
helpers+=("$!")
wait_for "$!" "$work/port" || die "the server for the fence test did not start, Codex was not started"
port=$(<"$work/port")
(exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null ||
    die "the server for the fence test does not answer, Codex was not started"

# shellcheck disable=SC2016 # expanded inside the fence
fence_test='
bad=0 port=$1 relay_port=$2
shift 2
for path; do
    if [ -e "$path" ] || [ -L "$path" ]; then echo "visible: $path"; bad=1; fi
done
codex_home=$(ls -A "$HOME/.codex")
if [ "$codex_home" != auth.json ]; then echo "not only auth.json in ~/.codex:" $codex_home; bad=1; fi
if [ "$(uname -n)" != fence ]; then echo "visible: the name of this computer"; bad=1; fi
for path in /etc/* /etc/ssl/*; do
    case $path in
        /etc/ssl | /etc/ssl/certs | /etc/ld.so.cache | /etc/alternatives) ;;
        *) echo "visible: $path"; bad=1 ;;
    esac
done
if mktemp -p /review >/dev/null 2>&1; then echo "writable: /review"; bad=1; fi
if ! head -c 1 /review/step.diff >/dev/null 2>&1; then echo "not readable: /review/step.diff"; bad=1; fi
if (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null; then echo "reachable: a server on this computer"; bad=1; fi
answer="no answer"
if exec 3<>"/dev/tcp/127.0.0.1/$relay_port"; then
    printf "CONNECT 127.0.0.1:%s HTTP/1.1\r\nHost: test\r\n\r\n" "$port" >&3
    read -r -t 5 answer <&3
fi
if [[ $answer != "HTTP/1.1 403 "* ]]; then echo "not refused by the relay: a server on this computer ($answer)"; bad=1; fi
exit $bad'
if ! problems=$(fence /bin/bash -c "$fence_test" bash "$port" "$relay_port" "$canary" "$main_checkout" "$checkout" \
    "$HOME/.config" "$HOME/.local/share" "$HOME/.ssh" </dev/null 2>&1); then
    die "the fence failed its test, Codex was not started:"$'\n'"$problems"
fi
: >"$work/relay.log" # from here on it has only what Codex asks for

if $check_only; then
    echo "codex-review: check only. The export is made and the fence holds. Codex was not started."
    exit 0
fi

# --- 4. Review ---------------------------------------------------------------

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
status=0
SECONDS=0
# timeout runs inside, so when it ends the fence takes all of Codex's processes with it.
fence timeout -k 10 600 "$codex" exec --ignore-user-config --sandbox danger-full-access \
    --skip-git-repo-check --ephemeral --ignore-rules --web-search disabled --no-subagents \
    --effort high -C /review - \
    <"$work/prompt" >"$work/answer" 2>"$result/review.log" || status=$?
seconds=$SECONDS
cp "$work/relay.log" "$result/relay.log"

# --- 5. Result ---------------------------------------------------------------

[ "$status" -ne 124 ] || die "no review: Codex was stopped after 10 minutes. Log: $result/review.log"
[ "$status" -eq 0 ] || die "no review: Codex failed with status $status. Log: $result/review.log"$'\n'"$(tail -n 5 "$result/review.log")"
grep -q '[^[:space:]]' "$work/answer" || die "no review: Codex gave an empty answer. Log: $result/review.log"
cp "$work/answer" "$result/review.md"

model=$(sed -n 's/^model: //p;T;q' "$result/review.log")
echo "Codex review of $step: model ${model:-unknown}, $((seconds / 60)) min $((seconds % 60)) s, saved in $result/review.md"
if ! snapshot "$work/now.diff" || ! cmp -s "$work/step.diff" "$work/now.diff"; then
    echo "WARNING: the diff has changed since this review started; the review is of the older one."
fi
echo
cat "$result/review.md"
