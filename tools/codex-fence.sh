# The fence that OpenAI's Codex runs in, for tools/codex-review.sh and
# tools/codex-write.sh. They source this file and call, in this order:
#
#   enter_checkout <step>            sets checkout, result (out/<step>/codex)
#   prepare                          temporary folder $work, clean-up on exit
#   make_diff, export_files          $work/step.diff, $export_dir
#   close_fence read-only|writable   what Codex may do to /review, the export
#   ask_limits                       how much of Codex's limits is used
#   run_codex <effort> <model> <log> $work/prompt to $work/answer
#   report_usage <log>               print tokens and limits after the run
#
# Codex sees a copy of the files git tracks (or would track) and step.diff, and
# runs inside a fence made with bwrap. The project folder with its ignored files
# (such as data/ and out/) and the rest of the home folder don't exist in there.
# Of /etc it sees only certificates and what programs need to start: no user or
# host names. Of ~/.codex it gets a temporary copy of the login (auth.json) and nothing else.
# If Codex renews the login, the new one goes back to the real folder. There is no
# network in there either, except through codex-review-relay.js, which connects
# to OpenAI's hosts only: servers on this computer or its network can't be reached.
# Before every run the fence is tested; if a private path is visible or a
# server on this computer can be reached, the script stops and Codex is not
# started. Codex's own sandbox can't start inside the fence, and its settings
# can't be relied on, so neither is used.
#
# Left open: commands that Codex runs can read its login, but can send it nowhere
# except to OpenAI. They can also change it; a changed login is taken back only if
# nothing but its tokens and their date differ.
#
# Tests: tools/codex-review-test.sh, tools/codex-write-test.sh
# shellcheck shell=bash

# ADAPT: Codex's models and efforts. An empty model is Codex's own default. If
# OpenAI no longer offers a model, the run fails with Codex's message: then the
# setting needs a new name.
review_model=
review_effort=high
write_model=gpt-6.2-sol
write_effort=low
# ADAPT: above these used shares (percent) of the five-hour and the weekly limit
# Codex writes nothing, which keeps the rest for reviews.
write_until_5h=75
write_until_week=85

# What a step's diff is made against: main, or for a step on top of one that is not
# merged yet, that one's branch.
review_base=${REVIEW_BASE:-main}

me=$(basename "$0" .sh) # for messages
relay=$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")/codex-review-relay.js

die() {
    echo "$me: $*" >&2
    exit 1
}

