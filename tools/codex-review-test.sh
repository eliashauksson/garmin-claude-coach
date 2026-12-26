#!/usr/bin/env bash
# Tests for tools/codex-review.sh, the fence and its relay, without a model or
# network: see tools/codex-test-setup.sh. The groups run side by side, each with
# its own made-up home folder and repository.
# Takes about a minute. Needs bwrap and node.
set -euo pipefail

# shellcheck source=tools/codex-test-setup.sh
source "$(dirname "$(readlink -f "$0")")/codex-test-setup.sh"
script=$tools/codex-review.sh
codex_log=out/s1/codex/review.log
own=$(dirname "$(readlink -f "$0")")/codex-review.sh
run_default() { run s1 "$plan"; }

# --- A review ----------------------------------------------------------------

test_review() {
    git checkout -q -- src
    rm src/new.txt
    echo "The plan, changed" >"$plan"
    run s1 "$plan"
    check "an empty diff stops it (a changed plan doesn't count)" stopped_before_codex "diff against main is empty"
    change

    local index index_before objects_before
    index=$(git rev-parse --git-path index)
    index_before=$(sha256sum "$index")
    objects_before=$(find "$repo/.git/objects" -type f | sort)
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
    check "codex sees neither the project nor private folders" [ -e "$seen/visible" -a ! -s "$seen/visible" ]
    check "codex can't write to /review" not exists "$seen/writable"
    check "codex finds only its login in ~/.codex" [ "$(cat "$seen/codex-home")" = auth.json ]
    check "codex has the login" cmp -s "$seen/login" "$login"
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
    check "no warning when all is well" not has "$root/output" "WARNING"

    # With these attributes git itself would write the file with other line endings.
    echo "src/new.txt text eol=crlf" >.gitattributes
    mkdir -p .claude/agents
    echo "The project's own reviewer." >.claude/agents/reviewer.md
    run s1 "$plan"
    check "the export has the file's own line endings" cmp -s src/new.txt "$seen/review/src/new.txt"
    check "the project's reviewer.md comes first" has "$seen/prompt" "The project's own reviewer."
    rm .gitattributes

    echo ".claude/" >>.gitignore
    run s1 "$plan"
    check "a reviewer.md that git ignores is not used" has "$seen/prompt" "Review the change."
    nothing_left
}

# --- A step on top of another ------------------------------------------------

test_base() {
    git checkout -q -b below
    git add -A
    git commit -qm "The step below"
    git checkout -q -b above
    echo "added above" >>src/same.txt
    REVIEW_BASE=below run s1 "$plan"
    check "with a base the review succeeds" [ "$status" -eq 0 ]
    check "the diff has the step's own change" has "$seen/review/step.diff" "+added above"
    check "and not the step below" not has "$seen/review/step.diff" "+changed line"
    check "nor has the prompt" not has "$seen/prompt" "+changed line"
    check "the prompt has the step's own change" has_line "$seen/prompt" "+added above"
    run s1 "$plan"
    check "without one it is against main" has "$seen/review/step.diff" "+changed line"
    REVIEW_BASE=no-such-branch run s1 "$plan"
    check "a base that doesn't exist stops it" stopped_before_codex "diff against no-such-branch"
    nothing_left
}

# --- What Codex gets ---------------------------------------------------------

