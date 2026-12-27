#!/bin/sh
set -eu

cd "$(dirname "$0")/.."
./mvnw -B clean package

set -- target/paper-campus-shop-*.jar
if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then
    echo 'Expected one executable shop JAR in target/' >&2
    exit 1
fi

release=${1##*/}
release=${release%.jar}
mkdir "target/$release"
cp "$1" "target/$release/shop.jar"
cp src/main/resources/schema.sql "target/$release/schema.sql"
cp docs/deployment.md "target/$release/README.md"

cd target
archive="$release.tar.gz"
COPYFILE_DISABLE=1 tar -czf "$archive" "$release"
if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$archive" > "$archive.sha256"
else
    shasum -a 256 "$archive" > "$archive.sha256"
fi
printf 'Release: target/%s\n' "$archive"
cat "$archive.sha256"
