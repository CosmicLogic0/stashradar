#!/bin/bash
# get-logiclib.sh <loader> <minecraft version> <logiclib version> <folder>
# Downloads LogicLib's tested jar (read-only dependency): the released one, else the one from the version's own test run.
set -euo pipefail
J="logiclib-$1-$2-$3.jar"; mkdir -p "$4"
for P in "dist/$J" "port-results/jars/$J" "port-results-mc-26.4/jars/$J" "port-results-update/$3/jars/$J"; do
  if curl -fsSL -o "$4/$J" "https://raw.githubusercontent.com/CosmicLogic0/logiclib/$P"; then echo "$P"; exit 0; fi
done
echo "::error::LogicLib has no jar $J yet" >&2; exit 1
