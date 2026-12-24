# Shared by tools/codex-review-test.sh and tools/codex-write-test.sh, which source
# it: a made-up repository, a made-up home folder with a made-up login and a fake
# codex, so that no test needs a model, the network or the real ones. Before
# calling these, a test sets:
#
#   script        the script it tests; $target can be a changed copy of it
#   codex_log     where that script puts Codex's output, in the made-up checkout
#   run_default   a function: run with the arguments of an ordinary run
# shellcheck shell=bash

tools=$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")
relay=$tools/codex-review-relay.js
fence=$tools/codex-fence.sh
all=$(mktemp -d)
trap 'rm -rf "${all:?}"' EXIT

for name in $(compgen -e); do
    case $name in GIT_* | XDG_* | CODEX_*) unset "$name" ;; esac
done
export GIT_CONFIG_NOSYSTEM=1
plan=docs/plans/s1-plan.md

failed=0
check() { # check <what> <command...>
    local what=$1
    shift
    if "$@"; then
        echo "ok    $what"
    else
        echo "FAIL  $what"
        failed=1
    fi
}
not() { ! "$@"; }
has() { grep -qF -- "$2" "$1"; }       # has <file> <text>
has_line() { grep -qxF -- "$2" "$1"; } # has_line <file> <whole line>
exists() { [ -e "$1" ] || [ -L "$1" ]; }

# Run the script (or $target), keep its output and status. What the fake codex
# recorded is unpacked from its log into $seen.
run() {
    [ "$HOME" = "$root/home" ] || exit 2 # never the real home folder
    rm -rf "${seen:?}" "$codex_log"
    mkdir "$seen"
    status=0
    "$target" "$@" >"$root/output" 2>&1 || status=$?
    if started; then sed -n 's/^SEEN //p' "$codex_log" | base64 -d | tar -xz -C "$seen"; fi
}
started() { [ -e "$codex_log" ] && has "$codex_log" "SEEN "; }
stopped_before_codex() { # stopped_before_codex <text of the message>
    [ "$status" -ne 0 ] && not started && has "$root/output" "$1"
}
# While the script runs: wait until codex has started, then run a command.
once_started() {
    (
        for _ in {1..100}; do started && break; sleep 0.1; done
        "$@"
    ) &
}

# --- A made-up home folder, repository and codex -----------------------------

setup() { # setup <group>; ends in a worktree with a change to review
    root=$all/$1
    export HOME=$root/home PATH=$root/home/.local/bin:/usr/bin:/bin
    export TMPDIR=$root/tmp # the script's temporary folders, to see that none is left
    repo=$HOME/project
    worktree=$HOME/worktree
    seen=$root/seen
    target=$script
    mkdir -p "$TMPDIR" "$HOME"/{.config,.local/share,.local/bin,.ssh,.codex,.claude/agents} "$repo"
    touch "$HOME"/{.config,.local/share,.ssh}/private "$HOME/.codex/config.toml"
    login=$HOME/.codex/auth.json
    echo '{"tokens": {"account_id": "mine", "access_token": "first"}}' >"$login"
    chmod 600 "$login"
    printf -- '---\nname: reviewer\n---\nReview the change.\n' >"$HOME/.claude/agents/reviewer.md"

    # Codex can write to nothing outside the fence. The fake one gets its orders
    # from files in its own package folder (orders/) and reports in its log.
    package=$HOME/.local/lib/node_modules/@openai/codex
    orders=$package/orders
    mkdir -p "$package/bin" "$orders"
    ln -s "$package/bin/codex" "$HOME/.local/bin/codex"
    cat >"$package/bin/codex" <<'FAKE'
#!/usr/bin/env bash
orders=$(dirname "$(dirname "$0")")/orders
mkdir /tmp/seen
env >/tmp/seen/env
echo "$*" >/tmp/seen/arguments
cat >/tmp/seen/prompt
cp -r /review /tmp/seen/review
if new=$(mktemp -p /review 2>/dev/null); then rm "$new"; touch /tmp/seen/writable; fi
ls -A ~/.codex >/tmp/seen/codex-home
cp ~/.codex/auth.json /tmp/seen/login
while read -r path; do [ ! -e "$path" ] || echo "$path"; done <"$orders/private-paths" >/tmp/seen/visible
if [ -e "$orders/new-login" ] || [ -L "$orders/new-login" ]; then
    cp -P "$orders/new-login" ~/.codex/new
    mv ~/.codex/new ~/.codex/auth.json
fi
if [ -e "$orders/write" ]; then (cd /review && . "$orders/write"); fi
echo "model: fake-model" >&2
echo "SEEN $(tar -cz -C /tmp/seen . | base64 -w0)" >&2
case $(cat "$orders/mode") in
    fail) echo "half an answer"; echo "the fake failed" >&2; exit 3 ;;
    empty) echo ;;
    wait) for _ in {1..100}; do [ -e "$orders/go" ] && break; sleep 0.1; done; echo "Finding one" ;;
    reconnect) for _ in {1..300}; do (exec 3<>/dev/tcp/127.0.0.1/3128); sleep 0.1; done ;;
    *) echo "Finding one" ;;