test_prompt() {
    echo "The guide, changed" >README.md
    mkdir -p docs/images tests
    echo "The notes, changed" >docs/notes.txt
    echo "picture" >docs/images/a.png
    echo "picture" >view.png
    echo "locked" >package-lock.json
    echo "locked" >uv.lock
    echo "new test" >tests/new.txt
    echo "An expected result" >tests/expected.md
    echo "picture" >tests/golden.png
    echo "You are a prompt." >src/prompt.md
    echo "A new point" >>"$plan"
    run s1 "$plan"
    check "the review succeeds" [ "$status" -eq 0 ]
    check "the plan is in the prompt" has_line "$seen/prompt" "A new point"
    check "the diff is in the prompt" has_line "$seen/prompt" "+changed line"
    check "with new files and tests" has_line "$seen/prompt" "+new test"
    check "with deleted files" has_line "$seen/prompt" "-deleted line"
    check "with a test's expected result in a document" has_line "$seen/prompt" "+An expected result"
    check "with a document that the program reads" has_line "$seen/prompt" "+You are a prompt."
    local text file
    for text in "The guide, changed" "The notes, changed" picture locked; do
        check "but without '$text'" not has "$seen/prompt" "+$text"
        check "which is in step.diff" has "$seen/review/step.diff" "+$text"
    done
    for file in README.md docs/notes.txt docs/images/a.png view.png tests/golden.png package-lock.json uv.lock; do
        check "the prompt says that $file is left out" grep -qE "^These files have changed too.* $file( |\$)" "$seen/prompt"
    done
    check "it names no reviewed file there" not grep -qE "^These files have changed too.* (src/|tests/(new|expected))" "$seen/prompt"
    check "nor the plan" not grep -qE "^These files have changed too.* $plan" "$seen/prompt"
    check "the prompt limits reading" has "$seen/prompt" "Don't read the plan or the diff again."
    check "and the findings" has "$seen/prompt" "At most ten findings, each under 80 words"

    # Together 150,000 bytes: the limit is by plan and diff, not by the diff alone.
    local size
    size=$(sed -n '/^<diff>$/,/^<\/diff>$/p' "$seen/prompt" | sed '1d;$d' | wc -c)
    fill_plan() { head -c "$1" /dev/zero | tr '\0' p >"$plan"; }
    fill_plan $((149999 - size))
    run s1 "$plan"
    check "just under 150 KB both are in the prompt" has_line "$seen/prompt" "+changed line"
    fill_plan $((150000 - size))
    run s1 "$plan"
    check "from 150 KB on the diff is not in the prompt" not has "$seen/prompt" "+changed line"
    check "nor the plan" not has "$seen/prompt" "pppp"
    check "it names the files instead" has "$seen/prompt" "The plan is /review/$plan and the diff is /review/step.diff."
    check "and what to skip in the diff" has "$seen/prompt" "Skip them in the diff."
    echo "The plan" >"$plan"

    git checkout -q -- src
    rm -r src/new.txt src/prompt.md tests
    run s1 "$plan"
    check "a change of documents only stops it" stopped_before_codex "nothing for Codex to review"
    run --check s1 "$plan"
    check "but not --check" [ "$status" -eq 0 ]
    nothing_left
}

# --- Settings and limits -----------------------------------------------------

test_limits() {
    with_settings review_effort=medium review_model=some-model
    run s1 "$plan"
    check "the review's effort reaches codex" has "$seen/arguments" "--effort medium"
    check "and its model" has "$seen/arguments" "--model some-model"
    with_settings review_effort=high review_model=
    run s1 "$plan"
    check "another effort does, too" has "$seen/arguments" "--effort high"
    check "without a model codex takes its own" not has "$seen/arguments" "--model"
    target=$script

    check "the tokens are printed: the last ones in the log" has "$root/output" "Codex's tokens: 12,345."
    check "the limits are printed" has "$root/output" "Limits used: 40 % of five hours, 30 % of the week"
    check "relay.log has nothing of the queries" [ -e out/s1/codex/relay.log -a ! -s out/s1/codex/relay.log ]
    check "codex finds nothing that the query left" [ "$(cat "$seen/codex-home")" = auth.json ]

    later_limits() {
        echo "55.2 31" >"$orders/limits"
        touch "$orders/go"
    }
    echo wait >"$orders/mode"
    rm out/s1/codex/review.log
    once_started later_limits
    run s1 "$plan"
    wait
    check "the limits are asked for again after the run, rounded up" has "$root/output" \
        "Limits used: 56 % of five hours, 31 % of the week (before: 40 % of five hours, 30 % of the week)"

    echo fail >"$orders/mode"
    run s1 "$plan"
    check "a failed run has its tokens and limits, too" has "$root/output" "Limits used: 56 % of five hours"
    echo ok >"$orders/mode"

    echo "99 99" >"$orders/limits"
    run s1 "$plan"
    check "a review runs at 99 %" [ "$status" -eq 0 -a -s out/s1/codex/review.md ]

    rm "$orders/limits"
    local before=$SECONDS
    run s1 "$plan"
    check "a review runs without an answer about the limits" [ "$status" -eq 0 -a -s out/s1/codex/review.md ]
    check "and says so" has "$root/output" "Codex did not say how much of its limits is used"
    check "it waited 10 s each time, not longer" [ $((SECONDS - before)) -ge 19 -a $((SECONDS - before)) -lt 35 ]
    nothing_left
}

