#!/usr/bin/env bash
# Tests for tools/codex-review.sh, without a model or network: a made-up
# repository, a made-up home folder and a fake codex that records what it sees.
# Takes about 15 s. Needs bwrap and node.
set -euo pipefail

script=$(dirname "$(readlink -f "$0")")/codex-review.sh
relay=$(dirname "$script")/codex-review-relay.js
root=$(mktemp -d)
relay_pid=""
trap '[ -z "$relay_pid" ] || kill "$relay_pid" 2>/dev/null || true; rm -rf "${root:?}"' EXIT

for name in $(compgen -e); do
    case $name in GIT_* | XDG_* | CODEX_*) unset "$name" ;; esac
done
export HOME=$root/home PATH=$root/home/.local/bin:/usr/bin:/bin GIT_CONFIG_NOSYSTEM=1
export TMPDIR=$root/tmp # the script's temporary folders, to see that none is left
mkdir "$TMPDIR"
repo=$HOME/project
worktree=$HOME/worktree
seen=$HOME/.codex/seen # the fake codex writes here; ~/.codex is its only writable folder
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

# Run the script (or $target), keep its output and status.
target=$script
run() {
    rm -rf "${seen:?}"
    mkdir "$seen"
    status=0
    "$target" "$@" >"$root/output" 2>&1 || status=$?
}
stopped_before_codex() { # stopped_before_codex <text of the message>
    [ "$status" -ne 0 ] && not exists "$seen/started" && has "$root/output" "$1"
}

# --- A made-up home folder, repository and codex -----------------------------

mkdir -p "$HOME"/{.config,.local/share,.local/bin,.ssh,.codex,.claude/agents} "$repo"
touch "$HOME"/{.config,.local/share,.ssh}/private
printf -- '---\nname: reviewer\n---\nReview the change.\n' >"$HOME/.claude/agents/reviewer.md"

package=$HOME/.local/lib/node_modules/@openai/codex
mkdir -p "$package/bin"
ln -s "$package/bin/codex" "$HOME/.local/bin/codex"
cat >"$package/bin/codex" <<'FAKE'
#!/usr/bin/env bash
env >~/.codex/seen/env
cat >~/.codex/seen/prompt
cp -r /review ~/.codex/seen/review
while read -r path; do [ ! -e "$path" ] || echo "$path"; done <~/.codex/private-paths >~/.codex/seen/visible
echo "model: fake-model" >&2
touch ~/.codex/seen/started
case $(cat ~/.codex/mode) in
    fail) echo "half an answer"; echo "the fake failed" >&2; exit 3 ;;
    empty) echo ;;
    wait) for _ in {1..100}; do [ -e ~/.codex/seen/go ] && break; sleep 0.1; done; echo "Finding one" ;;
    reconnect) for _ in {1..100}; do (exec 3<>/dev/tcp/127.0.0.1/3128); sleep 0.1; done ;;
    *) echo "Finding one" ;;
esac
FAKE
chmod +x "$package/bin/codex"
mode=$HOME/.codex/mode
echo ok >"$mode"
printf '%s\n' "$repo" "$worktree" "$HOME"/{.config,.local/share,.ssh,.claude} >"$HOME/.codex/private-paths"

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

index=$(git rev-parse --git-path index)
index_before=$(sha256sum "$index")
objects_before=$(find "$repo/.git/objects" -type f | sort)

# --- Nothing to review -------------------------------------------------------

echo "The plan, changed" >"$plan"
run s1 "$plan"
check "an empty diff stops it (a changed plan doesn't count)" stopped_before_codex "diff against main is empty"

echo "new line" >src/new.txt
echo "changed line" >src/changed.txt
rm src/deleted.txt
run s1 docs/plans/none.md
check "a missing plan stops it" stopped_before_codex "plan docs/plans/none.md is missing"

# --- A review ----------------------------------------------------------------

run s1 "$plan"
check "the review succeeds" [ "$status" -eq 0 ]
check "the export has the new file" has "$seen/review/src/new.txt" "new line"
check "the export has the changed file as it is now" has "$seen/review/src/changed.txt" "changed line"
check "the export has the unchanged file" exists "$seen/review/src/same.txt"
check "the export leaves out the deleted file" not exists "$seen/review/src/deleted.txt"
check "the export leaves out the ignored file" not exists "$seen/review/data"
check "the diff has the new file" has "$seen/review/step.diff" "+new line"
check "the diff has the change" has "$seen/review/step.diff" "+changed line"
check "the diff has the deletion" has "$seen/review/step.diff" "-deleted line"
check "the diff leaves out the plan" not has "$seen/review/step.diff" "The plan"
check "the diff leaves out the ignored file" not has "$seen/review/step.diff" "secret"
check "the index is unchanged" [ "$(sha256sum "$index")" = "$index_before" ]
check "the repository got no new objects" [ "$(find "$repo/.git/objects" -type f | sort)" = "$objects_before" ]
check "codex sees neither the project nor private folders" not [ -s "$seen/visible" ]
check "codex gets no variables beyond HOME, PATH, the relay and the shell's own" \
    [ "$(cut -d= -f1 "$seen/env" | LC_ALL=C sort | tr '\n' ' ')" = "HOME HTTPS_PROXY PATH PWD SHLVL _ https_proxy " ]
