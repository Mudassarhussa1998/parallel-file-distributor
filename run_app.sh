#!/bin/bash
# Start the app on macOS or Linux from a terminal.
cd "$(dirname "$0")" || exit 1

if [ ! -d out ]; then
  echo "Not built yet. Running build first..."
  ./build.sh || exit 1
fi

java -cp out com.pdc.filedist.app.MainUI
