package com.warehouse.common.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class DatabaseConstraintUtilsTest {
    @Test
    void recognizesMysqlDuplicateForMatchingConstraintNameCaseInsensitively() {
        var exception = new DataIntegrityViolationException(
                "duplicate",
                new SQLException("Duplicate entry for key 'users.EMAIL'", "23000", 1062));

        assertTrue(DatabaseConstraintUtils.isUniqueConstraintViolation(exception, "email"));
    }

    @Test
    void recognizesPostgresUniqueViolationForMatchingConstraintName() {
        var exception = new DataIntegrityViolationException(
                "duplicate",
                new SQLException("duplicate key violates users_email_key", "23505", 0));

        assertTrue(DatabaseConstraintUtils.isUniqueConstraintViolation(exception, "email"));
    }

    @Test
    void rejectsOtherConstraintsAndNonUniqueSqlErrors() {
        var wrongConstraint = new DataIntegrityViolationException(
                "duplicate",
                new SQLException("Duplicate entry for key 'users.phone'", "23000", 1062));
        var nonUniqueError = new DataIntegrityViolationException(
                "constraint",
                new SQLException("email unavailable", "23000", 1452));
        var missingMessage = new DataIntegrityViolationException(
                "constraint",
                new SQLException(null, "23505", 0));

        assertFalse(DatabaseConstraintUtils.isUniqueConstraintViolation(wrongConstraint, "email"));
        assertFalse(DatabaseConstraintUtils.isUniqueConstraintViolation(nonUniqueError, "email"));
        assertFalse(DatabaseConstraintUtils.isUniqueConstraintViolation(missingMessage, "email"));
    }

    @Test
    void recognizesHibernateConstraintNameAndRejectsAnotherConstraint() {
        var matching = new DataIntegrityViolationException(
                "duplicate",
                new org.hibernate.exception.ConstraintViolationException("duplicate", null, "USERS_EMAIL_KEY"));
        var unrelated = new DataIntegrityViolationException(
                "duplicate",
                new org.hibernate.exception.ConstraintViolationException("duplicate", null, "USERS_PHONE_KEY"));

        assertTrue(DatabaseConstraintUtils.isUniqueConstraintViolation(matching, "email"));
        assertFalse(DatabaseConstraintUtils.isUniqueConstraintViolation(unrelated, "email"));
    }
}
