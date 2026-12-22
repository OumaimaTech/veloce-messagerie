#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
exec bash mvnw -pl client -am clean verify
