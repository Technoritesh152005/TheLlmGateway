package com.llmgateway.admin.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;

/** Small JDBC mapping helpers. */
public final class Rows {

    private Rows() {}

    /**
     * Reads a {@code timestamptz} as an {@link Instant}. The PostgreSQL driver supports
     * {@code OffsetDateTime} natively but not {@code Instant}, so we convert explicitly.
     */
    public static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