esac
FAKE
    chmod +x "$package/bin/codex"
    echo ok >"$orders/mode"
    printf '%s\n' "$repo" "$worktree" "$HOME"/{.config,.local/share,.ssh,.claude} >"$orders/private-paths"

    git config --global user.name Test
    git config --global user.email test@example.invalid
    git config --global init.defaultBranch main
    cd "$repo"
    git init -q
    mkdir -p data docs/plans src
    printf 'data/\nout/\n' >.gitignore
    echo "secret-content" >data/secret.txt
    echo "The plan" >"$plan"
    echo "old line" >src/changed.txt
    echo "deleted line" >src/deleted.txt
    echo "same" >src/same.txt
    git add -A
    git commit -qm base
    git worktree add -q -b step "$worktree"
    cd "$worktree"
    mkdir data
    echo "secret-content" >data/secret.txt
    change
}
change() {
    echo "new line" >src/new.txt
    echo "changed line" >src/changed.txt
    rm -f src/deleted.txt
}

nothing_left() {
    check "no canary is left in the main checkout" [ -z "$(ls "$repo/out")" ]
    check "no temporary folder is left" [ -z "$(ls "$TMPDIR")" ]
    check "no helper process is left" [ -z "$(pgrep -f "$TMPDIR")" ]
}

# --- An open fence -----------------------------------------------------------

# Copy the scripts and the relay to a folder.
copy_tools() { # copy_tools <folder>
    mkdir -p "$1"
    cp "$tools"/codex-*.{sh,js,md} "$1"
}

# Run a copy of the scripts and relay, one of them changed with a sed expression.
open_fence() { # open_fence <what> <expected message> <sed expression> [<file to change>]
    local file=${4:-$fence}
    copy_tools "$root/opened"
    sed -i "$3" "$root/opened/$(basename "$file")"
    check "(the copy has $1)" not cmp -s "$file" "$root/opened/$(basename "$file")"
    target=$root/opened/$(basename "$script")
    run_default
    target=$script
    check "$1 stops it" stopped_before_codex "$2"
}
review_mount='"$review_bind" "$export_dir" /review'
also_mounted() { echo "s|$review_mount|--ro-bind $1 $1 &|"; }

# --- Run the groups side by side ---------------------------------------------

run_groups() { # run_groups <group>...; each is a function test_<group>
    local groups=("$@") pids=() group i status
    for group in "${groups[@]}"; do
        (
            setup "$group"
            "test_$group"
            exit $((failed * 10)) # any other status: the group broke off
        ) >"$all/$group.txt" 2>&1 </dev/null &
        pids+=("$!")
    done
    for i in "${!groups[@]}"; do
        status=0
        wait "${pids[$i]}" || status=$?
        echo "--- ${groups[$i]}"
        cat "$all/${groups[$i]}.txt"
        if [ "$status" -ne 0 ]; then
            failed=1
            [ "$status" -eq 10 ] || echo "FAIL  the group ${groups[$i]} broke off"
        fi
    done

    echo
    if [ "$failed" -ne 0 ]; then
        echo "$(basename "$0" .sh): FAILED"
        exit 1
    fi
    echo "$(basename "$0" .sh): all passed in $SECONDS s"
}
