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
  printf 'The Qwen helper must run on macOS.\n' >&2
  exit 2
fi

action=${1:-status}
shift || true
only_loaded=0
dry_run=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    --if-loaded) only_loaded=1 ;;
    --dry-run) dry_run=1 ;;
    *) printf 'Usage: mac-qwen.sh [status|unload [--if-loaded] [--dry-run]]\n' >&2; exit 2 ;;
  esac
  shift
done
case "$action" in
  status|unload) ;;
  *) printf 'Usage: mac-qwen.sh [status|unload [--if-loaded] [--dry-run]]\n' >&2; exit 2 ;;
esac

uid=$(id -u)
domain="gui/$uid"
root="$HOME/local-ai"
ollama=/opt/homebrew/bin/ollama

qwen_ollama_models() {
  if [[ -x "$ollama" ]] && "$ollama" ps >/dev/null 2>&1; then
    "$ollama" ps | awk 'NR > 1 && $1 ~ /^qwen/ {print $1}'
  fi
}

qwen_llama_pids() {
  ps -axww -o pid=,command= | while read -r pid command; do
    [[ "$pid" == "$$" ]] && continue
    if [[ "$command" == *"/local-ai/llama.cpp/llama-server"* && "$command" == *"/local-ai/models/Qwen"* ]]; then
      printf '%s\n' "$pid"
    fi
  done
}

router_pids() {
  ps -axww -o pid=,command= | while read -r pid command; do
    [[ "$pid" == "$$" ]] && continue
    if [[ "$command" == *"/local-ai/llama.cpp/llama-server"* && "$command" == *"/local-ai/router/models.ini"* ]]; then
      printf '%s\n' "$pid"
    fi
  done
}

is_qwen_pid() {
  local pid=$1
  local command
  command=$(ps -p "$pid" -ww -o command= 2>/dev/null || true)
  [[ "$command" == *"/local-ai/llama.cpp/llama-server"* && "$command" == *"/local-ai/models/Qwen"* ]]
}

stop_pid() {
  local pid=$1
  kill -TERM "$pid" 2>/dev/null || true
  for _ in {1..40}; do
    if ! kill -0 "$pid" 2>/dev/null; then
      return 0
    fi
    sleep 0.25
  done
  kill -KILL "$pid" 2>/dev/null || true
}

show_status() {
  local label pid rss command models pids
  for label in local.qwen.router local.qwen3.8.server; do
    if launchctl print "$domain/$label" >/dev/null 2>&1; then
      printf '%s: running\n' "$label"
    else
      printf '%s: stopped\n' "$label"
    fi
  done
  pids=$(qwen_llama_pids)
  if [[ -n "$pids" ]]; then
    printf 'Loaded llama.cpp Qwen processes:\n'
    for pid in $pids; do
      rss=$(ps -p "$pid" -o rss= | tr -d ' ')
      command=$(ps -p "$pid" -ww -o command=)
      printf '  PID %s, RSS %s MiB\n' "$pid" "$((rss / 1024))"
      printf '    %s\n' "$command"
    done
  else
    printf 'Loaded llama.cpp Qwen processes: none\n'
  fi
  models=$(qwen_ollama_models)
  if [[ -n "$models" ]]; then
    printf 'Loaded Ollama Qwen models:\n'
    while IFS= read -r model; do
      [[ -n "$model" ]] && printf '  %s\n' "$model"
    done <<< "$models"
  else
    printf 'Loaded Ollama Qwen models: none\n'
  fi
  sysctl -n vm.swapusage
}

if [[ "$action" == status ]]; then
  show_status
  exit
fi

models=$(qwen_ollama_models)
pids=$(qwen_llama_pids)
if [[ "$only_loaded" -eq 1 && -z "$models" && -z "$pids" ]]; then
  printf 'No Qwen model is loaded; nothing to unload.\n'
  exit 0
fi

if [[ "$dry_run" -eq 1 ]]; then
  printf 'Dry run; no processes will be stopped.\n'
  if [[ -n "$models" ]]; then
    while IFS= read -r model; do
      [[ -n "$model" ]] && printf 'Would unload Ollama model: %s\n' "$model"
    done <<< "$models"
  fi
  for label in local.qwen3.8.server local.qwen.router; do
    if launchctl print "$domain/$label" >/dev/null 2>&1; then
      printf 'Would boot out LaunchAgent: %s\n' "$label"
    fi
  done
  for pidfile in "$root"/logs/qwen*-manual.pid; do
    [[ -f "$pidfile" ]] || continue
    pid=$(<"$pidfile")
    if [[ "$pid" =~ ^[0-9]+$ ]] && is_qwen_pid "$pid"; then
      printf 'Would stop manual Qwen PID: %s\n' "$pid"
    fi
  done
  for pid in $(qwen_llama_pids) $(router_pids); do
    printf 'Would stop Qwen PID: %s\n' "$pid"
  done
  exit 0
fi

printf 'Unloading Qwen models...\n'
if [[ -n "$models" ]]; then
  while IFS= read -r model; do
    [[ -n "$model" ]] && "$ollama" stop "$model"
  done <<< "$models"
fi

for label in local.qwen3.8.server local.qwen.router; do
  if launchctl print "$domain/$label" >/dev/null 2>&1; then
    launchctl bootout "$domain/$label" >/dev/null 2>&1 || true
  fi
done

for pidfile in "$root"/logs/qwen*-manual.pid; do
  [[ -f "$pidfile" ]] || continue
  pid=$(<"$pidfile")
  if [[ "$pid" =~ ^[0-9]+$ ]] && is_qwen_pid "$pid"; then
    stop_pid "$pid"
  fi
  rm -f "$pidfile"
done

for pid in $(qwen_llama_pids) $(router_pids); do
  stop_pid "$pid"
done

models=$(qwen_ollama_models)
pids=$(qwen_llama_pids)
if [[ -n "$models" || -n "$pids" ]]; then
  printf 'Some Qwen models are still loaded.\n' >&2
  show_status
  exit 1
fi

printf 'Qwen models unloaded. Ollama service and non-Qwen models were left running.\n'
show_status
