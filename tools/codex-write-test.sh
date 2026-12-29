#!/usr/bin/env bash
# Tests for tools/codex-write.sh, without a model or network: see
# tools/codex-test-setup.sh. The groups run side by side, each with its own
# made-up home folder and repository. What the fence hides is tested for the
# review too, in tools/codex-review-test.sh, as are the login and the relay.
# Takes about a minute. Needs bwrap and node.
set -euo pipefail

# shellcheck source=tools/codex-test-setup.sh
source "$(dirname "$(readlink -f "$0")")/codex-test-setup.sh"
script=$tools/codex-write.sh
results=out/s1/codex
task=$results/readme.md
codex_log=$results/readme.log
run_default() { run s1 "$task" README.md; }

# Documents to write in, and a task.
add_documents() {
    mkdir -p "$results" docs/linked .claude
    printf 'First line.\nSecond line.\n' >README.md
    echo '<p>The guide.</p>' >docs/guide.html
    echo 'Other.' >docs/other.md
    echo 'Rules.' | tee CLAUDE.md training-principles.md cycle-science.md .claude/notes.md >src/notes.md
    git add -A
    git commit -qm documents
    echo "Write about the new line." >"$task"
}
# What the fake codex does in /review.
codex_writes() { cat >"$orders/write"; }
# Everything in the checkout but the results.
checkout_state() { find . -path ./.git -prune -o -path ./out -prune -o -printf '%p %y %m %l\n' -type f -exec sha256sum {} + | sort; }
not_taken_back() { # not_taken_back <text of the message>; $state is from before
    [ "$status" -ne 0 ] && started && has "$root/output" "nothing was taken back" && has "$root/output" "$1" &&
        [ "$(checkout_state)" = "$state" ]
}

# --- An ordinary run ---------------------------------------------------------

test_write() {
    add_documents
    chmod 664 README.md
    codex_writes <<'WRITE'
printf 'First line.\nSecond changed line, longer.\n' >README.md
chmod 755 README.md
mkdir -p docs/new/deep
echo 'A new document.' >docs/new/deep/page.md
WRITE
    local index index_before
    index=$(git rev-parse --git-path index)
    index_before=$(sha256sum "$index")
    run s1 "$task" README.md docs/new/deep/page.md docs/guide.html
    check "the run succeeds" [ "$status" -eq 0 ]
    check "a changed document is taken back" has_line README.md "Second changed line, longer."
    check "with the mode it had" [ "$(stat -c %a README.md)" = 664 ]
    check "a new document in a new folder is taken back" has_line docs/new/deep/page.md "A new document."
    check "a named document that Codex left alone stays" has_line docs/guide.html '<p>The guide.</p>'
    check "the index is unchanged" [ "$(sha256sum "$index")" = "$index_before" ]
    check "no warning when all is well" not has "$root/output" "WARNING"
    check "the model is printed" has "$root/output" "model fake-model"
    check "the time is printed" grep -qE ' [0-9]+ min [0-9]+ s$' "$root/output"
    check "added and removed words are printed" has_line "$root/output" "README.md: +3 -1 words"
    check "also for a new document" has_line "$root/output" "docs/new/deep/page.md: +3 -0 words"
    check "and for an unchanged one" has_line "$root/output" "docs/guide.html: +0 -0 words"
    check "the answer is printed" has_line "$root/output" "Finding one"
    check "the answer is stored" has_line "$results/readme.answer.md" "Finding one"
    check "the log is stored" has "$codex_log" "fake-model"

    check "codex has the documents" has "$seen/review/README.md" "Second line."
    check "codex has the diff" has "$seen/review/step.diff" "+new line"
    check "codex sees neither the project nor private folders" [ -e "$seen/visible" -a ! -s "$seen/visible" ]
    check "codex finds only its login in ~/.codex" [ "$(cat "$seen/codex-home")" = auth.json ]
    check "the prompt is the instructions, then the task" \
        [ "$(cat "$seen/prompt")" = "$(cat "$tools/codex-writer.md"; printf '\n## This task\n\n'; cat "$task")" ]

    mkdir "$root/patched"
    git show HEAD:README.md >"$root/patched/README.md"
    (cd "$root/patched" && git init -q && git apply "$worktree/$results/readme.patch")
    check "the patch is what Codex changed: README.md" cmp -s README.md "$root/patched/README.md"
    check "and the new document" cmp -s docs/new/deep/page.md "$root/patched/docs/new/deep/page.md"
    check "and nothing else" [ "$(grep -c '^diff --git' "$results/readme.patch")" = 2 ]

    # An empty diff: a task can be about documents only.
    git add -A
    git commit -qm all
    git -C "$repo" merge -q step
    codex_writes <<<'echo "Third line." >>README.md'
    run s1 "$worktree/$task" "$worktree/README.md"
    check "an empty diff is fine, and full paths" [ "$status" -eq 0 -a -e "$seen/review/step.diff" -a ! -s "$seen/review/step.diff" ]
    check "the document is taken back" has_line README.md "Third line."

    # Without a document only the answer counts.
    local state
    rm "$orders/write"
    state=$(checkout_state)
    run s1 "$task"
    check "no document is fine" [ "$status" -eq 0 ]
    check "the answer is stored" has_line "$results/readme.answer.md" "Finding one"
    check "the checkout is unchanged" [ "$(checkout_state)" = "$state" ]

    codex_writes <<<'(exec 3<>/dev/tcp/127.0.0.1/3128; printf "CONNECT example.org:443 HTTP/1.1\r\n\r\n" >&3; read -r <&3)'
    run_default
    check "what the relay refused is in the log" has_line "$codex_log" "relay: refused example.org:443"
    check "without the fence test" [ "$(grep -c '^relay: ' "$codex_log")" = 1 ]
    nothing_left
}

