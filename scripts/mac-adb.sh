#!/usr/bin/env bash
set -euo pipefail

remote_helper=0
if [[ "${1:-}" == "--remote-helper" ]]; then
  remote_helper=1
  shift
elif [[ $(uname -s) == Darwin ]]; then
  remote_helper=1
fi

if [[ "$remote_helper" -eq 0 ]]; then
  action=${1:-status}
  shift || true
  host=${ONEBAR_MAC_HOST:-macmini-files}
  printf -v action_q '%q' "$action"
  if [[ $# -gt 0 ]]; then
    printf -v extra_q '%q ' "$@"
  else
    extra_q=
  fi
  ssh -o BatchMode=yes -o ConnectTimeout=10 "$host" "bash -s -- --remote-helper $action_q $extra_q" < "$0"
  exit
fi

if [[ $(uname -s) != Darwin ]]; then
  printf 'The ADB helper must run on macOS.\n' >&2
  exit 2
fi

action=${1:-status}
shift || true
adb="$HOME/Library/Android/sdk/platform-tools/adb"
endpoint_file="$HOME/.onebar-adb-endpoints"

case "$action" in
  status)
    "$adb" devices -l
    "$adb" mdns services
    ;;
  connect)
    endpoints=("$@")
    if [[ ${#endpoints[@]} -eq 0 && -f "$endpoint_file" ]]; then
      while IFS= read -r endpoint; do
        [[ -n "$endpoint" ]] && endpoints+=("$endpoint")
      done < "$endpoint_file"
    fi
    if [[ ${#endpoints[@]} -eq 0 ]]; then
      while IFS= read -r endpoint; do
        [[ -n "$endpoint" ]] && endpoints+=("$endpoint")
      done < <("$adb" mdns services | awk '$2 == "_adb-tls-connect._tcp" {print $3}')
    fi
    if [[ ${#endpoints[@]} -eq 0 ]]; then
      printf 'No ADB endpoints found; pass IP:PORT arguments.\n' >&2
      exit 2
    fi
    "$adb" start-server >/dev/null
    connected=$("$adb" devices | awk 'NR > 1 && $2 == "device" && $1 ~ /:/ {print $1}' | tr '\n' ' ')
    for endpoint in "${endpoints[@]}"; do
      if [[ " $connected " == *" $endpoint "* ]]; then
        continue
      fi
      "$adb" connect "$endpoint"
    done
    "$adb" devices | awk 'NR > 1 && $2 == "device" && $1 ~ /:/ {print $1}' > "$endpoint_file"
    chmod 600 "$endpoint_file"
    if [[ ! -s "$endpoint_file" ]]; then
      printf 'No phone is authorized and connected.\n' >&2
      exit 1
    fi
    "$adb" devices -l
    ;;
  *)
    printf 'Usage: mac-adb.sh [status|connect [IP:PORT ...]]\n' >&2
    exit 2
    ;;
esac
