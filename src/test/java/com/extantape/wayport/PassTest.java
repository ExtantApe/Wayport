package com.extantape.wayport;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PassTest {
    /** Made up: key bytes 0 to 31, nonce bytes 0x10 to 0x1f. Waystation's own TransferPass makes the same bytes (scripts/verify-pass-against-waystation.sh). */
    static final byte[] KEY = new byte[32];
    static final byte[] NONCE = new byte[16];
    static final UUID PLAYER = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
    static final long NOW = 1_700_000_000_000L;
    static final String VECTOR = "0100112233445566778899aabbccddeeff000c6172726976616c2d746573740000018bcfe568000000018bcfe6526010"
            + "1112131415161718191a1b1c1d1e1f75db0de2dcc9a3c4bd5604f3c2a369307991e826c9a29ecd7d35dd7ed314e8d1";

    static {
        for (int i = 0; i < 32; i++) KEY[i] = (byte) i;
        for (int i = 0; i < 16; i++) NONCE[i] = (byte) (0x10 + i);
    }

    @Test
    void theFixedVectorIsExactlyTheseBytes() {
        assertEquals(VECTOR, HexFormat.of().formatHex(Pass.make(KEY, PLAYER, "arrival-test", NOW, 60_000, NONCE)));
    }

    @Test
    void theLayoutIsVersionPlayerNameTimesNonceAndSignature() throws Exception {
        byte[] pass = Pass.make(KEY, PLAYER, "arrival-test", NOW, 60_000, NONCE);
        ByteBuffer b = ByteBuffer.wrap(pass);
        assertEquals(1, b.get());
        assertEquals(PLAYER, new UUID(b.getLong(), b.getLong()));
        byte[] name = new byte[b.getShort()];
        b.get(name);
        assertEquals("arrival-test", new String(name, StandardCharsets.UTF_8));
        assertEquals(NOW, b.getLong());
        assertEquals(NOW + 60_000, b.getLong());
        byte[] nonce = new byte[16];
        b.get(nonce);
        assertArrayEquals(NONCE, nonce);
        assertEquals(32, b.remaining());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(KEY, "HmacSHA256"));
        mac.update(pass, 0, pass.length - 32);
        byte[] expected = mac.doFinal();
        byte[] got = new byte[32];
        b.get(got);
        assertArrayEquals(expected, got);
    }

    @Test
    void aNameWithNonAsciiLettersIsUtf8() {
        byte[] pass = Pass.make(KEY, PLAYER, "café", NOW, 60_000, NONCE);
        assertEquals(1 + 16 + 2 + 5 + 8 + 8 + 16 + 32, pass.length);
    }

    @Test
    void everyPassGetsItsOwnNonceAndTheFleetingMinute() {
        byte[] a = Pass.make(KEY, PLAYER, "arrival-test", NOW);
        byte[] b = Pass.make(KEY, PLAYER, "arrival-test", NOW);
        assertNotEquals(HexFormat.of().formatHex(a), HexFormat.of().formatHex(b));
        assertEquals(NOW + 60_000, ByteBuffer.wrap(a).position(1 + 16 + 2 + 12 + 8).getLong());
    }

    @Test
    void aChangedKeyChangesTheSignature() {
        byte[] other = KEY.clone();
        other[31]++;
        assertNotEquals(HexFormat.of().formatHex(Pass.make(KEY, PLAYER, "x", NOW, 1, NONCE)),
                HexFormat.of().formatHex(Pass.make(other, PLAYER, "x", NOW, 1, NONCE)));
    }

    @Test
    void aGoodKeyFileReads(@TempDir Path dir) throws Exception {
        Path f = keyFile(dir, 32, "rw-------");
        Pass.Key k = Pass.readKey(f);
        assertTrue(k.usable());
        assertNull(k.problem());
        assertEquals(32, k.bytes().length);
    }

    @Test
    void aMissingShortOrOpenKeyFileIsRefusedWithAReasonThatNeverHoldsTheKey(@TempDir Path dir) throws Exception {
        Pass.Key missing = Pass.readKey(dir.resolve("nope.key"));
        assertFalse(missing.usable());
        assertEquals("nope.key is missing", missing.problem());

        Pass.Key shortKey = Pass.readKey(keyFile(dir, 31, "rw-------"));
        assertFalse(shortKey.usable());
        assertTrue(shortKey.problem().contains("31 bytes"), shortKey.problem());

        Path open = keyFile(dir, 40, "rw-r--r--");
        Pass.Key openKey = Pass.readKey(open);
        assertFalse(openKey.usable());
        assertTrue(openKey.problem().contains("chmod 600"), openKey.problem());
        assertNull(openKey.bytes());

        Pass.Key folder = Pass.readKey(dir);
        assertFalse(folder.usable());
    }

    private static Path keyFile(Path dir, int bytes, String perms) throws Exception {
        Path f = Files.createTempFile(dir, "k", ".key");
        byte[] data = new byte[bytes];
        new java.security.SecureRandom().nextBytes(data);
        Files.write(f, data);
        Files.setPosixFilePermissions(f, PosixFilePermissions.fromString(perms));
        return f;
    }
}