# --- Changes that are not taken back -----------------------------------------

test_others() {
    add_documents
    codex_writes <<'WRITE'
echo "Better." >README.md
echo "broken" >src/same.txt
echo "Reworded." >docs/other.md
rm docs/guide.html
echo "mine" >new.txt
echo "secret" >"$(printf 'with\033escape.md')"
mkdir .git data
echo "[core]" >.git/config
echo "x" >data/x.md
printf '*.md -diff\n' >.gitattributes
WRITE
    local file
    run_default
    check "the run succeeds" [ "$status" -eq 0 ]
    check "the named document is taken back" has_line README.md "Better."
    check "a change to code is not" has_line src/same.txt same
    check "a change to another document is not" has_line docs/other.md "Other."
    check "a deleted document is still there" exists docs/guide.html
    check "nothing new appears" [ "$(git status --porcelain | sort | tr '\n' ' ')" = " M README.md " ]
    for file in src/same.txt docs/other.md docs/guide.html new.txt .git/config data/x.md .gitattributes; do
        check "the warning names $file" grep -qE "^WARNING: Codex also changed .* $file( |\$)" "$root/output"
    done
    check "but not the named document" not grep -qE "^WARNING.* README.md" "$root/output"
    check "a name can't send codes to the terminal" not has "$root/output" $'\033'
    check "the patch has the other changes" has "$results/readme.patch" "+Reworded."
    check "the patch shows text also when Codex marks it as binary" has "$results/readme.patch" "+Better."

    rm README.md
    git checkout -q README.md
    codex_writes <<<'printf "Better.\0\n" >README.md'
    run_default
    check "the patch shows text also with a zero byte in it" grep -qa "^+Better" "$results/readme.patch"
    nothing_left
}

# --- Documents that can't be taken back --------------------------------------

