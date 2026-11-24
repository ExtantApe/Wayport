#!/bin/bash
# Makes a pass with Wayport's Pass class and checks it with Waystation's own TransferPass.check, compiled from source.
# Usage: scripts/verify-pass-against-waystation.sh <path to Waystation's TransferPass.java>
# Get the file without touching a working tree:
#   git -C <waystation> show origin/main:src/main/java/com/extantape/waystation/TransferPass.java > <file>
# Works in its own temp folder and removes only that folder on exit. Uses a made-up key, never a real one.
set -euo pipefail
src="${1:?path to TransferPass.java}"
here="$(cd "$(dirname "$0")/.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -r "$tmp"' EXIT
JH="${JAVA_HOME_25:-$(/usr/libexec/java_home -v 25 2>/dev/null || true)}"; [ -n "$JH" ] && export PATH="$JH/bin:$PATH"
api="$(find "$HOME/.gradle" -name 'paper-api-26.1*.jar' ! -name '*sources*' 2>/dev/null | head -1)"
[ -n "$api" ] || { echo "paper-api jar not in the Gradle cache; run ./gradlew build first" >&2; exit 2; }
mkdir -p "$tmp/src/com/extantape/waystation" "$tmp/src/com/extantape/wayport" "$tmp/out"
cp "$src" "$tmp/src/com/extantape/waystation/TransferPass.java"
cp "$here/src/main/java/com/extantape/wayport/Pass.java" "$tmp/src/com/extantape/wayport/"
cat > "$tmp/src/com/extantape/wayport/Cross.java" <<'JAVA'
package com.extantape.wayport;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.UUID;

public class Cross {
    static boolean has(Object result, String what) {
        return result.toString().contains(what);
    }

    public static void main(String[] a) throws Exception {
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) key[i] = (byte) i;
        byte[] nonce = new byte[16];
        for (int i = 0; i < 16; i++) nonce[i] = (byte) (0x10 + i);
        UUID id = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
        long now = 1_700_000_000_000L;
        byte[] pass = Pass.make(key, id, "arrival-test", now, 60_000, nonce);
        System.out.println("hex " + HexFormat.of().formatHex(pass));
        Class<?> tp = Class.forName("com.extantape.waystation.TransferPass");
        var check = tp.getDeclaredMethod("check", byte[].class, byte[].class, UUID.class, String.class, long.class);
        check.setAccessible(true);
        var make = tp.getDeclaredMethod("make", byte[].class, UUID.class, String.class, long.class, long.class, byte[].class);
        make.setAccessible(true);
        byte[] theirs = (byte[]) make.invoke(null, key, id, "arrival-test", now, 60_000L, nonce);
        boolean ok = Arrays.equals(pass, theirs);
        System.out.println("identical to Waystation's make: " + ok);
        boolean c1 = has(check.invoke(null, key, pass, id, "arrival-test", now + 1000), "OK");
        boolean c2 = has(check.invoke(null, key, pass, id, "other", now + 1000), "WRONG_SERVER");
        boolean c3 = has(check.invoke(null, key, pass, id, "arrival-test", now + 70_000), "EXPIRED");
        byte[] key2 = key.clone();
        key2[0]++;
        boolean c4 = has(check.invoke(null, key2, pass, id, "arrival-test", now), "BAD_SIGNATURE");
        long t = System.currentTimeMillis();
        byte[] live = Pass.make(key, id, "arrival-test", t);
        boolean c5 = has(check.invoke(null, key, live, id, "arrival-test", t), "OK");
        System.out.println("Waystation accepts it: " + c1 + "; wrong server refused: " + c2 + "; expired refused: " + c3
                + "; wrong key refused: " + c4 + "; random-nonce pass accepted: " + c5);
        if (!(ok && c1 && c2 && c3 && c4 && c5)) {
            System.out.println("FAIL");
            System.exit(1);
        }
        System.out.println("PASS");
    }
}
JAVA
javac --release 25 -cp "$api" -d "$tmp/out" "$tmp"/src/com/extantape/waystation/*.java "$tmp"/src/com/extantape/wayport/*.java
java -cp "$tmp/out:$api" com.extantape.wayport.Cross
