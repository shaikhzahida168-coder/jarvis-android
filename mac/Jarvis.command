#!/bin/bash
# Double-click in Finder to start J.A.R.V.I.S.
cd "$(dirname "$0")"
[ -d node_modules ] || npm install
npm start
