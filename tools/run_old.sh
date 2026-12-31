#!/bin/bash
# Runs the server test for one version. Older servers need IPv6, which this container lacks, so a small shim stands in.
cd "$(dirname "$0")" && BETA=1 LD_SHIM=/tmp/shim/v6.so timeout 100 python3 bds_test.py "$1" > /tmp/out-$(basename "$1" .zip).txt 2>&1