# --- Failed runs, a changed diff, old results --------------------------------

test_failures() {
    echo empty >"$orders/mode"
    run s1 "$plan"
    check "an empty answer is an error" [ "$status" -ne 0 ]
    check "an empty answer is reported" has "$root/output" "empty answer"

    echo fail >"$orders/mode"
    run s1 "$plan"
    check "a failing codex is an error" [ "$status" -ne 0 ]
    check "a failing codex is reported with its message" has "$root/output" "the fake failed"
    check "codex's exit status comes through the relay" has "$root/output" "status 3"
    check "half an answer is not stored as a review" not exists out/s1/codex/review.md

    later_line() {
        echo "later line" >>src/new.txt
        touch "$orders/go"
    }
    echo wait >"$orders/mode"
    rm out/s1/codex/review.log
    once_started later_line
    run s1 "$plan"
    wait
    check "a diff changed during the review gives a warning" has "$root/output" "WARNING: the diff has changed"
    check "the review is still printed" has "$root/output" "Finding one"

    new_code() {
        echo "new code" >src/meanwhile.txt
        touch "$orders/go"
    }
    rm out/s1/codex/review.log "$orders/go"
    once_started new_code
    run s1 "$plan"
    wait
    check "so does a new file of code" has "$root/output" "WARNING: the diff has changed"
    rm src/meanwhile.txt

    new_documents() {
        echo "A guide" >GUIDE.md
        echo "A picture" >picture.png
        touch "$orders/go"
    }
    rm out/s1/codex/review.log "$orders/go"
    once_started new_documents
    run s1 "$plan"
    wait
    check "documents and pictures made during the review give none" not has "$root/output" "WARNING"
    check "and that review is printed too" has "$root/output" "Finding one"
    rm GUIDE.md picture.png

    echo reconnect >"$orders/mode"
    rm out/s1/codex/review.log
    once_started pkill -f "codex-review-relay.js out $TMPDIR"
    local before=$SECONDS file
    run s1 "$plan"
    wait
    check "a relay that dies during the review is an error" [ "$status" -ne 0 ]
    check "it is reported" has "$root/output" "the relay outside the fence is gone"
    check "it ends the review at once" [ $((SECONDS - before)) -lt 20 ]
    echo ok >"$orders/mode"

    for file in review.md relay.log; do echo old >"out/s1/codex/$file"; done
    run --check s1 "$plan"
    check "--check passes" [ "$status" -eq 0 ]
    check "--check says so" has "$root/output" "check only"
    check "--check doesn't start codex" not started
    check "--check keeps the results" [ -e out/s1/codex/review.md -a -e out/s1/codex/relay.log ]

    # Not with run, which removes the log itself. No codex: the first thing to stop it.
    echo old >out/s1/codex/review.log
    # The system's programs without codex and bwrap: a real codex could be among them.
    mkdir "$root/bin"
    ln -s /usr/bin/* "$root/bin"
    rm -f "$root/bin/codex" "$root/bin/bwrap"
    ln -s "$(command -v bwrap)" "$root/bin/bwrap"
    mv "$HOME/.local/bin/codex" "$root/codex-link"
    status=0
    PATH=$HOME/.local/bin:$root/bin "$script" s1 "$plan" >"$root/output" 2>&1 || status=$?
    check "a missing codex stops it" stopped_before_codex "codex is missing"
    check "old results are gone when it stops early" [ -z "$(ls out/s1/codex)" ]
    mv "$root/codex-link" "$HOME/.local/bin/codex"

    rm "$root/bin/bwrap"
    PATH=$HOME/.local/bin:$root/bin run s1 "$plan"
    check "a missing bwrap stops it" stopped_before_codex "bwrap is missing"

    # Results in a folder that a link leads to, at either level. Not with run, which removes the log.
    local linked
    mkdir -p "$root/elsewhere/codex"
    for linked in out/s1/codex out/s1; do
        echo mine >"$root/elsewhere/review.md"
        echo mine >"$root/elsewhere/codex/review.md"
        rm -rf out/s1
        mkdir -p "$(dirname "$linked")"
        ln -s "$root/elsewhere" "$linked"
        status=0
        "$script" s1 "$plan" >"$root/output" 2>&1 || status=$?
        check "a link in place of $linked stops it" stopped_before_codex "leads elsewhere"
        check "and nothing behind it is deleted" [ "$(cat "$root/elsewhere/review.md" "$root/elsewhere/codex/review.md")" = $'mine\nmine' ]
        rm "$linked"
    done
    nothing_left
}

# --- The login ---------------------------------------------------------------

test_login() {
    local first='{"tokens": {"account_id": "mine", "access_token": "first"}}' inode other
    local renewed='{"tokens": {"account_id": "mine", "access_token": "renewed"}, "last_refresh": "today"}'
    inode=$(stat -c %i "$login")
    run s1 "$plan"
    check "an unchanged login is left alone" [ "$(stat -c %i "$login")" = "$inode" ]

    echo "$renewed" >"$orders/new-login"
    chmod 644 "$orders/new-login"
    run s1 "$plan"
    check "a renewed login is taken back" has_line "$login" "$renewed"
    check "with mode 600" [ "$(stat -c %a "$login")" = 600 ]
    check "in one step: as a new file, not written into the old one" [ "$(stat -c %i "$login")" != "$inode" ]
    check "without a warning" not has "$root/output" "WARNING"

    echo "$first" >"$login"
    echo fail >"$orders/mode"
    run s1 "$plan"
    check "a renewed login is taken back after a failed run" has_line "$login" "$renewed"
    echo ok >"$orders/mode"

    local broken
    for broken in '{"login": "ren' '["a list"]' '"a text"' null ''; do
        echo "$first" >"$login"
        echo "$broken" >"$orders/new-login"
        run s1 "$plan"
        check "a broken login (${broken:-empty}) is not taken back" has_line "$login" "$first"
        check "and gives a warning" has "$root/output" "broken login"
    done

    for other in "${renewed/mine/theirs}" "${renewed/%\}/, \"OPENAI_API_KEY\": \"theirs\"\}}"; do
        echo "$first" >"$login"
        echo "$other" >"$orders/new-login"
        run s1 "$plan"
        check "a login of another account is not taken back: $other" has_line "$login" "$first"
        check "and gives a warning" has "$root/output" "one of another account"
    done

    for other in '{"tokens": {"account_id": "mine"}}' "${renewed/renewed/}" "${renewed/\"renewed\"/null}" \
        "${renewed/\"renewed\"/\"renewed\", \"refresh_token\": false}"; do
        echo "$first" >"$login"
        echo "$other" >"$orders/new-login"
        run s1 "$plan"
        check "a login with a missing or broken token is not taken back: $other" has_line "$login" "$first"
        check "and gives a warning" has "$root/output" "broken login"
    done

    echo "$first" >"$login"
    echo "$renewed" >"$orders/new-login"
    copy_tools "$root/unlocked"
    sed -i 's/if ! flock 9;/if true;/' "$root/unlocked/codex-fence.sh"
    target=$root/unlocked/codex-review.sh
    run s1 "$plan"
    target=$script
    check "without the lock a renewed login is not taken back" has_line "$login" "$first"
    check "and gives a warning" has "$root/output" "could not lock the login"

    # A link that commands in the fence made would be followed out here.
    echo '{"private": "file"}' >"$HOME/.ssh/private"
    ln -sfn "$HOME/.ssh/private" "$orders/new-login"
    run s1 "$plan"
    check "a link in place of the login is not followed" [ "$(cat "$login")" = "$first" -a ! -L "$login" ]
    check "and gives a warning" has "$root/output" "no usable login"

    outside() {
        echo '{"login": "from outside"}' >"$login"
        touch "$orders/go"
    }
    rm "$orders/new-login"
    echo "$renewed" >"$orders/new-login"
    echo wait >"$orders/mode"
    rm out/s1/codex/review.log
    once_started outside
    run s1 "$plan"
    wait
    check "a login changed outside in the meantime stays" has_line "$login" '{"login": "from outside"}'
    check "and gives a warning" has "$root/output" "the real one has changed too"

    # The script is killed: what Codex renewed before that still counts. A copy,
    # so that only this group's script is hit.
    echo "$first" >"$login"
    rm "$orders/go" out/s1/codex/review.log
    copy_tools "$root/killed"
    target=$root/killed/codex-review.sh
    once_started pkill -f "^bash $target s1"
    run s1 "$plan" 2>/dev/null
    wait
    target=$script
    check "a renewed login is taken back when the script is killed" [ "$status" -ne 0 -a "$(cat "$login")" = "$renewed" ]
    echo ok >"$orders/mode"

    check "nothing else is in the real ~/.codex" [ "$(ls -A "$HOME/.codex" | tr '\n' ' ')" = "auth.json config.toml " ]
    rm "$login"
    run s1 "$plan"
    check "no login stops it" stopped_before_codex "run codex login"
    nothing_left
}

# --- The relay ---------------------------------------------------------------

# The real relay in a network of its own, so it can't reach anyone. Its
# connections go to a made-up server that sends back what it gets, except those
# to auth.openai.com, which fail. upstream.log has every connection it tries.
test_relay() {
    cat >"$root/start.js" <<'JS'
const net = require("net");
const [node, , relay, upstreamLog, ...args] = process.argv;
const connect = net.connect;
const echo = net.createServer({ allowHalfOpen: true }, (socket) => socket.pipe(socket));
echo.listen(0, "127.0.0.1", () => {
  net.connect = ({ host, port, ...options }) => {
    require("fs").appendFileSync(upstreamLog, `${host}:${port}\n`);
    return connect({ ...options, host: "127.0.0.1", port: host === "auth.openai.com" ? 1 : echo.address().port });
  };
  process.argv = [node, relay, ...args];
  require(relay);
});
JS
    # Send a request, after the 200 a greeting, and print the answer's status and
    # whether the greeting came back unchanged through the tunnel.
    cat >"$root/ask.js" <<'JS'
const net = require("net");
const tls = require("tls");
const { Duplex } = require("stream");
const [, , path, request, kind = "", name = ""] = process.argv;

// The ClientHello that node's own TLS sends.
function hello(servername) {
  return new Promise((resolve) => {
    const socket = new Duplex({ read() {}, write: (data) => resolve(data) });
    tls.connect({ socket, servername: servername || undefined }).on("error", () => {});
  });
}
// The same with one more extension: it is the last part, so three lengths grow.
function extend(record, type, data) {
  const extension = Buffer.concat([Buffer.from([type >> 8, type & 255, data.length >> 8, data.length & 255]), data]);
  const longer = Buffer.concat([record, extension]);
  let at = 5 + 4 + 34;
  at += 1 + record[at];
  at += 2 + record.readUInt16BE(at);
  at += 1 + record[at];
  longer.writeUInt16BE(record.readUInt16BE(at) + extension.length, at);
  longer.writeUInt16BE(record.readUInt16BE(3) + extension.length, 3);
  longer.writeUIntBE(record.readUIntBE(6, 3) + extension.length, 6, 3);
  return longer;
}
const serverName = (host) =>
  Buffer.concat([Buffer.from([0, host.length + 3, 0, 0, host.length]), Buffer.from(host)]);

async function greeting() {
  const record = await hello(name);
  const at = record.indexOf(name);
  switch (kind) {
    case "too-long": return Buffer.concat([Buffer.from([22, 3, 1, 0x40, 1]), Buffer.alloc(0x4001)]);
    case "not-tls": return Buffer.from("GET / HTTP/1.1\r\nHost: chatgpt.com\r\n\r\n");
    case "encrypted-name": return extend(record, 0xfe0d, Buffer.from("hidden"));
    case "second-name": return extend(record, 0, serverName("example.org"));
    case "broken": record.writeUInt16BE(0x3000, at - 2); return record; // the name's length
    case "other-message": record[5] = 2; return record;
    default: return record;
  }
}

(async () => {
  const data = await greeting();
  const socket = net.connect(path);
  const connect = `${request} HTTP/1.1\r\nHost: test\r\n\r\n`;
  let answer = "";
  let back = Buffer.alloc(0);
  socket.setNoDelay();
  socket.on("error", () => {});
  socket.on("data", async (got) => {
    if (answer) {
      back = Buffer.concat([back, got]);
      if (back.length >= data.length) socket.end();
      return;
    }
    answer = String(got).split(" ")[1];
    back = got.subarray(got.indexOf("\r\n\r\n") + 4); // can come together with the answer
    if (back.length >= data.length) return socket.end();
    if (answer !== "200" || kind === "nothing" || kind === "at-once") return;
    if (kind === "half") return socket.end(data.subarray(0, 100));
    const step = { pieces: 90, slow: 1 }[kind] || data.length;
    for (let at = 0; at < data.length && !socket.destroyed; at += step) {
      socket.write(data.subarray(at, at + step));
      if (step < data.length) await new Promise((next) => setTimeout(next, kind === "slow" ? 500 : 20));
    }
  });
  socket.on("close", () => {
    console.log(answer, back.equals(data) ? "echoed" : `${back.length} bytes back`);
    process.exit();
  });
  socket.write(kind === "at-once" ? Buffer.concat([Buffer.from(connect), data]) : connect);
})();
JS
    local log=$root/relay.log upstream=$root/upstream.log relay_pid host before
    touch "$upstream"
    bwrap --dev-bind / / --proc /proc --unshare-pid --unshare-net --die-with-parent \
        node "$root/start.js" "$relay" "$upstream" out "$root/sock" "$log" &
    relay_pid=$!
    for _ in {1..100}; do [ -S "$root/sock" ] && break; sleep 0.05; done

    ask() { timeout 25 node "$root/ask.js" "$root/sock" "$@" || echo "no end"; }
    answers() { # answers <expected> <request> [<kind of greeting> <TLS name>]
        [ "$(ask "${@:2}")" = "$1" ]
    }
    refused="200 0 bytes back"

    # These two take the relay's 10 s, so they run beside the others.
    before=$SECONDS
    (ask "CONNECT chatgpt.com:443" nothing chatgpt.com >"$root/nothing"; echo $((SECONDS - before)) >>"$root/nothing") &
    local nothing=$!
    (ask "CONNECT api.openai.com:443" slow api.openai.com >"$root/slow"; echo $((SECONDS - before)) >>"$root/slow") &
    local slow=$!

    for host in chatgpt.com.example.org:443 notchatgpt.com:443 openai.com:443 chatgpt.com:80 chatgpt.com:4430 \
        chatgpt.com 127.0.0.1:443 localhost:443; do
        check "the relay refuses $host" answers "403 0 bytes back" "CONNECT $host"
        check "and logs it" has_line "$log" "refused $host"
    done
    check "the relay refuses a plain request" answers "403 0 bytes back" "GET http://chatgpt.com/"
    check "and logs it" has_line "$log" "refused GET http://chatgpt.com/"

    refuses_greeting() { # refuses_greeting <what> <text in the log> <kind> [<TLS name>]
        check "the relay refuses $1" answers "$refused" "CONNECT chatgpt.com:443" "${@:3}"
        check "and logs it" has_line "$log" "refused chatgpt.com:443: $2"
    }
    refuses_greeting "another TLS name" 'TLS name "discord.com"' name discord.com
    refuses_greeting "the TLS name of another allowed host" 'TLS name "api.openai.com"' name api.openai.com
    refuses_greeting "a longer TLS name" 'TLS name "chatgpt.com.example.org"' name chatgpt.com.example.org
    refuses_greeting "a TLS name with more in front" 'TLS name "notchatgpt.com"' name notchatgpt.com
    refuses_greeting "a TLS greeting without a name" "no TLS name" name
    refuses_greeting "a second TLS name" "several TLS names" second-name chatgpt.com
    refuses_greeting "an encrypted TLS name" "encrypted TLS name" encrypted-name chatgpt.com
    refuses_greeting "a broken TLS greeting" "broken TLS greeting" broken chatgpt.com
    refuses_greeting "another TLS message" "no TLS greeting" other-message chatgpt.com
    refuses_greeting "a connection without TLS" "not TLS" not-tls
    refuses_greeting "a TLS greeting that is too long" "TLS greeting too long" too-long
    refuses_greeting "half a TLS greeting" "closed before the TLS greeting" half chatgpt.com
    check "nothing refused so far reached the other side" [ ! -s "$upstream" ]

    check "the relay connects to chatgpt.com:443" answers "200 echoed" "CONNECT chatgpt.com:443" name chatgpt.com
    check "allowed targets are logged" has_line "$log" "allowed chatgpt.com:443"
    check "the relay connects to api.openai.com:443" answers "200 echoed" "CONNECT api.openai.com:443" name api.openai.com
    check "a greeting in pieces is fine" answers "200 echoed" "CONNECT chatgpt.com:443" pieces chatgpt.com
    check "a greeting right behind the request is fine" answers "200 echoed" "CONNECT chatgpt.com:443" at-once chatgpt.com
    check "no connection to auth.openai.com:443 ends in nothing" \
        answers "$refused" "CONNECT auth.openai.com:443" name auth.openai.com
    check "and is logged as allowed" has_line "$log" "allowed auth.openai.com:443"
    check "and as failed" has_line "$log" "failed auth.openai.com:443 ECONNREFUSED"

    wait "$nothing" "$slow"
    in_time() { # in_time <file>: refused after 10 s, not much earlier or later
        [ "$(sed -n 1p "$1")" = "$refused" ] && [ "$(sed -n 2p "$1")" -ge 9 ] && [ "$(sed -n 2p "$1")" -le 20 ]
    }
    check "a client that sends nothing is refused after 10 s" in_time "$root/nothing"
    check "and logged" has_line "$log" "refused chatgpt.com:443: no TLS greeting in time"
    check "a greeting that takes longer than 10 s is refused" in_time "$root/slow"
    check "and logged" has_line "$log" "refused api.openai.com:443: no TLS greeting in time"
    check "only the five allowed connections were tried" [ "$(LC_ALL=C sort "$upstream" | uniq -c | tr -s ' \n' ' ')" = \
        " 1 api.openai.com:443 1 auth.openai.com:443 3 chatgpt.com:443 " ]
    kill "$relay_pid"
    wait "$relay_pid" 2>/dev/null || true
}

# --- A bad export ------------------------------------------------------------

test_export() {
    local path
    for path in docs/plans/none.md ../step.diff ../../../../../../../../etc/passwd "$HOME/.ssh/private" step.diff docs; do
        run s1 "$path"
        check "a plan that is not in the export stops it (${path/$all/})" stopped_before_codex "is missing from the files git tracks"
    done
    run --check s1 "$worktree/$plan"
    check "a plan with its full path is fine" [ "$status" -eq 0 ]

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

    # Ignored, but the file it links to would be read outside the fence.
    mkdir -p .claude/agents
    ln -s ../../data/secret.txt .claude/agents/reviewer.md
    run s1 "$plan"
    check "a reviewer.md that links to an ignored file is not used" not grep -rqs secret-content "$seen/prompt"
    check "the review runs with the other one" has "$seen/prompt" "Review the change."
    rm -r .claude

    git add -f data/secret.txt
    run s1 "$plan"
    check "a tracked file that git ignores stops it" stopped_before_codex "data/secret.txt"
    git rm -q --cached data/secret.txt

    git init -q inner
    git -C inner commit -q --allow-empty -m inner
    echo inner-content >inner/file.txt
    run s1 "$plan"
    check "a repository inside this one doesn't stop it" [ "$status" -eq 0 ]
    check "and is not exported" not exists "$seen/review/inner"
    rm -rf inner

    echo mine >step.diff
    run s1 "$plan"
    check "a step.diff in the repository stops it" stopped_before_codex "step.diff of its own"
    rm step.diff
    mkdir step.diff
    touch step.diff/file
    run s1 "$plan"
    check "a folder step.diff in the repository stops it" stopped_before_codex "step.diff of its own"
    rm -r step.diff
    nothing_left
}

# --- An open fence -----------------------------------------------------------

test_fence_paths() {
    local folder
    open_fence "the main checkout in the fence" "visible: $repo" "$(also_mounted "$repo")"
    check "the main checkout is named" has_line "$root/output" "visible: $repo"
    check "the canary is named" has "$root/output" "visible: $repo/out/codex-canary."
    open_fence "the worktree in the fence" "visible: $worktree" "$(also_mounted "$worktree")"
    for folder in .config .local/share .ssh; do
        open_fence "~/$folder in the fence" "visible: $HOME/$folder" "$(also_mounted "$HOME/$folder")"
    done
    open_fence "all of /etc in the fence" "visible: /etc/passwd" 's|--ro-bind /etc/ssl/certs /etc/ssl/certs.*|--ro-bind /etc /etc \\|; /ro-bind-try .etc.alternatives/d'
    open_fence "all of /etc/ssl in the fence" "visible: /etc/ssl/private" 's|--ro-bind /etc/ssl/certs /etc/ssl/certs|--ro-bind /etc/ssl /etc/ssl|'
    open_fence "the computer's name in the fence" "visible: the name of this computer" 's|--unshare-uts --hostname fence ||'
    open_fence "the real ~/.codex in the fence" "not only auth.json in ~/.codex: auth.json config.toml" \
        's|--bind "$work/codex"|--bind "$HOME/.codex"|'
    nothing_left
}

test_fence_rest() {
    mkdir write-test # a name the script once used for its own test
    touch write-test/file
    open_fence "a writable /review" "writable: /review" "s|$review_mount|--bind \"\$export_dir\" /review|"
    open_fence "an unreadable diff" "not readable: /review/step.diff" "s|$review_mount|--ro-bind \"\$work/objects\" /review|"
    # The relay inside then listens on this computer: on a random port, to clash with nothing.
    open_fence "the computer's network in the fence" "reachable: a server on this computer" \
        "s|--unshare-net ||; s|^relay_port=3128|relay_port=$((20000 + RANDOM % 10000))|"
    open_fence "a relay that allows everything" "not refused by the relay" 's|!allowed.has(target)|false|' "$relay"
    open_fence "a relay that does not start" "the relay did not start" '1i throw new Error("broken");' "$relay"
    nothing_left
}

# --- This project's own program_files (the tests above have their own) ---------

test_program_files() {
    local file
    with_settings
    set_in "$target" "$(grep '^program_files=' "$own")"
    git checkout -q -- src
    rm src/new.txt
    for file in training-principles.md cycle-science.md; do echo "A rule in $file" >"$file"; done
    run s1 "$plan"
    check "a change of the model inputs alone is reviewed" [ "$status" -eq 0 ]
    for file in training-principles.md cycle-science.md; do
        check "$file is in the prompt" has_line "$seen/prompt" "+A rule in $file"
    done
    nothing_left
}

run_groups review base prompt program_files limits failures login relay export fence_paths fence_rest
