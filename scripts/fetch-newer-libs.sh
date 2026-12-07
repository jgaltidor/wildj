#!/usr/bin/env bash
# Fetches the Java 8+ libraries that CompileCheckTest's newer-library cases
# rewrite and compile (docs/newer-libraries.md): their sources jars and the
# jars they need to compile, from Maven Central, at pinned versions checked
# against pinned SHA-256 sums. Not committed: they go to newer_libs/
# (gitignored), one directory per library, with the sources in src/ and the
# compile classpath in lib/.
#
# Usage: scripts/fetch-newer-libs.sh [DIR]   (default: newer_libs/ in the repo)
# Rerunning skips the files that are already there with the right sums.
#
# Licenses: Apache-2.0 (Guava and its annotations, Commons Collections,
# Commons Codec, JHeaps), EPL-2.0 or LGPL-2.1 (JGraphT, dual-licensed), MIT
# (apfloat). They're only downloaded for the tests, not redistributed.
set -euo pipefail

repo=$(cd "$(dirname "$0")/.." && pwd)
dest=${1:-$repo/newer_libs}
central=https://repo1.maven.org/maven2

# library  kind  Maven path  SHA-256
artifacts=$(cat <<'EOF'
guava-33.8.0-jre src com/google/guava/guava/33.8.0-jre/guava-33.8.0-jre-sources.jar 4f183ff540044f5ce4f9c1084888510632dfac2953ced0da45760bc74d99f4ca
guava-33.8.0-jre lib com/google/guava/failureaccess/1.0.3/failureaccess-1.0.3.jar cbfc3906b19b8f55dd7cfd6dfe0aa4532e834250d7f080bd8d211a3e246b59cb
guava-33.8.0-jre lib org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar 070d75f261fe4c5b8202508366715f7f2d4660f88c8ef7e6d3575e48c9683b66
guava-33.8.0-jre lib com/google/errorprone/error_prone_annotations/2.52.0/error_prone_annotations-2.52.0.jar 24822b246a2da324006fc5a1c940b1d2cf9cd716e530155c39fea695d5ab01c4
guava-33.8.0-jre lib com/google/j2objc/j2objc-annotations/3.1/j2objc-annotations-3.1.jar 84d3a150518485f8140ea99b8a985656749629f6433c92b80c75b36aba3b099b
commons-collections4-4.6.0 src org/apache/commons/commons-collections4/4.6.0/commons-collections4-4.6.0-sources.jar 2caf7d2e94b12b3433f9f12ab3b37b7d16626deb2ed4ed13d401ac53d2f5d5c5
commons-collections4-4.6.0 lib commons-codec/commons-codec/1.22.1/commons-codec-1.22.1.jar 78a5d732fbd715e2d10bd7150d2f8030bae57267f8aacc5c88f642cb6c2e5d3f
jgrapht-core-1.5.3 src org/jgrapht/jgrapht-core/1.5.3/jgrapht-core-1.5.3-sources.jar a0c83fee78d65932ee2086402602d4349892a6cadafef04d32d76523f150c1f9
jgrapht-core-1.5.3 lib org/jheaps/jheaps/0.14/jheaps-0.14.jar 49a9898da3758659388f1333c53ccadb6fbd142a7d18aa7b1a33577090684279
jgrapht-core-1.5.3 lib org/apfloat/apfloat/1.14.0/apfloat-1.14.0.jar 14fa3dee487b9d8de6d0ff7c39526159405c0879a65c817f959c9575e4b14820
EOF
)

sha256() {
    if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

mkdir -p "$dest/downloads"
while read -r library kind path sum; do
    jar=$dest/downloads/$(basename "$path")
    if [[ ! -f $jar || $(sha256 "$jar") != "$sum" ]]; then
        echo "fetching $(basename "$path")"
        curl -fsSL -o "$jar.part" "$central/$path"
        actual=$(sha256 "$jar.part")
        if [[ $actual != "$sum" ]]; then
            rm -f "$jar.part"
            echo "error: $(basename "$path") has SHA-256 $actual, expected $sum" >&2
            exit 1
        fi
        mv "$jar.part" "$jar"
    fi
    if [[ $kind == src ]]; then
        src=$dest/$library/src
        if [[ ! -f $src/.fetched || $(cat "$src/.fetched") != "$sum" ]]; then
            rm -rf "$src"
            mkdir -p "$src"
            (cd "$src" && unzip -q "$jar" -x 'META-INF/*')
            echo "$sum" > "$src/.fetched"
        fi
    else
        mkdir -p "$dest/$library/lib"
        cp "$jar" "$dest/$library/lib/"
    fi
done <<< "$artifacts"
echo "newer libraries in $dest"