check "codex is sent to the relay" [ "$(grep -ci '^https_proxy=http://127.0.0.1:3128$' "$seen/env")" = 2 ]
check "the prompt has the reviewer's instructions" has "$seen/prompt" "Review the change."
check "the prompt leaves out the front matter" not has "$seen/prompt" "name: reviewer"
check "the prompt names the plan" has "$seen/prompt" "/review/$plan"
check "the review is stored" has out/s1/codex/review.md "Finding one"
check "the log is stored" has out/s1/codex/review.log "fake-model"
check "the relay's log is stored, without the fence test" [ -e out/s1/codex/relay.log -a ! -s out/s1/codex/relay.log ]
check "the review is printed" has "$root/output" "Finding one"
check "the model is printed" has "$root/output" "model fake-model"
check "no warning when the diff is the same" not has "$root/output" "WARNING"

mkdir -p .claude/agents
echo "The project's own reviewer." >.claude/agents/reviewer.md
run s1 "$plan"
check "the project's reviewer.md comes first" has "$seen/prompt" "The project's own reviewer."
rm .claude/agents/reviewer.md

run --check s1 "$plan"
check "--check passes" [ "$status" -eq 0 ]
check "--check says so" has "$root/output" "check only"
check "--check doesn't start codex" not exists "$seen/started"

# --- Failed runs and a changed diff ------------------------------------------

echo empty >"$mode"
run s1 "$plan"
check "an empty answer is an error" [ "$status" -ne 0 ]
check "an empty answer is reported" has "$root/output" "empty answer"
check "an older review doesn't stay behind" not exists out/s1/codex/review.md

echo fail >"$mode"
run s1 "$plan"
check "a failing codex is an error" [ "$status" -ne 0 ]
check "a failing codex is reported with its message" has "$root/output" "the fake failed"
check "codex's exit status comes through the relay" has "$root/output" "status 3"
check "half an answer is not stored as a review" not exists out/s1/codex/review.md

echo wait >"$mode"
rm -f "$seen/started"
(
    for _ in {1..100}; do [ -e "$seen/started" ] && break; sleep 0.1; done
    echo "later line" >>src/new.txt
    touch "$seen/go"
) &
run s1 "$plan"
wait
check "a diff changed during the review gives a warning" has "$root/output" "WARNING: the diff has changed"
check "the review is still printed" has "$root/output" "Finding one"
echo ok >"$mode"

echo reconnect >"$mode"
rm -f "$seen/started"
(
    for _ in {1..100}; do [ -e "$seen/started" ] && break; sleep 0.1; done
    pkill -f "codex-review-relay.js out $TMPDIR"
) &
before=$SECONDS
run s1 "$plan"
wait
check "a relay that dies during the review is an error" [ "$status" -ne 0 ]
check "it is reported" has "$root/output" "the relay outside the fence is gone"
check "it ends the review at once" [ $((SECONDS - before)) -lt 5 ]
echo ok >"$mode"

# --- The relay ---------------------------------------------------------------

# The real relay in a network of its own, so it can't reach anyone. Its
# connections go to a made-up server that sends back what it gets, except those
# to auth.openai.com, which fail.
cat >"$root/ask.js" <<'JS' # print the status of the answer and what comes back through the tunnel
const [, , path, request] = process.argv;
const socket = require("net").connect(path);
let got = "";
socket.setTimeout(5000, () => process.exit(1));
socket.on("error", () => process.exit(1));
socket.on("data", (data) => {
  if (!got && String(data).includes(" 200 ")) socket.end("ping");
  got += data;
});
socket.on("close", () => console.log(got.split(" ")[1], got.split("\r\n\r\n").pop()));
socket.write(`${request} HTTP/1.1\r\nHost: test\r\n\r\n`);
JS
cat >"$root/start.js" <<'JS'
const net = require("net");
const [node, , relay, ...args] = process.argv;
const connect = net.connect;
const echo = net.createServer({ allowHalfOpen: true }, (socket) => socket.pipe(socket));
echo.listen(0, "127.0.0.1", () => {
  net.connect = ({ host, port, ...options }) =>
    connect({ ...options, host: "127.0.0.1", port: host === "auth.openai.com" || port !== 443 ? 1 : echo.address().port });
  process.argv = [node, relay, ...args];
  require(relay);
});
JS
bwrap --dev-bind / / --proc /proc --unshare-pid --unshare-net --die-with-parent \
    node "$root/start.js" "$relay" out "$root/sock" "$root/relay.log" &
relay_pid=$!
for _ in {1..100}; do [ -S "$root/sock" ] && break; sleep 0.05; done

