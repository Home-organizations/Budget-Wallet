#!/usr/bin/env bash
set -euo pipefail

# Runtime-only GitHub Actions watcher for savant47/Budget-Wallet.
# Zero hardcoded tokens: credentials are fetched dynamically via `git credential fill`.

DEFAULT_REPO="savant47/Budget-Wallet"
POLL_INTERVAL="${POLL_INTERVAL:-15}"
MAX_WAIT_SECONDS="${MAX_WAIT_SECONDS:-900}"

detect_repo() {
  local remote_url
  remote_url="$(git remote get-url origin 2>/dev/null || true)"
  if [[ "$remote_url" =~ github\.com[:/]([^/]+/[^/.]+)(\.git)?$ ]]; then
    echo "${BASH_REMATCH[1]}"
  else
    echo "$DEFAULT_REPO"
  fi
}

REPO="${GITHUB_REPO:-$(detect_repo)}"
COMMIT_SHA="${1:-$(git rev-parse HEAD 2>/dev/null || true)}"

if [ -z "$COMMIT_SHA" ]; then
  echo "ERROR: Could not determine commit SHA. Run inside a git repository or pass <sha> as argument."
  exit 1
fi

TOKEN="$(
  printf "protocol=https\nhost=github.com\n\n" | git credential fill 2>/dev/null \
    | awk -F= '$1=="password"{print $2; exit}'
)"

if [ -z "$TOKEN" ]; then
  echo "ERROR: No GitHub token returned by 'git credential fill'."
  echo "Configure git credentials (e.g., gh auth login or credential helper) and retry."
  exit 1
fi

api_get() {
  local url="$1"
  curl -fsSL \
    -H "Accept: application/vnd.github+json" \
    -H "Authorization: Bearer ${TOKEN}" \
    -H "X-GitHub-Api-Version: 2022-11-28" \
    "$url"
}

echo "Watching GitHub Actions for ${REPO} @ ${COMMIT_SHA:0:8} ..."
START_TS="$(date +%s)"
RUN_ID=""
RUN_URL=""

while true; do
  NOW_TS="$(date +%s)"
  ELAPSED="$((NOW_TS - START_TS))"
  if [ "$ELAPSED" -ge "$MAX_WAIT_SECONDS" ]; then
    echo "CI_TIMEOUT: Exceeded ${MAX_WAIT_SECONDS}s waiting for workflow run."
    exit 2
  fi

  RUNS_JSON="$(api_get "https://api.github.com/repos/${REPO}/actions/runs?head_sha=${COMMIT_SHA}&per_page=5")"
  PARSED="$(python3 -c '
import json, sys
data = json.load(sys.stdin)
runs = data.get("workflow_runs", [])
if not runs:
    print("WAITING|||")
else:
    r = sorted(runs, key=lambda x: x.get("created_at", ""), reverse=True)[0]
    print(f"{r.get(\"status\",\"\")}|{r.get(\"conclusion\") or \"\"}|{r.get(\"id\",\"\")}|{r.get(\"html_url\",\"\")}")
' <<< "$RUNS_JSON")"

  IFS='|' read -r STATUS CONCLUSION RUN_ID RUN_URL <<< "$PARSED"

  if [ "$STATUS" = "WAITING" ] || [ -z "$RUN_ID" ]; then
    echo "[${ELAPSED}s] Waiting for workflow run to register..."
    sleep "$POLL_INTERVAL"
    continue
  fi

  echo "[${ELAPSED}s] Run #${RUN_ID} status=${STATUS} conclusion=${CONCLUSION:-pending} (${RUN_URL})"

  if [ "$STATUS" = "completed" ]; then
    if [ "$CONCLUSION" = "success" ]; then
      echo "CI_SUCCESS: ${RUN_URL}"
      RELEASE_URL="https://github.com/${REPO}/releases/latest"
      echo "Latest release page: ${RELEASE_URL}"
      exit 0
    fi

    echo "CI_FAILURE: conclusion=${CONCLUSION} (${RUN_URL})"
    echo "Extracting error details from failed jobs..."

    JOBS_JSON="$(api_get "https://api.github.com/repos/${REPO}/actions/runs/${RUN_ID}/jobs")"
    FAILED_JOB_IDS="$(python3 -c '
import json, sys
data = json.load(sys.stdin)
for j in data.get("jobs", []):
    if j.get("conclusion") in ("failure", "timed_out", "cancelled"):
        print(f"{j[\"id\"]}|{j.get(\"name\",\"\")}")
' <<< "$JOBS_JSON")"

    while IFS='|' read -r JOB_ID JOB_NAME; do
      [ -z "$JOB_ID" ] && continue
      echo "---- Failed Job: ${JOB_NAME} (#${JOB_ID}) ----"
      LOG_FILE="$(mktemp)"
      if curl -fsSL \
        -H "Accept: application/vnd.github+json" \
        -H "Authorization: Bearer ${TOKEN}" \
        -H "X-GitHub-Api-Version: 2022-11-28" \
        "https://api.github.com/repos/${REPO}/actions/jobs/${JOB_ID}/logs" \
        -o "$LOG_FILE"; then
        grep -E 'e: file:///|FAILURE:|What went wrong:|Execution failed|ERROR:|Exception:|Unresolved reference|AAPT:' "$LOG_FILE" \
          | tail -n 80 || tail -n 80 "$LOG_FILE"
      else
        echo "Could not download logs for job #${JOB_ID}."
      fi
      rm -f "$LOG_FILE"
    done <<< "$FAILED_JOB_IDS"

    exit 1
  fi

  sleep "$POLL_INTERVAL"
done
