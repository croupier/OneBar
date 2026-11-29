#!/usr/bin/env bash
set -euo pipefail

mode=mac
case "${1:-}" in
  --local)
    mode=local
    shift
    ;;
  --mac|--remote)
    mode=mac
    shift
    ;;
  -h|--help)
    printf 'Usage: %s [--mac|--local] [Gradle tasks...]\n' "$0"
    exit 0
    ;;
esac

if [[ $# -eq 0 ]]; then
  set -- assembleDebug
fi

repo_root=$(git rev-parse --show-toplevel)
cd "$repo_root"

if [[ "$mode" == local ]]; then
  export JAVA_HOME="${ONEBAR_JAVA_HOME:-C:\\Tools\\jdk-17}"
  export HTTP_PROXY= HTTPS_PROXY= ALL_PROXY= http_proxy= https_proxy= all_proxy=
  cmd.exe //c gradlew.bat --no-daemon -Pkotlin.compiler.execution.strategy=in-process "$@" --console=plain
  exit
fi

host=${ONEBAR_MAC_HOST:-macmini-files}
remote_root=${ONEBAR_MAC_ROOT:-Projects/OneBar-build}
mirror=${ONEBAR_MAC_MIRROR:-Projects/OneBar.git}
repo_url=${ONEBAR_REPO_URL:-$(git remote get-url origin)}
keep_qwen=${ONEBAR_MAC_KEEP_QWEN:-0}
if [[ "$keep_qwen" != 0 && "$keep_qwen" != 1 ]]; then
  printf 'ONEBAR_MAC_KEEP_QWEN must be 0 or 1.\n' >&2
  exit 2
fi

for path in "$remote_root" "$mirror"; do
  if [[ -z "$path" || "$path" == /* || "$path" == ".." || "$path" == ../* ]]; then
    printf 'OneBar build paths must be relative to the Mac home directory.\n' >&2
    exit 2
  fi
done

if ! ssh -o BatchMode=yes -o ConnectTimeout=10 "$host" true; then
  printf 'Mac is unavailable. Local fallback: bash scripts/build.sh --local %s\n' "$*" >&2
  exit 1
fi

base=$(git rev-parse HEAD)
tmp=$(mktemp -d)
remote_tmp=".cache/onebar-sync-$(date +%s)-$$"

cleanup() {
  rm -rf "$tmp"
  ssh -o BatchMode=yes "$host" "rm -rf '$remote_tmp'" >/dev/null 2>&1 || true
}
trap cleanup EXIT

git diff --binary HEAD -- > "$tmp/source.patch"
git ls-files --others --exclude-standard -z > "$tmp/untracked.list"
tar --null -T "$tmp/untracked.list" -cf "$tmp/untracked.tar"

ssh -o BatchMode=yes "$host" "mkdir -p '$remote_tmp'"
scp -q "$tmp/source.patch" "$host:$remote_tmp/source.patch"
scp -q "$tmp/untracked.tar" "$host:$remote_tmp/untracked.tar"

printf -v base_q '%q' "$base"
printf -v patch_q '%q' "$remote_tmp/source.patch"
printf -v untracked_q '%q' "$remote_tmp/untracked.tar"
printf -v root_q '%q' "$remote_root"
printf -v mirror_q '%q' "$mirror"
printf -v url_q '%q' "$repo_url"
printf -v tasks_q '%q ' "$@"

if ! ssh -o BatchMode=yes "$host" "ONEBAR_MAC_KEEP_QWEN=$keep_qwen bash -s -- $base_q $patch_q $untracked_q $root_q $mirror_q $url_q $tasks_q" <<'REMOTE'
set -euo pipefail

base=$1
patch="$HOME/$2"
untracked="$HOME/$3"
root=$4
mirror=$5
repo_url=$6
shift 6

case "$root" in
  /*|..|../*|"") printf 'Unsafe OneBar build root.\n' >&2; exit 2 ;;
esac
case "$mirror" in
  /*|..|../*|"") printf 'Unsafe OneBar mirror path.\n' >&2; exit 2 ;;
esac

root="$HOME/$root"
mirror="$HOME/$mirror"
lock="$HOME/.onebar-build.lock"
if ! mkdir "$lock" 2>/dev/null; then
  printf 'Another OneBar remote build is running.\n' >&2
  exit 75
fi
trap 'rmdir "$lock" 2>/dev/null || true' EXIT

if [ ! -d "$mirror/objects" ]; then
  git clone --bare "$repo_url" "$mirror" </dev/null
else
  git -C "$mirror" remote set-url origin "$repo_url"
fi

if ! git -C "$mirror" cat-file -e "$base^{commit}" 2>/dev/null; then
  git -C "$mirror" fetch --all --tags </dev/null
fi
if ! git -C "$mirror" cat-file -e "$base^{commit}" 2>/dev/null; then
  printf 'Base commit %s is not available on Mac; push it or use --local.\n' "$base" >&2
  exit 2
fi

source_id=$(
  {
    printf '%s\n' "$base"
    shasum -a 256 "$patch" "$untracked"
  } | shasum -a 256 | cut -d ' ' -f 1
)

stage="$(dirname "$patch")/source"
rm -rf "$stage"
mkdir -p "$stage"
git -C "$mirror" archive "$base" </dev/null | tar -x -C "$stage"
if [ -s "$patch" ]; then
  (
    cd "$stage"
    git apply --whitespace=nowarn "$patch" </dev/null
  )
fi
tar -xf "$untracked" -C "$stage"

mkdir -p "$root"
rsync -a --delete \
  --exclude='.gradle/' \
  --exclude='build/' \
  --exclude='local.properties' \
  --exclude='keystore.properties' \
  --exclude='*.jks' \
  --exclude='*.keystore' \
  "$stage/" "$root/"
rm -rf "$stage"

export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:/opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin:$PATH"
unset HTTP_PROXY HTTPS_PROXY ALL_PROXY http_proxy https_proxy all_proxy
printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$root/local.properties"

if [[ "${ONEBAR_MAC_KEEP_QWEN:-0}" != 1 ]]; then
  bash "$root/scripts/mac-qwen.sh" --remote-helper unload
fi
case " $* " in
  *connectedDebugAndroidTest*|*installDebug*|*installRelease*)
    bash "$root/scripts/mac-adb.sh" --remote-helper connect
    ;;
esac

cd "$root"
bash ./gradlew --no-daemon -Pkotlin.compiler.execution.strategy=in-process "$@" --console=plain </dev/null

artifact_root="$HOME/OneBar-artifacts/latest"
rm -rf "$artifact_root"
mkdir -p "$artifact_root"
{
  printf 'base=%s\n' "$base"
  printf 'source=%s\n' "$source_id"
  printf 'tasks='
  printf '%q ' "$@"
  printf '\nbuilt=%s\n' "$(date -Iseconds)"
} > "$artifact_root/BUILD-INFO.txt"

if [ -d "$root/app/build/outputs/apk" ]; then
  find "$root/app/build/outputs/apk" -type f -name '*.apk' -exec cp {} "$artifact_root/" \;
fi
for report in \
  "$root/app/build/test-results/testDebugUnitTest" \
  "$root/app/build/reports/tests/testDebugUnitTest" \
  "$root"/app/build/reports/lint-results-debug.* \
  "$root"/app/build/reports/lint-results-release.*; do
  if [ -e "$report" ]; then
    cp -R "$report" "$artifact_root/"
  fi
done

printf 'ARTIFACTS=%s\n' "$artifact_root"
REMOTE
then
  printf 'Remote build failed. Local fallback: bash scripts/build.sh --local %s\n' "$*" >&2
  exit 1
fi

mkdir -p build/mac-output
if ! scp -q -r "$host:OneBar-artifacts/latest/." build/mac-output/; then
  printf 'Build succeeded on Mac, but artifacts could not be copied to build/mac-output.\n' >&2
fi
printf 'Artifacts: %s\n' "$repo_root/build/mac-output"