# Go to the top of the checkout and set the folder for the step's results.
enter_checkout() { # enter_checkout <step>
    [[ $1 =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || die "'$1' is not a step name. $usage"
    checkout=$(git rev-parse --show-toplevel)
    cd "$checkout"
    result=out/$1/codex
    # Results are deleted and written there: not in a folder that a link leads to.
    [ "$(realpath -m "$result")" = "$(realpath "$checkout")/$result" ] || die "a link in $result leads elsewhere"
    # The script may run in a worktree; the private data is in the main checkout.
    main_checkout=$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")
}

canary=""
helpers=() # processes to end with the script

# Find the programs and the login, and make the temporary folder.
prepare() {
    command -v bwrap >/dev/null || die "bwrap is missing (Ubuntu package: bubblewrap)"
    codex=$(command -v codex) || die "codex is missing (npm package: @openai/codex)"
    codex=$(readlink -f "$codex")
    package=${codex%%/@openai/codex/*}/@openai/codex
    [[ $codex == "$package"/* ]] || die "$codex is not in an npm package folder @openai/codex"
    login=$(readlink -m "$HOME/.codex/auth.json")
    [ -f "$login" ] || die "there is no login (~/.codex/auth.json): run codex login"

    work=$(mktemp -d)
    trap cleanup EXIT
    export_dir=$work/export
    mkdir "$export_dir" "$work/objects" "$work/net" "$work/codex"
    objects=$(git rev-parse --path-format=absolute --git-path objects)
}

# Put a login that Codex renewed back into the real folder. mv takes the file
# out of the folder Codex can write to before it is looked at.
restore_login() {
    local new=$work/login.new temporary
    [ -e "$work/login" ] || return 0
    if ! mv -T "$work/codex/auth.json" "$new" || [ -L "$new" ] || [ ! -f "$new" ]; then
        echo "$me: WARNING: Codex left no usable login; the real one stays as it is." >&2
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
        echo "$me: WARNING: Codex left a broken login or one of another account; the real one stays as it is." >&2
    else
        ( # One run at a time. Codex itself takes no lock.
            if ! flock 9; then
                echo "$me: WARNING: could not lock the login; what Codex renewed is not saved. Run codex login if Codex asks for it." >&2
                exit
            fi
            if ! cmp -s "$work/login" "$login"; then
                echo "$me: WARNING: Codex renewed its login, but the real one has changed too and stays as it is." >&2
                exit
            fi
            # mktemp makes it with mode 600; in the same folder, so that mv is atomic
            temporary=$(mktemp "$login.XXXXXX") && cat "$new" >"$temporary" && mv -f "$temporary" "$login" ||
                echo "$me: WARNING: could not save the login that Codex renewed. Run codex login if Codex asks for it." >&2
        ) 9<"$(dirname "$login")"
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

# --- Export ------------------------------------------------------------------

# git, with the working tree staged in a temporary index. New blobs go into a
# temporary folder too, so the user's index and repository stay as they are.
snapshot_git() {
    GIT_INDEX_FILE=$work/index GIT_OBJECT_DIRECTORY=$work/objects \
        GIT_ALTERNATE_OBJECT_DIRECTORIES=$objects git "$@"
}

# Stage the working tree as it is now and write the step's diff to $1.
# cp -p: git needs the index's own time to notice files changed just before it.
snapshot() {
    cp -p "$(git rev-parse --git-path index)" "$work/index" &&
        snapshot_git add -A &&
        snapshot_git diff --cached --merge-base --no-ext-diff --no-color "$review_base" \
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

make_diff() {
    snapshot "$work/step.diff" || die "could not make the diff against $review_base"
}

export_files() {
    # The files themselves, not git's version of them, which can have other line
    # endings. Entries with mode 160000 are repositories inside this one: left out.
    snapshot_git ls-files -s -z | sed -z '/^160000 /d; s/^[^\t]*\t//' |
        xargs -0 -r cp -P --parents -t "$export_dir" -- || die "could not copy the files"
    check_export
}

# --- Fence -------------------------------------------------------------------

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

# Run a command in the fence. The test below and Codex both use it.
review_bind=--ro-bind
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
        "$review_bind" "$export_dir" /review --chdir /review \
        --clearenv --setenv HOME "$HOME" --setenv PATH /usr/bin:/bin \
        --setenv HTTPS_PROXY "http://127.0.0.1:$relay_port" \
        --setenv https_proxy "http://127.0.0.1:$relay_port" \
        node /run/relay.js in /run/relay/sock "$relay_port" "$@"
}

# shellcheck disable=SC2016 # expanded inside the fence
fence_test='
bad=0 port=$1 relay_port=$2 review_bind=$3
shift 3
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
if new=$(mktemp -p /review 2>/dev/null); then
    rm "$new"
    if [ "$review_bind" != --bind ]; then echo "writable: /review"; bad=1; fi
elif [ "$review_bind" = --bind ]; then
    echo "not writable: /review"
    bad=1
fi
if ! head -c 1 /review/step.diff >/dev/null 2>&1; then echo "not readable: /review/step.diff"; bad=1; fi
if (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null; then echo "reachable: a server on this computer"; bad=1; fi
answer="no answer"
if exec 3<>"/dev/tcp/127.0.0.1/$relay_port"; then
    printf "CONNECT 127.0.0.1:%s HTTP/1.1\r\nHost: test\r\n\r\n" "$port" >&3
    read -r -t 5 answer <&3
fi
if [[ $answer != "HTTP/1.1 403 "* ]]; then echo "not refused by the relay: a server on this computer ($answer)"; bad=1; fi
exit $bad'

# Complete the export with the diff, start the relay and test the fence. With
# writable, commands in the fence can change the export, which is a copy.
close_fence() { # close_fence read-only|writable
    case $1 in
        read-only) review_bind=--ro-bind ;;
        writable) review_bind=--bind ;;
        *) die "close_fence: read-only or writable" ;;
    esac
    local relay_pid port problems
    if [ -e "$export_dir/step.diff" ] || [ -L "$export_dir/step.diff" ]; then
        die "the repository has a step.diff of its own, the name Codex needs for the diff"
    fi
    cp "$work/step.diff" "$export_dir/step.diff"

    node "$relay" out "$work/net/sock" "$work/relay.log" 2>"$work/relay.err" &
    relay_pid=$!
    helpers+=("$relay_pid")
    wait_for "$relay_pid" "$work/net/sock" || die "the relay did not start, Codex was not started: $(cat "$work/relay.err")"

    cp "$login" "$work/codex/auth.json"
    chmod 600 "$work/codex/auth.json"
    cp "$work/codex/auth.json" "$work/login"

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

    if ! problems=$(fence /bin/bash -c "$fence_test" bash "$port" "$relay_port" "$review_bind" "$canary" "$main_checkout" "$checkout" \
        "$HOME/.config" "$HOME/.local/share" "$HOME/.ssh" </dev/null 2>&1); then
        die "the fence failed its test, Codex was not started:"$'\n'"$problems"
    fi
    : >"$work/relay.log" # from here on it has only what Codex asks for
}

# --- Codex -------------------------------------------------------------------

# Asks Codex for its limits and prints the used shares, in whole percent. It
# speaks to codex app-server, which starts no model for this.
limits_query='
const server = require("child_process").spawn(process.argv[1], ["app-server"], { stdio: ["pipe", "pipe", "ignore"] });
const send = (message) => server.stdin.write(JSON.stringify(message) + "\n");
server.on("error", () => process.exit(1)).on("exit", () => process.exit(1));
server.stdin.on("error", () => {});
require("readline").createInterface({ input: server.stdout }).on("line", (line) => {
    let message;
    try { message = JSON.parse(line); } catch { return; }
    if (message.id === 1) {
        send({ method: "initialized" });
        send({ id: 2, method: "account/rateLimits/read" });
    } else if (message.id === 2) {
        const { primary, secondary } = message.result.rateLimits;
        console.log(Math.ceil(primary.usedPercent), Math.ceil(secondary.usedPercent));
        process.exit();
    }
});
send({ id: 1, method: "initialize", params: { clientInfo: { name: "limits", version: "1" } } });'

# Set used_5h and used_week, both empty if there is no answer within 10 s, and
# limits, which says it in words. After close_fence, as it runs in the fence.
ask_limits() {
    local answer
    used_5h="" used_week="" limits="unknown, Codex did not answer"
    answer=$(fence timeout -k 1 10 node -e "$limits_query" "$codex" </dev/null 2>/dev/null) || true
    # Codex may have left files of its own. The run gets the login only.
    find "$work/codex" -mindepth 1 ! -path "$work/codex/auth.json" -delete 2>/dev/null || true
    [[ $answer =~ ^[0-9]+\ [0-9]+$ ]] || return 0
    read -r used_5h used_week <<<"$answer"
    limits="$used_5h % of five hours, $used_week % of the week"
}

# Give Codex $work/prompt. Its answer goes to $work/answer and its output to
# <log>. Sets status, seconds and model; codex_problem says what went wrong.
run_codex() { # run_codex <effort> <model, can be empty> <log>
    : >"$work/relay.log" # without what ask_limits asked for
    status=0
    SECONDS=0
    # timeout runs inside, so when it ends the fence takes all of Codex's processes with it.
    fence timeout -k 10 600 "$codex" exec --ignore-user-config --sandbox danger-full-access \
        --skip-git-repo-check --ephemeral --ignore-rules --web-search disabled --no-subagents \
        --effort "$1" ${2:+--model "$2"} -C /review - \
        <"$work/prompt" >"$work/answer" 2>"$3" || status=$?
    seconds=$SECONDS
    model=$(sed -n 's/^model: //p;T;q' "$3")
}

# Print the tokens of the run and what is used of the limits now. Save relay.log
# first: this asks through the relay again.
report_usage() { # report_usage <log>
    local tokens before=$limits
    # The last one, as the log quotes the prompt too.
    tokens=$(grep -A 1 -x 'tokens used' "$1" | tail -n 1 | grep -xE '[0-9.,]+') || tokens=unknown
    ask_limits
    echo "Codex's tokens: $tokens. Limits used: $limits (before: $before)"
}

# Why the run gave no result, or nothing if it did.
codex_problem() { # codex_problem <log>
    if [ "$status" -eq 124 ]; then
        echo "Codex was stopped after 10 minutes. Log: $1"
    elif [ "$status" -ne 0 ]; then
        echo "Codex failed with status $status. Log: $1"
        tail -n 5 "$1"
    elif ! grep -q '[^[:space:]]' "$work/answer"; then
        echo "Codex gave an empty answer. Log: $1"
    fi
}
