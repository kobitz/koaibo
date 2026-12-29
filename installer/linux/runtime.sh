#!/bin/bash
set -euo pipefail
file=jbr-21.0.13.1-linux-x64-b1163.136.tar.gz
hash=44f538a9df789f72fb3ff6f6ed7e702fb4809696d7958d7d7fb5de652bfabc3786f1415786267cc40c3357a9d81093bd11f746911b03f5295f001ece8dd89fec
mkdir -p target
tmp=$(mktemp -d target/jbr.XXXXXX)
curl -fsSL --retry 3 "https://cache-redirector.jetbrains.com/intellij-jbr/$file" -o "$tmp/$file"
echo "$hash  $tmp/$file" | sha512sum -c -
mkdir "$tmp/jbr"
tar -xzf "$tmp/$file" -C "$tmp/jbr" --strip-components=1
test -x "$tmp/jbr/bin/java"
test -f "$tmp/jbr/lib/modules"
mv -T "$tmp/jbr" target/jbr
