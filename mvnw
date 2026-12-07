#!/bin/sh
# ----------------------------------------------------------------------------
# Maven Wrapper script for Unix
# ----------------------------------------------------------------------------

if [ -z "$JAVA_HOME" ]; then
  if [ -d "/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home" ]; then
    export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
  fi
fi

if [ -n "$JAVA_HOME" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi

if [ -d "/Users/aditya/.vaadin/node/bin" ]; then
  export PATH="/Users/aditya/.vaadin/node/bin:$PATH"
fi

MVN_BIN="/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin/mvn"
if [ -x "$MVN_BIN" ]; then
  exec "$MVN_BIN" "$@"
fi

if command -v mvn >/dev/null 2>&1; then
  exec mvn "$@"
fi

echo "Error: Neither Maven nor a Java runtime was found." >&2
exit 1