answers() { # answers <request> <status and echoed text>
    [ "$(node "$root/ask.js" "$root/sock" "$1")" = "$2" ]
}
check "the relay connects to chatgpt.com:443" answers "CONNECT chatgpt.com:443" "200 ping"
check "the relay connects to api.openai.com:443" answers "CONNECT api.openai.com:443" "200 ping"
check "the relay allows auth.openai.com:443; no connection is a 502" answers "CONNECT auth.openai.com:443" "502 "
for host in chatgpt.com.example.org:443 notchatgpt.com:443 openai.com:443 chatgpt.com:80 chatgpt.com:4430 \
    chatgpt.com 127.0.0.1:443 localhost:443; do
    check "the relay refuses $host" answers "CONNECT $host" "403 "
    check "and logs it" has_line "$root/relay.log" "refused $host"
done
check "the relay refuses a plain request" answers "GET http://chatgpt.com/" "403 "
check "and logs it" has_line "$root/relay.log" "refused GET http://chatgpt.com/"
check "allowed targets are logged" has_line "$root/relay.log" "allowed chatgpt.com:443"
check "exactly three targets were allowed" [ "$(grep -c '^allowed ' "$root/relay.log")" = 3 ]
kill "$relay_pid"
wait "$relay_pid" 2>/dev/null || true
relay_pid=""

# --- A bad export ------------------------------------------------------------

ln -s "$repo/data" src/link
run s1 "$plan"
check "an absolute link out of the export stops it" stopped_before_codex "src/link leads out"
ln -sfn ../../elsewhere src/link
run s1 "$plan"
check "a relative link out of the export stops it" stopped_before_codex "src/link leads out"
ln -sfn same.txt src/link
run --check s1 "$plan"
check "a link inside the export is fine" [ "$status" -eq 0 ]
rm src/link

git add -f data/secret.txt
run s1 "$plan"
check "a tracked file that git ignores stops it" stopped_before_codex "data/secret.txt"
git rm -q --cached data/secret.txt

# --- An open fence -----------------------------------------------------------

# Run a copy of the script and relay, one of them changed with a sed expression.
open_fence() { # open_fence <what> <expected message> <sed expression> [<file to change>]
    local file=${4:-$script}
    mkdir -p "$root/opened"
    cp "$script" "$relay" "$root/opened"
    sed -i "$3" "$root/opened/$(basename "$file")"
    check "(the copy has $1)" not cmp -s "$file" "$root/opened/$(basename "$file")"
    target=$root/opened/codex-review.sh
    run s1 "$plan"
    target=$script
    check "$1 stops it" stopped_before_codex "$2"
}
review_mount='--ro-bind "$export_dir" /review'
also_mounted() { echo "s|$review_mount|--ro-bind $1 $1 &|"; }

open_fence "the main checkout in the fence" "visible: $repo" "$(also_mounted "$repo")"
check "the main checkout is named" has_line "$root/output" "visible: $repo"
check "the canary is named" has "$root/output" "visible: $repo/out/codex-canary."
open_fence "the worktree in the fence" "visible: $worktree" "$(also_mounted "$worktree")"
for folder in .config .local/share .ssh; do
    open_fence "~/$folder in the fence" "visible: $HOME/$folder" "$(also_mounted "$HOME/$folder")"
done
open_fence "a writable /review" "writable: /review" "s|$review_mount|--bind \"\$export_dir\" /review|"
open_fence "an unreadable diff" "not readable: /review/step.diff" "s|$review_mount|--ro-bind \"\$work/objects\" /review|"

# The relay inside then listens on this computer: on a random port, to clash with nothing.
open_fence "the computer's network in the fence" "reachable: a server on this computer" \
    "s|--unshare-net ||; s|^relay_port=3128|relay_port=$((20000 + RANDOM % 10000))|"
open_fence "a relay that allows everything" "not refused by the relay" 's|!allowed.has(target)|false|' "$relay"
open_fence "a relay that does not start" "the relay did not start" '1i throw new Error("broken");' "$relay"

# --- Missing programs --------------------------------------------------------

mv "$HOME/.local/bin/codex" "$root/codex-link"
run s1 "$plan"
check "a missing codex stops it" stopped_before_codex "codex is missing"
mv "$root/codex-link" "$HOME/.local/bin/codex"

mkdir "$root/bin"
ln -s /usr/bin/* "$root/bin"
rm "$root/bin/bwrap"
PATH=$HOME/.local/bin:$root/bin run s1 "$plan"
check "a missing bwrap stops it" stopped_before_codex "bwrap is missing"

# --- Nothing left behind -----------------------------------------------------

check "no canary is left in the main checkout" [ -z "$(ls "$repo/out")" ]
check "no temporary folder is left" [ -z "$(ls "$TMPDIR")" ]
check "no helper process is left" [ -z "$(pgrep -f "$TMPDIR")" ]

echo
if [ "$failed" -ne 0 ]; then
    echo "codex-review-test: FAILED"
    exit 1
fi
echo "codex-review-test: all passed in $SECONDS s"
