package io.github.spellmaster.shell.server.security;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher(1_000);

    @Test
    void verifiesCorrectPasswordOnly() {
        PasswordHash stored = hasher.hash("Пароль-123".toCharArray());
        assertTrue(hasher.verify("Пароль-123".toCharArray(), stored));
        assertFalse(hasher.verify("пароль-123".toCharArray(), stored));
        assertFalse(hasher.verify("".toCharArray(), stored));
    }

    @Test
    void samePasswordGetsDifferentSaltAndHash() {
        PasswordHash a = hasher.hash("secret".toCharArray());
        PasswordHash b = hasher.hash("secret".toCharArray());
        assertNotEquals(a.salt(), b.salt());
        assertNotEquals(a.hash(), b.hash());
    }

    @Test
    void hashHasExpectedSizes() {
        PasswordHash h = hasher.hash("secret".toCharArray());
        assertEquals(32, Base64.getDecoder().decode(h.hash()).length, "256 біт");
        assertEquals(16, Base64.getDecoder().decode(h.salt()).length, "сіль 16 байт");
        assertEquals(1_000, h.iterations());
        assertFalse(h.toString().contains(h.hash()), "хеш не виводиться в toString");
    }

    @Test
    void hashWithFewerIterationsNeedsRehash() {
        PasswordHash old = new PasswordHasher(500).hash("secret".toCharArray());
        assertTrue(hasher.needsRehash(old));
        assertTrue(hasher.verify("secret".toCharArray(), old), "старий хеш усе ще перевіряється");
        assertFalse(hasher.needsRehash(hasher.hash("secret".toCharArray())));
    }

    @Test
    void defaultIterationsFollowRecommendation() {
        PasswordHasher strong = new PasswordHasher();
        PasswordHash h = strong.hash("secret".toCharArray());
        assertEquals(PasswordHasher.DEFAULT_ITERATIONS, h.iterations());
        assertTrue(strong.verify("secret".toCharArray(), h));
    }
}
