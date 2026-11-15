package io.github.spellmaster.shell.server.security;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Хешування паролів алгоритмом PBKDF2 з HMAC-SHA256 (НФВ-03).
 *
 * <p>Для кожного пароля генерується випадкова сіль 16 байт, тож однакові паролі мають різні хеші,
 * а заздалегідь обчислені таблиці хешів не допомагають. Велика кількість ітерацій робить перебір
 * паролів повільним. Порівняння хешів виконується за сталий час.
 */
public final class PasswordHasher {

    /** Кількість ітерацій за замовчуванням (рекомендація OWASP для PBKDF2-HMAC-SHA256). */
    public static final int DEFAULT_ITERATIONS = 600_000;

    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;

    private final int iterations;
    private final SecureRandom random = new SecureRandom();

    public PasswordHasher() {
        this(DEFAULT_ITERATIONS);
    }

    /** @param iterations кількість ітерацій для нових хешів */
    public PasswordHasher(int iterations) {
        if (iterations <= 0) {
            throw new IllegalArgumentException("iterations <= 0");
        }
        this.iterations = iterations;
    }

    /** Обчислює хеш пароля з новою випадковою сіллю. */
    public PasswordHash hash(char[] password) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] key = derive(password, salt, iterations);
        Base64.Encoder b64 = Base64.getEncoder();
        return new PasswordHash(b64.encodeToString(key), b64.encodeToString(salt), iterations);
    }

    /** Перевіряє пароль за збереженим хешем. */
    public boolean verify(char[] password, PasswordHash stored) {
        Base64.Decoder b64 = Base64.getDecoder();
        byte[] expected = b64.decode(stored.hash());
        byte[] actual = derive(password, b64.decode(stored.salt()), stored.iterations());
        return MessageDigest.isEqual(expected, actual);
    }

    /** {@code true}, якщо хеш обчислено з меншою кількістю ітерацій, ніж потрібно зараз. */
    public boolean needsRehash(PasswordHash stored) {
        return stored.iterations() < iterations;
    }

    private static byte[] derive(char[] password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Алгоритм " + ALGORITHM + " недоступний", e);
        } finally {
            spec.clearPassword();
        }
    }
}
