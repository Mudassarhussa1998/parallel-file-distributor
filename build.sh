#!/bin/bash
# Compile the project on macOS or Linux.
cd "$(dirname "$0")" || exit 1

if ! command -v javac >/dev/null 2>&1; then
  echo "JDK not found. Install it (macOS: brew install openjdk)."
  exit 1
fi

mkdir -p out
rm -f sources.txt
while IFS= read -r file; do
  printf '"%s"\n' "$(cd "$(dirname "$file")" && pwd)/$(basename "$file")" >> sources.txt
done < <(find src -name "*.java")
javac -d out @sources.txt
status=$?
rm -f sources.txt

if [ $status -eq 0 ]; then
  echo "Build complete. Start with:  ./run_app.sh   (or double-click run_app.command on macOS)"
else
  echo "Build failed - see the errors above."
fi
