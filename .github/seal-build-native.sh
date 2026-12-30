#!/usr/bin/env bash
# Builds OpenSSL $OPENSSL_VERSION and tomcat-native (tag $TCNATIVE_VERSION,
# the version build.properties.default pins) into ~/native, the way upstream
# .travis.yml builds tomcat-native for the APR connector tests:
#   ~/native/openssl   - libssl/libcrypto + the openssl binary used by the
#                        OpenSSL cipher tests (test.openssl.path)
#   ~/native/tcnative  - libtcnative-1.so (test.apr.loc)
# APR itself comes from the system libapr1-dev; the APR source tree is cloned
# only because tomcat-native's buildconf needs its build/ macros. The result
# is cached by the workflow.
set -euo pipefail

: "${OPENSSL_VERSION:?}" "${OPENSSL_SHA256:?}" "${TCNATIVE_VERSION:?}" "${JAVA_HOME:?}"
PREFIX="$HOME/native"
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

retry() {
    local i
    for i in 1 2 3 4 5 6; do
        if "$@"; then return 0; fi
        echo "attempt $i of '$*' failed, retrying in 20s"
        sleep 20
    done
    return 1
}

sudo apt-get install -y -qq autoconf libtool-bin python3 > /dev/null

# --- OpenSSL --------------------------------------------------------------
TAG="OpenSSL_${OPENSSL_VERSION//./_}"
fetch_openssl() {
    rm -rf "$WORK/openssl.tar.gz"
    curl -fsSL -o "$WORK/openssl.tar.gz" \
        "https://github.com/openssl/openssl/releases/download/$TAG/openssl-$OPENSSL_VERSION.tar.gz" &&
    echo "$OPENSSL_SHA256  $WORK/openssl.tar.gz" | sha256sum -c -
}
retry fetch_openssl
tar -xzf "$WORK/openssl.tar.gz" -C "$WORK"
(
    cd "$WORK/openssl-$OPENSSL_VERSION"
    ./config --prefix="$PREFIX/openssl" --openssldir="$PREFIX/openssl/ssl" shared no-tests > /dev/null
    make -s -j"$(nproc)" > /dev/null
    make -s install_sw > /dev/null
)
LD_LIBRARY_PATH="$PREFIX/openssl/lib" "$PREFIX/openssl/bin/openssl" version

# --- tomcat-native --------------------------------------------------------
retry git clone -q --depth 1 -b 1.7.x https://github.com/apache/apr.git "$WORK/apr"
retry git clone -q --depth 1 -b "$TCNATIVE_VERSION" https://github.com/apache/tomcat-native.git "$WORK/tomcat-native"
(
    cd "$WORK/tomcat-native/native"
    sh buildconf --with-apr="$WORK/apr"
    ./configure --with-apr=/usr/bin/apr-1-config --with-java-home="$JAVA_HOME" \
        --with-ssl="$PREFIX/openssl" --prefix="$PREFIX/tcnative" > /dev/null
    make -s -j"$(nproc)" > /dev/null
    make -s install > /dev/null
)
ls -l "$PREFIX/tcnative/lib"
