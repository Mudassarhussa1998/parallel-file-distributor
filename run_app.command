#!/bin/bash
# macOS one-click launcher.
# Double-click this file in Finder to build (first time) and start the app.
# First run: if macOS blocks it, right-click the file -> Open -> Open.

cd "$(dirname "$0")" || exit 1

# Check Java is available.
if ! command -v java >/dev/null 2>&1; then
  echo "Java is not installed. Install it with:  brew install openjdk"
  echo "Then double-click this file again."
  read -n 1 -s -r -p "Press any key to close..."
  exit 1
fi

# Compile once if the out/ folder is missing.
if [ ! -d out ]; then
  echo "Compiling (first run only)..."
  find src -name "*.java" > sources.txt
  javac -d out @sources.txt
  rm -f sources.txt
  echo "Done."
fi

echo "Starting Parallel File Distributor..."
java -cp out com.pdc.filedist.app.MainUI
