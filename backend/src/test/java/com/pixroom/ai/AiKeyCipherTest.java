package com.pixroom.ai;

import com.pixroom.common.config.AppProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiKeyCipherTest {

    private AppProperties properties(String secret) {
        return new AppProperties("http://127.0.0.1:5173", secret, secret, 7, "./data/uploads", 5 * 1024 * 1024);
    }

    @Test
    void encryptsAndDecryptsWithoutPlaintextLeak() {
        AiKeyCipher cipher = new AiKeyCipher(properties("unit-test-secret-0123456789abcdef"));
        String encrypted = cipher.encrypt("sk-secret-key-12345678");
        assertNotEquals("sk-secret-key-12345678", encrypted);
        assertFalse(encrypted.contains("sk-"));
        assertEquals("sk-secret-key-12345678", cipher.decrypt(encrypted));
    }

    @Test
    void producesDifferentCiphertextsForSameKey() {
        AiKeyCipher cipher = new AiKeyCipher(properties("unit-test-secret-0123456789abcdef"));
        assertNotEquals(cipher.encrypt("same"), cipher.encrypt("same"));
    }

    @Test
    void masksAllButLastFour() {
        assertEquals("****5678", AiKeyCipher.mask("sk-abcdefgh5678"));
        assertEquals("****", AiKeyCipher.mask("abc"));
        assertEquals("", AiKeyCipher.mask(""));
    }
}
