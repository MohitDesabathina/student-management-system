# Sourced by the other .sh scripts, from the app folder. Sets JAVA and MVNW.
JAVA=java
[ -z "${JAVA_HOME:-}" ] || JAVA="$JAVA_HOME/bin/java"
if ! "$JAVA" -XshowSettings:properties -version 2>&1 | grep -q 'java.specification.version = 21'; then
  echo "JDK 21 is required. On a Mac:  brew install --cask temurin@21" >&2
  echo "Then open a new terminal, or set JAVA_HOME to the JDK 21 folder." >&2
  exit 1
fi
MAVEN_USER_HOME="$PWD/.runtime/m2home"
case "$(uname)" in
  # Git Bash on Windows: the .cmd wrapper avoids needing unzip.
  MINGW* | MSYS* | CYGWIN*) MVNW=./mvnw.cmd; MAVEN_USER_HOME="$(cygpath -w "$MAVEN_USER_HOME")" ;;
  *) MVNW=./mvnw ;;
esac
export MAVEN_USER_HOME