test_untrusted() {
    add_documents
    local state
    echo "private-content" >"$HOME/.ssh/private"
    state=$(checkout_state)
    # Each time docs/other.md is fine and comes first, and is not taken back either.
    refuses() { # refuses <what> <message> <document> <what codex does>
        codex_writes <<<"echo 'Better.' >docs/other.md; $4"
        run s1 "$task" docs/other.md "$3"
        check "$1 is not taken back, nor any other document" not_taken_back "$3: $2"
        check "and nothing private is in the results" not grep -rqa private-content "$results" "$root/output"
        check "the patch and the answer are there" [ -s "$results/readme.patch" -a -s "$results/readme.answer.md" ]
    }
    refuses "a link to a private file" "Codex left a link" README.md "ln -sf $HOME/.ssh/private README.md"
    refuses "a link inside the export" "Codex left a link" README.md "ln -sf docs/other.md README.md"
    refuses "a link that leads nowhere" "Codex left a link" docs/new.md "ln -s nowhere docs/new.md"
    refuses "a document behind a link to a private folder" "Codex left a link" docs/linked/private.md \
        "rm -rf docs/linked; ln -s $HOME/.ssh docs/linked; true"
    refuses "a document behind a link inside the export" "Codex left a link" docs/linked/page.md \
        "rm -rf docs/linked; mkdir real; echo Text. >real/page.md; ln -s ../real docs/linked"
    refuses "a link whose target differs by a line break only" "Codex left a link" README.md \
        "mv README.md \$'README.md\\n'; ln -s \$'README.md\\n' README.md"
    refuses "an empty document" "Codex left it empty" README.md ": >README.md"
    refuses "a document of blank lines" "Codex left it empty" README.md "echo ' ' >README.md"
    refuses "a deleted document" "Codex left no such file" README.md "rm README.md"
    refuses "a folder" "Codex left no such file" README.md "rm README.md; mkdir README.md; echo x >README.md/x"
    refuses "a named pipe" "Codex left no such file" README.md "rm README.md; mkfifo README.md"
    refuses "a new document that Codex didn't write" "Codex left no such file" docs/new.md ":"

    codex_writes <<<"echo 'Better.' >docs/other.md; echo Better. >README.md; chmod 000 README.md docs"
    run s1 "$task" docs/other.md README.md
    check "documents that Codex locked are taken back" [ "$status" -eq 0 -a "$(cat docs/other.md README.md)" = $'Better.\nBetter.' ]
    git checkout -q docs README.md

    chmod 444 README.md
    state=$(checkout_state)
    refuses "a document that is read-only here" "it is read-only" README.md "chmod u+w README.md; echo Better. >README.md"
    chmod 644 README.md

    ln src/notes.md docs/second-name.md
    codex_writes <<<"echo Better. >docs/second-name.md"
    run s1 "$task" docs/second-name.md
    check "a document with a second name is taken back" has_line docs/second-name.md "Better."
    check "and the file's other name keeps its text" has_line src/notes.md "Rules."
    rm docs/second-name.md

    # Edited here between the first look and the writing: a copy of the script does it.
    codex_writes <<<"echo 'Better.' >docs/other.md; echo Better. >README.md"
    copy_tools "$root/edited"
    sed -i 's|^# --- Take back.*|echo mine >>README.md|' "$root/edited/codex-write.sh"
    target=$root/edited/codex-write.sh
    run s1 "$task" docs/other.md README.md
    target=$script
    check "a document edited at the last moment stays" [ "$(cat README.md)" = $'First line.\nSecond line.\nmine' ]
    check "and nothing is taken back" [ "$status" -ne 0 -a "$(cat docs/other.md)" = "Other." ]
    check "and it is said" has "$root/output" "README.md: it has changed"
    check "no unfinished file is left" [ -z "$(find . -name '.codex-write.*')" ]
    git checkout -q README.md

    # Changed here while Codex was writing.
    changed_meanwhile() { # changed_meanwhile <what> <message> <document> <command>
        codex_writes <<<"echo 'Better.' >docs/other.md; mkdir -p docs/linked; echo 'Better.' >$3"
        echo wait >"$orders/mode"
        rm -f "$orders/go" "$codex_log"
        meanwhile() {
            eval "$1"
            checkout_state >"$root/state"
            touch "$orders/go"
        }
        once_started meanwhile "$4"
        run s1 "$task" docs/other.md "$3"
        wait
        state=$(<"$root/state")
        check "$1 stays, and nothing is taken back" not_taken_back "$3: $2"
    }
    changed_meanwhile "a document changed in the meantime" "it has changed" README.md "echo mine >>README.md"
    changed_meanwhile "a document deleted in the meantime" "it has changed" README.md "rm README.md"
    git checkout -q README.md
    changed_meanwhile "a document that appeared in the meantime" "it is new" docs/new.md "echo mine >docs/new.md"
    rm docs/new.md
    changed_meanwhile "a link that appeared in the meantime" "a link in its path" docs/linked/new.md \
        "rm -rf docs/linked; ln -s $HOME/.ssh docs/linked"
    check "and nothing is written behind it" [ "$(ls "$HOME/.ssh")" = private ]
    nothing_left
}

# --- Arguments ---------------------------------------------------------------

