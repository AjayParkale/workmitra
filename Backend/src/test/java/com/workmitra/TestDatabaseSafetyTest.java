package com.workmitra;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class TestDatabaseSafetyTest {
    @Test
    void rejectsPermanentDatabaseBeforeConnecting() {
        assertThrows(IllegalStateException.class,
                () -> TestDatabase.validateUrl("jdbc:postgresql://localhost:5432/workmitra_db"));
        assertThrows(IllegalStateException.class,
                () -> TestDatabase.validateUrl("jdbc:postgresql://localhost:5432/workmitra%5Fdb"));
        assertThrows(IllegalStateException.class,
                () -> TestDatabase.validateUrl("jdbc:postgresql://localhost:5432/postgres"));
        assertDoesNotThrow(() -> TestDatabase.validateUrl("jdbc:postgresql://localhost:5432/workmitra_test"));
    }
}
