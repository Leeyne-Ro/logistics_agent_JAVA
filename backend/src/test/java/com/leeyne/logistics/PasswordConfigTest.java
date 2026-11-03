package com.leeyne.logistics;

import com.leeyne.logistics.config.PasswordConfig;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

public class PasswordConfigTest {

    @Test
    void shouldEncodeAndMatchPassword() {
        PasswordEncoder encoder = new PasswordConfig().passwordEncoder();

        String rawPassword = "123456";

        String firstHash = encoder.encode(rawPassword);
        String secondHash = encoder.encode(rawPassword);

        assertNotEquals(rawPassword, firstHash);
        assertNotEquals(rawPassword, secondHash);

        assertTrue(encoder.matches(rawPassword, firstHash));
        assertTrue(encoder.matches(rawPassword, secondHash));
        assertFalse(encoder.matches("wrong-password", firstHash));


    }
}
