#!/usr/bin/env bash
# Have OpenAI's Codex write documents of a step, in the files themselves.
#
#   tools/codex-write.sh s12 out/s12/codex/readme.md README.md docs/user-guide.html
#   tools/codex-write.sh s12 out/s12/codex/texts.md            no document: only the answer counts
#   tools/codex-write.sh --check s12 out/s12/codex/readme.md README.md   export and test the fence only
#
# The task file says what to write and has all facts, tools/codex-writer.md says
# how. Models, efforts and the limits above which Codex writes nothing are set in
# tools/codex-fence.sh. The task goes to
# OpenAI: no names of people, private data, server addresses or logins in it.
# Documents and the task are named from the top of the checkout.
#
# Codex runs in the fence of tools/codex-fence.sh, which says what it can see and
# reach there and what stays open. It writes in a copy. Of that only the named
# documents are taken back, all or none, and only over the version it was given.
# Commands in there can read Codex's login, so it could end up in a document:
# read the patch before you commit.
#
# Results in out/<step>/codex/, named after the task file: readme.patch (all that
# Codex changed, also what was not taken back), readme.answer.md, and readme.log
# (Codex's output, then what it asked the relay for).
# Runs with different task files and documents can go on at the same time.
#
# Tests: tools/codex-write-test.sh
set -euo pipefail

tools=$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")
# shellcheck source=tools/codex-fence.sh
source "$tools/codex-fence.sh"

# --- Arguments ---------------------------------------------------------------

# Whether a part of <path> in <folder> is a link.
has_link() { # has_link <folder> <path>
    local path=$2
    while [ "$path" != . ]; do
        [ ! -L "$1/$path" ] || return 0
        path=$(dirname "$path")
    done
    return 1
}
# Whether <path> is a place in this checkout that no link leads away from.
is_plain_path() { [ "$(realpath -m -- "$checkout/$1")" = "$(realpath "$checkout")/$1" ] && ! has_link "$checkout" "$1"; }

