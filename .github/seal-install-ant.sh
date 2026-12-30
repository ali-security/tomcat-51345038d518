#!/usr/bin/env bash
# Installs Apache Ant $ANT_VERSION (the release toolchain recorded in
# build.properties.release) into ~/tools and puts it first on PATH for the
# following workflow steps. archive.apache.org drops connections, so the
# download is retried; the install dir is cached by the workflow.
set -euo pipefail

: "${ANT_VERSION:?ANT_VERSION must be set}"
DEST="$HOME/tools/apache-ant-$ANT_VERSION"

if [ ! -x "$DEST/bin/ant" ]; then
    mkdir -p "$HOME/tools"
    TGZ="$HOME/tools/apache-ant-$ANT_VERSION-bin.tar.gz"
    URL="https://archive.apache.org/dist/ant/binaries/apache-ant-$ANT_VERSION-bin.tar.gz"
    ok=0
    for i in 1 2 3 4 5 6; do
        if curl -fsSL --retry 3 --retry-delay 10 -o "$TGZ" "$URL" && tar -tzf "$TGZ" > /dev/null; then
            ok=1
            break
        fi
        echo "Ant download attempt $i failed, retrying in 30s"
        sleep 30
    done
    test "$ok" = 1
    tar -xzf "$TGZ" -C "$HOME/tools"
    rm -f "$TGZ"
fi

if [ -n "${GITHUB_ENV:-}" ]; then
    echo "ANT_HOME=$DEST" >> "$GITHUB_ENV"
    echo "$DEST/bin" >> "$GITHUB_PATH"
fi
ANT_HOME="$DEST" "$DEST/bin/ant" -version