test_arguments() {
    add_documents
    local state
    echo ignored.md >>.gitignore
    echo mine >ignored.md
    ln -s README.md link.md
    ln -s docs linked
    ln -s nowhere.md dangling.md
    mkdir folder.md
    git init -q inner
    echo mine >inner/page.md
    echo mine | tee "$results/readme.patch" >"$results/readme.answer.md"
    state=$(checkout_state)
    refused() { # refused <message> <argument...>
        run "${@:2}"
        check "refused: ${*:2}" stopped_before_codex "$1"
    }
    refused "is not a document" s1 "$task" src/same.txt
    refused "is not a document" s1 "$task" README
    refused "is not a document" s1 "$task" ""
    refused "is not a document" s1 "$task" README.md tools/run.sh
    refused "is outside the repository" s1 "$task" ../page.md
    refused "is outside the repository" s1 "$task" "$HOME/.ssh/page.md"
    refused "is outside the repository" s1 "$task" docs/../src/notes.md
    refused "behind a link" s1 "$task" link.md
    refused "behind a link" s1 "$task" linked/other.md
    refused "behind a link" s1 "$task" dangling.md
    refused "codex-write: git ignores data/page.md" s1 "$task" data/page.md
    refused "codex-write: git ignores ignored.md" s1 "$task" ignored.md
    refused "is not for Codex to write" s1 "$task" .claude/notes.md
    refused "is not for Codex to write" s1 "$task" src/notes.md
    refused "is not for Codex to write" s1 "$task" src/new.md
    refused "is not for Codex to write" s1 "$task" resources/public/index.html
    refused "is not for Codex to write" s1 "$task" training-principles.md
    refused "is not for Codex to write" s1 "$task" cycle-science.md
    refused "is not for Codex to write" s1 "$task" CLAUDE.md
    refused "is not for Codex to write" s1 "$task" tools/codex-writer.md
    local document
    for document in STATUS.md HISTORY.md PLAN.md IMPLEMENTATION.md docs/conventions.md \
        docs/known-limits.md docs/open-questions.md docs/step-notes.md docs/out-folder.md docs/img/README.md docs/plans/s1-plan.md docs/models/process.md; do
        refused "$document is not for Codex to write" s1 "$task" "$document"
    done
    refused "is not a file" s1 "$task" folder.md
    refused "is not in this repository" s1 "$task" inner/page.md
    refused "is not in this repository" s1 "$task" README.md/page.md
    refused "is missing or empty" s1 "$results/none.md" README.md
    refused "is missing or empty" s1 docs README.md
    refused "usage:" s1
    refused "usage:"
    refused "is not a step name" ../s1 "$task" README.md
    : >"$results/empty.md"
    refused "is missing or empty" s1 "$results/empty.md" README.md
    cp "$task" "$results/review.md"
    refused "the review's results have the name review" s1 "$results/review.md" README.md
    cp "$task" "$results/relay.md"
    refused "the review's results have the name relay" s1 "$results/relay.md" README.md
    cp "$task" "$results/two words.md"
    refused "can't name the results" s1 "$results/two words.md" README.md
    refused "a line break" s1 "$task" $'docs\n/page.md'
    mkdir "$results/en"
    cp "$task" "$results/en/guide.md"
    refused "must be in $results/" s1 "$results/en/guide.md" README.md
    ln -s "$worktree/data/secret.txt" "$results/linked.md"
    refused "and no link" s1 "$results/linked.md" README.md
    cp "$task" "$results/readme"
    refused "must end in .md" s1 "$results/readme" README.md
    cp "$task" "$results/other.answer.md"
    refused "not in .answer.md" s1 "$results/other.answer.md" README.md
    check "nothing in the checkout has changed" [ "$(checkout_state)" = "$state" ]
    check "nor older results" [ "$(cat "$results"/readme.{patch,answer.md})" = $'mine\nmine' ]
    check "nor the task" has "$task" "Write about"

    rm -rf inner linked link.md dangling.md
    echo mine >"$codex_log"
    status=0
    "$script" --check s1 "$task" README.md >"$root/output" 2>&1 || status=$?
    check "--check passes" [ "$status" -eq 0 ]
    check "--check says so" has "$root/output" "check only"
    check "--check keeps the results" [ "$(cat "$results"/readme.{patch,answer.md,log})" = $'mine\nmine\nmine' ]

    rm -rf "$root/elsewhere"
    mv out/s1 "$root/elsewhere"
    ln -s "$root/elsewhere" out/s1
    status=0
    "$script" s1 "$task" README.md >"$root/output" 2>&1 || status=$?
    check "a link in the results' folder stops it" stopped_before_codex "leads elsewhere"
    check "and nothing behind it is deleted" [ "$(cat "$results/readme.patch")" = mine ]
    nothing_left
}

# --- Settings and limits -----------------------------------------------------

test_limits() {
    add_documents
    with_settings write_effort=low write_model=some-model write_until_5h=75 write_until_week=85
    run_default
    check "the writing effort reaches codex" has "$seen/arguments" "--effort low"
    check "and its model" has "$seen/arguments" "--model some-model"
    check "the tokens are printed" has "$root/output" "Codex's tokens: 12,345."
    check "the limits are printed" has "$root/output" "Limits used: 40 % of five hours, 30 % of the week"
    check "the log has nothing that the queries asked the relay for" not has "$codex_log" "limits.example.org"

    local shares
    for shares in "76 10" "10 86" "75.5 10"; do
        echo "$shares" >"$orders/limits"
        run_default
        check "$shares % used stops it" stopped_before_codex "keeping the rest of the limit for reviews: write this yourself"
    done
    for shares in "75 10" "10 85" "75 85"; do
        echo "$shares" >"$orders/limits"
        run_default
        check "$shares % used doesn't" [ "$status" -eq 0 -a -e "$seen/prompt" ]
    done

    rm "$orders/limits"
    run_default
    check "it runs without an answer about the limits" [ "$status" -eq 0 -a -e "$seen/prompt" ]
    check "and says so" has "$root/output" "Codex did not say how much of its limits is used"
    target=$script
    nothing_left
}

