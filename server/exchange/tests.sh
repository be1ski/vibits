# shellcheck shell=bash
# For run.sh and parity.sh: the released app in a tree of its own, and tests that must have run.

RELEASED_APP=v1.9.0
RELEASED_TESTS=feature/sync/data/src/desktopTest/kotlin/space/be1ski/vibits/exchange

# released_app <new folder>: the last release that talks to Memos, its own code unchanged, with the tests of released-app/.
released_app() {
  git worktree add --quiet --detach "$1" "$RELEASED_APP"
  git -C "$1" apply "$PWD/server/exchange/released-app/dependencies.patch"
  mkdir "$1/$RELEASED_TESTS"
  cp server/exchange/released-app/*.kt "$1/$RELEASED_TESTS/"
}

# run_test <root of the build> <Gradle task> <class>: fails as well when the class did not run or a test of it was skipped.
run_test() {
  local root=$1 task=$2 class=$3
  local module=${task%:*}
  local results="$root${module//://}/build/test-results/${task##*:}/TEST-$class.xml"
  rm -f "$results"
  echo "== $class"
  # A stored configuration of Gradle can hold the environment of the tests, and here each run has another one.
  if ! (cd "$root" && ./gradlew "$task" --tests "$class" --rerun --quiet --no-configuration-cache); then
    # Gradle says only where its report lies, and that does not stay.
    grep -oE '<failure message="[^"]*"' "$results" | head -n 5 || true
    return 1
  fi
  # Gradle takes the results of unchanged tests from its cache, and a skipped test is no failure for it.
  if ! grep -E '<testsuite .* tests="[1-9][0-9]*" skipped="0" failures="0" errors="0"' "$results" | grep -oE 'tests="[0-9]+"'; then
    echo "::error::$class did not run, or tests of it were skipped"
    return 1
  fi
}

# run_parity <root of the released app>: compares what both sides read, by PARITY_SETTINGS, and prints the counts.
run_parity() {
  local status=0
  export PARITY_REPORT="$1/parity.txt"
  run_test "$1" :feature:sync:data:desktopTest space.be1ski.vibits.exchange.ParityTest || status=$?
  cat "$PARITY_REPORT" || true
  return "$status"
}
