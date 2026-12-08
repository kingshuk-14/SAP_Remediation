#!/usr/bin/env bash
# Builds the React client into the Spring Boot jar and runs it on :8080.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"

echo "== React build =="
cd "$ROOT/frontend"
npm ci --no-audit --no-fund || npm install --no-audit --no-fund
npm run build

echo "== Merge into backend resources =="
rm -rf "$ROOT/backend/src/main/resources/static"
mkdir -p "$ROOT/backend/src/main/resources/static"
cp -r dist/* "$ROOT/backend/src/main/resources/static/"

echo "== Spring Boot package =="
cd "$ROOT/backend"
mvn -B clean package

echo "== Run =="
exec java -jar target/remediation-command-center-1.0.0.jar