# --- Failed runs -------------------------------------------------------------

test_failures() {
    add_documents
    local state mode message
    state=$(checkout_state)
    codex_writes <<<'echo "Better." >README.md'
    for mode in "fail:the fake failed" "empty:empty answer"; do
        message=${mode#*:}
        echo old | tee "$results/readme.patch" "$results/readme.answer.md" >/dev/null
        echo "${mode%%:*}" >"$orders/mode"
        run_default
        check "a run that ends with '$message' changes nothing" not_taken_back "$message"
        check "it stores no answer, not even an old one" not exists "$results/readme.answer.md"
        check "the patch is there" has_line "$results/readme.patch" "+Better."
    done
    echo ok >"$orders/mode"

    echo old | tee "$results"/readme.{patch,answer.md,log} "$results"/{review.md,review.log,relay.log,other.patch} >/dev/null
    mv "$login" "$root/login"
    status=0
    "$script" s1 "$task" README.md >"$root/output" 2>&1 || status=$?
    check "no login stops it" stopped_before_codex "run codex login"
    check "old results are gone when it stops early, no others" \
        [ "$(ls "$results" | tr '\n' ' ')" = "other.patch readme.md relay.log review.log review.md " ]
    nothing_left
}

# --- Two runs at the same time -----------------------------------------------

test_pair() {
    add_documents
    local renewed='{"tokens": {"account_id": "mine", "access_token": "renewed"}}' name pids=()
    echo "The first task." >"$results/first.md"
    echo "The second task." >"$results/second.md"
    codex_writes <<'WRITE'
if grep -q "The first task" /tmp/seen/prompt; then echo "By first." >README.md; else echo "By second." >docs/other.md; fi
sed -i "s/renewed/renewed-$(grep -oE "first|second" /tmp/seen/prompt | tail -n 1)/" ~/.codex/auth.json
WRITE
    echo "$renewed" >"$orders/new-login"
    echo wait >"$orders/mode"
    both_started() { grep -qs "^SEEN " "$results/first.log" && grep -qs "^SEEN " "$results/second.log"; }
    "$script" s1 "$results/first.md" README.md >"$root/first" 2>&1 & pids+=("$!")
    "$script" s1 "$results/second.md" docs/other.md >"$root/second" 2>&1 & pids+=("$!")
    for _ in {1..90}; do both_started && break; sleep 0.1; done
    check "both run at the same time" both_started
    touch "$orders/go"
    check "the first succeeds" wait "${pids[0]}"
    check "the second succeeds" wait "${pids[1]}"
    check "the first document is taken back" has_line README.md "By first."
    check "the second document is taken back" has_line docs/other.md "By second."
    for name in first second; do
        check "the $name run has its own patch" [ "$(grep -c "^+By " "$results/$name.patch")" = 1 ]
        check "with its own change" has_line "$results/$name.patch" "+By $name."
        check "and its answer" has_line "$results/$name.answer.md" "Finding one"
    done
    check "one of the two renewed logins is taken back" grep -qxE "${renewed/renewed/renewed-(first|second)}" "$login"
    check "the other gives a warning" [ "$(cat "$root/first" "$root/second" | grep -c "the real one has changed too")" = 1 ]
    nothing_left
}

# --- An open fence -----------------------------------------------------------

test_fence() {
    add_documents
    open_fence "the main checkout in the fence" "visible: $repo" "$(also_mounted "$repo")"
    open_fence "the worktree in the fence" "visible: $worktree" "$(also_mounted "$worktree")"
    open_fence "a read-only /review" "not writable: /review" "s|$review_mount|--ro-bind \"\$export_dir\" /review|"
    open_fence "the computer's network in the fence" "reachable: a server on this computer" \
        "s|--unshare-net ||; s|^relay_port=3128|relay_port=$((20000 + RANDOM % 10000))|"
    open_fence "a relay that allows everything" "not refused by the relay" 's|!allowed.has(target)|false|' "$relay"
    check "no document has changed" [ -z "$(git status --porcelain README.md docs)" ]
    nothing_left
}

run_groups write others untrusted arguments limits failures pair fence
