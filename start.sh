#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_URL="http://localhost:8080/api/health"
FRONTEND_URL="http://localhost:4200"
BACKEND_PID=""
FRONTEND_PID=""

cleanup() {
  trap - EXIT INT TERM
  echo ""
  echo "Stopping Workspace Roster servers..."
  if [[ -n "$FRONTEND_PID" ]] && kill -0 "$FRONTEND_PID" 2>/dev/null; then
    kill "$FRONTEND_PID" 2>/dev/null || true
  fi
  if [[ -n "$BACKEND_PID" ]] && kill -0 "$BACKEND_PID" 2>/dev/null; then
    kill "$BACKEND_PID" 2>/dev/null || true
  fi
  wait 2>/dev/null || true
}

is_ready() {
  local url="$1"
  if command -v curl >/dev/null 2>&1; then
    curl -fsS --max-time 2 "$url" >/dev/null 2>&1
  else
    node -e "fetch(process.argv[1]).then(r => process.exit(r.ok ? 0 : 1)).catch(() => process.exit(1))" "$url" >/dev/null 2>&1
  fi
}

open_browser() {
  local url="$1"
  case "$(uname -s)" in
    Darwin) open "$url" ;;
    MINGW*|MSYS*|CYGWIN*) cmd.exe /c start "" "$url" >/dev/null 2>&1 ;;
    *)
      if command -v xdg-open >/dev/null 2>&1; then
        xdg-open "$url" >/dev/null 2>&1 &
      else
        echo "Open $url in your browser."
      fi
      ;;
  esac
}

trap cleanup EXIT INT TERM

if [[ ! -d "$ROOT_DIR/frontend/node_modules" ]]; then
  echo "Installing frontend dependencies..."
  (cd "$ROOT_DIR/frontend" && npm install)
fi

echo "Starting Spring Boot backend on http://localhost:8080..."
(cd "$ROOT_DIR/backend" && exec sh ./mvnw spring-boot:run) &
BACKEND_PID=$!

echo "Starting Angular frontend on http://localhost:4200..."
(cd "$ROOT_DIR/frontend" && exec npx ng serve) &
FRONTEND_PID=$!

echo "Waiting for both backend and frontend to be ready..."
until is_ready "$BACKEND_URL" && is_ready "$FRONTEND_URL"; do
  if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
    echo "Backend process exited unexpectedly." >&2
    exit 1
  fi
  if ! kill -0 "$FRONTEND_PID" 2>/dev/null; then
    echo "Frontend process exited unexpectedly." >&2
    exit 1
  fi
  sleep 1
done

echo "Both servers are ready! Opening $FRONTEND_URL..."
open_browser "$FRONTEND_URL"
echo "Press Ctrl+C to stop both servers."
wait
