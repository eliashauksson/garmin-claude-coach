#!/usr/bin/env bash
# The app on made-up data for the smoke test. The code is the one this script lies in, also in a worktree; the data is
# in out/ of the main checkout (gitignored).
#   serve.sh seed    makes the made-up athlete Robin again, dated today (about a minute)
#   serve.sh robin   starts the app with a fresh copy of Robin, http://127.0.0.1:8190/
#   serve.sh empty   starts the app without any data, like a new installation, http://127.0.0.1:8191/
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
cd "$here/../../.."
main=$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")
pics=$main/out/pictures smoke=$main/out/smoke
unset ANTHROPIC_API_KEY
case ${1:-} in
  seed)
    cd "$main" # seed.clj reads out/pictures/routes from here
    rm -rf "$pics/data-smoke" "$pics/shared-smoke"
    mkdir -p "$pics/data-smoke" "$pics/shared-smoke"
    cp "$pics/shared/peaks.db" "$pics/shared-smoke/"
    export COACH_DATA_DIR=$pics/data-smoke COACH_SHARED_DIR=$pics/shared-smoke
    for script in seed.clj peaks.clj; do clojure "-J-Duser.home=$pics/home" -M "$pics/$script" >"$pics/$script.smoke.log"; done
    exit ;;
  robin) port=8190 ;;
  empty) port=8191 ;;
  *) sed -n '2,6p' "$0"; exit 2 ;;
esac
run=$smoke/$1
rm -rf "$run"
mkdir -p "$smoke/home" "$run/data" "$run/shared"
if [ "$1" = robin ]; then
  cp "$pics/data-smoke/"{coach.db,athlete.md,athlete-summary.json} "$run/data/"
  cp "$pics/shared-smoke/peaks.db" "$run/shared/"
fi
classpath=$(clojure -Spath)
exec env HOME="$smoke/home" PORT=$port COACH_DATA_DIR="$run/data" COACH_SHARED_DIR="$run/shared" \
  java "-Duser.home=$smoke/home" -cp "$classpath" clojure.main "$here/serve.clj"
