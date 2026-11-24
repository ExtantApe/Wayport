package com.extantape.wayport;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The signed pass a guarded server asks for, carried in the transfer cookie {@code waystation:pass}. Waystation's
 * arrival guard admits a transferred player only with a valid, unused pass made for them and for that server. This
 * is the same version 1 layout, written here so Wayport needs nothing from Waystation:
 *
 * <pre>
 * version (1 byte, value 1) | player UUID (16 bytes: most, then least significant) | server name length (2 bytes)
 * | server name (UTF-8) | made at (8 bytes, epoch ms) | valid until (8 bytes, epoch ms) | nonce (16 random bytes)
 * | HMAC-SHA256 of everything above (32 bytes, key shared by both servers)
 * </pre>
 *
 * All numbers are big-endian. Owner, 2026-11-24 (D283): Wayport carries the same pass the fargate does.
 */
final class Pass {
    /** The cookie the guarded server reads. The name is Waystation's, because that is what the guard asks for. */
    static final String COOKIE_NAMESPACE = "waystation";
    static final String COOKIE_NAME = "pass";
    static final int VERSION = 1;
    static final int MIN_KEY_BYTES = 32;
    static final int NONCE_BYTES = 16;
    static final int MAC_BYTES = 32;
    /** How long a pass lasts. The fargate uses the same minute; the pass is made at the moment of the transfer. */
    static final long TTL_MS = 60_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Pass() {}

    static byte[] make(byte[] key, UUID player, String server, long nowMs) {
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        return make(key, player, server, nowMs, TTL_MS, nonce);
    }

    static byte[] make(byte[] key, UUID player, String server, long nowMs, long ttlMs, byte[] nonce) {
        byte[] name = server.getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(1 + 16 + 2 + name.length + 8 + 8 + NONCE_BYTES + MAC_BYTES);
        b.put((byte) VERSION).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits())
                .putShort((short) name.length).put(name).putLong(nowMs).putLong(nowMs + ttlMs).put(nonce);
        byte[] signed = new byte[b.position()];
        b.flip();
        b.get(signed);
        byte[] mac = mac(key, signed);
        byte[] out = new byte[signed.length + MAC_BYTES];
        System.arraycopy(signed, 0, out, 0, signed.length);
        System.arraycopy(mac, 0, out, signed.length, MAC_BYTES);
        return out;
    }

    private static byte[] mac(byte[] key, byte[] data) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(key, "HmacSHA256"));
            return m.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The shared key, or a problem saying what is wrong with the file. Never the key's contents. */
    record Key(byte[] bytes, String problem) {
        boolean usable() {
            return problem == null;
        }
    }

    /** Reads the key file with the same checks the guarded server makes: present, private to the server's user, 32 bytes or more. */
    static Key readKey(Path file) {
        String name = String.valueOf(file.getFileName());
        try {
            if (!Files.isRegularFile(file)) return new Key(null, name + " is missing");
            try {
                for (PosixFilePermission p : Files.getPosixFilePermissions(file)) {
                    if (p != PosixFilePermission.OWNER_READ && p != PosixFilePermission.OWNER_WRITE) {
                        return new Key(null, name + " can be read or run by others; it must be readable by the server's user only (chmod 600)");
                    }
                }
            } catch (UnsupportedOperationException notPosix) {
                // Not a POSIX file system: nothing to check here.
            }
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length < MIN_KEY_BYTES) {
                return new Key(null, name + " holds " + bytes.length + " bytes; it needs at least " + MIN_KEY_BYTES + " random bytes");
            }
            return new Key(bytes, null);
        } catch (IOException e) {
            return new Key(null, name + " couldn't be read (" + e.getClass().getSimpleName() + ")");
        }
    }

}