check_document() { # check_document <path>
    local folder ignored=0
    [[ $1 != *$'\n'* ]] || die "a document's name has a line break" # $(...) would cut it off
    [[ $1 == *.md || $1 == *.html ]] || die "$1 is not a document (.md or .html)"
    is_plain_path "$1" || die "$1 is outside the repository, behind a link, or not written as a plain path"
    # Rules for models, and code. ADAPT: the project's other files that are not for Codex.
    case $1 in
        CLAUDE.md | .claude/* | tools/codex-writer.md | training-principles.md | cycle-science.md | src/* | resources/*) die "$1 is not for Codex to write" ;;
        # Claude writes these: records, plans and rules.
        STATUS.md | HISTORY.md | PLAN.md | IMPLEMENTATION.md | docs/conventions.md | docs/known-limits.md | \
            docs/open-questions.md | docs/step-notes.md | docs/out-folder.md | docs/img/README.md | docs/plans/* | docs/models/*) die "$1 is not for Codex to write" ;;
    esac
    [ ! -e "$1" ] || [ -f "$1" ] || die "$1 is not a file"
    printf '%s\0' "$1" | git check-ignore --no-index -z --stdin >/dev/null || ignored=$?
    [ "$ignored" -ne 0 ] || die "git ignores $1"
    [ "$ignored" -eq 1 ] || die "could not check whether git ignores $1"
    # Not in .git or in a repository inside this one, which are not exported.
    folder=$(dirname "$1")
    while [ ! -e "$folder" ]; do folder=$(dirname "$folder"); done
    [ "$(git -C "$folder" rev-parse --show-toplevel 2>/dev/null)" = "$checkout" ] || die "$1 is not in this repository"
}

usage="usage: tools/codex-write.sh [--check] <step> <task file> [<document>...]"
check_only=false
if [ "${1:-}" = "--check" ]; then
    check_only=true
    shift
fi
[ $# -ge 2 ] || die "$usage"
step=$1
enter_checkout "$step"
task=${2#"$checkout"/}
shift 2
if [ ! -f "$task" ] || ! grep -q '[^[:space:]]' "$task"; then die "the task file $task is missing or empty"; fi
# Not a link, which could lead to a private file. In one folder and with these
# names, so that no two tasks share results, and none is the answer of another.
[[ $(dirname "$task") == "$result" ]] && is_plain_path "$task" || die "the task file $task must be in $result/, and no link"
[[ $task == *.md && $task != *.answer.md ]] || die "the task file $task must end in .md, but not in .answer.md"
name=$(basename "$task" .md)
[[ $name =~ ^[A-Za-z0-9][A-Za-z0-9._-]*$ ]] || die "'$name' can't name the results: rename the task file"
# codex-review.sh has its logs in the same folder.
[[ $name != review && $name != relay ]] || die "the review's results have the name $name: rename the task file"
documents=("${@#"$checkout"/}")
for document in "${documents[@]}"; do check_document "$document"; done

patch=$result/$name.patch
answer=$result/$name.answer.md
log=$result/$name.log
# Older results must not pass for this run's, also when the script stops early.
$check_only || rm -f "$patch" "$answer" "$log"

# --- Export and fence --------------------------------------------------------

prepare
make_diff # can be empty: a task can be about documents only
export_files
close_fence writable

if $check_only; then
    echo "codex-write: check only. The export is made and the fence holds. Codex was not started."
    exit 0
fi

# --- Limits ------------------------------------------------------------------

ask_limits
if [ -z "$used_5h" ]; then
    echo "codex-write: Codex did not say how much of its limits is used. Going on."
elif [ "$used_5h" -gt "$write_until_5h" ] || [ "$used_week" -gt "$write_until_week" ]; then
    die "keeping the rest of the limit for reviews: write this yourself (used: $limits)"
fi

# --- Write -------------------------------------------------------------------

{
    cat "$tools/codex-writer.md"
    printf '\n## This task\n\n'
    cat "$task"
} >"$work/prompt"
cp -a "$export_dir" "$work/a" # as Codex gets it

mkdir -p "$result"
run_codex "$write_effort" "$write_model" "$log"
failure=$(codex_problem "$log") # before the log gets more lines, as it quotes the last ones
sed 's/^/relay: /' "$work/relay.log" >>"$log"
report_usage "$log"

# --- What Codex changed ------------------------------------------------------

# From here on only a copy that nothing in the fence could still reach. Codex may
# have left anything in it: links are never followed, no git runs in it (it could
# have settings of its own), and what is no file, folder or link is dropped.
chmod -R u+rwX "$export_dir"
cp -a "$export_dir" "$work/b"
find "$work/b" ! -type f ! -type d ! -type l -delete

# Compare two files or folders in $work. --text: a file can't hide its text.
compare() { # compare <options...> <old> <new>
    local differ=0
    git -C "$work" diff --no-index --no-prefix --no-renames --text --no-ext-diff --no-textconv --no-color "$@" || differ=$?
    [ "$differ" -le 1 ] # 1: they differ
}

compare a b >"$work/patch" && compare --name-status -z a b >"$work/changes" ||
    die "nothing was taken back: could not compare what Codex wrote"
cp "$work/patch" "$patch"

[ -z "$failure" ] || die "nothing was taken back: $failure"
cp "$work/answer" "$answer"

# Added and removed words, as "+12 -3 words".
count_words() { # count_words <document>
    local old=a/$1
    [ -e "$work/a/$1" ] || old=/dev/null
    compare --word-diff=porcelain -U0 "$old" "b/$1" | awk '
        /^@@/ { text = 1; next }
        text && /^[+-]/ { count[substr($0, 1, 1)] += NF - (length($1) == 1) }
        END { printf "+%d -%d words", count["+"], count["-"] }'
}

# Why a document can't be taken back, or nothing if it can.
document_problem() { # document_problem <document>
    local new=$work/b/$1
    if has_link "$work/b" "$1"; then
        echo "Codex left a link in its path"
    elif [ ! -f "$new" ]; then
        echo "Codex left no such file"
    elif ! grep -q '[^[:space:]]' "$new"; then
        echo "Codex left it empty"
    elif ! is_plain_path "$1"; then
        echo "a link in its path is new in the checkout"
    elif [ -e "$work/a/$1" ] && ! cmp -s "$work/a/$1" "$1"; then
        echo "it has changed in the checkout since Codex got it"
    elif [ ! -e "$work/a/$1" ] && [ -e "$1" ]; then
        echo "it is new in the checkout since Codex started"
    elif [ -e "$1" ] && [ ! -w "$1" ]; then
        echo "it is read-only in the checkout"
    fi
}

echo "Codex wrote for $step, $name: model ${model:-unknown}, $((seconds / 60)) min $((seconds % 60)) s"
echo "Saved: $patch, $answer, $log"
problems=""
declare -A named=()
for document in "${documents[@]}"; do
    named[$document]=1
    problem=$(document_problem "$document")
    if [ -n "$problem" ]; then
        problems+=$'\n'"$document: $problem"
    else
        echo "$document: $(count_words "$document")"
    fi
done
others=()
while IFS= read -r -d '' _ && IFS= read -r -d '' path; do
    path=${path#[ab]/}
    [ -n "${named[$path]:-}" ] || others+=("$path")
done <"$work/changes"
if [ ${#others[@]} -gt 0 ]; then
    # %q: a name can have characters that a terminal obeys
    echo "WARNING: Codex also changed files that were not named. They are not taken back:$(printf ' %q' "${others[@]}")"
fi
echo
cat "$answer"

# --- Take back ---------------------------------------------------------------

[ -z "$problems" ] || die "nothing was taken back:$problems"
# First every new version is put beside its document. Moving it there replaces the
# file, so another name of the same file (a hard link) keeps its text.
declare -A ready=()
trap 'rm -f "${ready[@]}"; cleanup' EXIT
for document in "${documents[@]}"; do
    if [ -n "${ready[$document]:-}" ] || cmp -s "$work/b/$document" "$document"; then continue; fi
    folder=$(dirname "$document")
    mkdir -p "$folder" && ready[$document]=$(mktemp "$folder/.codex-write.XXXXXX") &&
        cat "$work/b/$document" >"${ready[$document]}" || die "nothing was taken back: could not write in $folder"
    # Codex decides on the text, not on the file's mode
    if [ -e "$document" ]; then
        chmod --reference="$document" "${ready[$document]}"
    else
        chmod "$(printf %o $((0666 & ~$(umask))))" "${ready[$document]}"
    fi
done
# Again, as someone may have edited a document since the first look.
for document in "${!ready[@]}"; do
    problem=$(document_problem "$document")
    [ -z "$problem" ] || die "nothing was taken back:"$'\n'"$document: $problem"
done
for document in "${!ready[@]}"; do
    mv -fT "${ready[$document]}" "$document" || die "could not replace $document. What Codex wrote is in $patch"
done
