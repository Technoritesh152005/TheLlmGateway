package com.llmgateway.payment.core;

import com.llmgateway.payment.Invoice;
import com.llmgateway.payment.InvoiceStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

//talks with ledger table and put ledger and get
@Repository
class InvoiceRepository {

    private static final String COLUMNS =
            "id, tenant_id, period_start, period_end, requests, total_tokens, usage_cost_micros, fx_rate, "
                    + "currency, amount_minor, status, issued_at, due_at, paid_at";

    private static final RowMapper<Invoice> MAPPER =
            (rs, n) ->
                    new Invoice(
                            rs.getObject("id", UUID.class),
                            rs.getObject("tenant_id", UUID.class),
                            instant(rs, "period_start"),
                            instant(rs, "period_end"),
                            rs.getLong("requests"),
                            rs.getLong("total_tokens"),
                            rs.getLong("usage_cost_micros"),
                            rs.getBigDecimal("fx_rate"),
                            rs.getString("currency"),
                            rs.getLong("amount_minor"),
                            InvoiceStatus.valueOf(rs.getString("status")),
                            instant(rs, "issued_at"),
                            instant(rs, "due_at"),
                            instant(rs, "paid_at"));

    private final JdbcTemplate jdbc;

    InvoiceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Takes a lock for this tenant until the transaction ends. Without it two instances could issue
     * invoices with different windows that OVERLAP and bill the same usage twice.
     */
    void lockTenant(UUID tenantId) {
        jdbc.query(
                "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                (RowCallbackHandler) rs -> {},
                tenantId.toString());
    }

    /** End of the tenant's latest invoice window: where the next window starts. */
    Optional<Instant> lastPeriodEnd(UUID tenantId) {
        Timestamp end = jdbc.queryForObject("SELECT max(period_end) FROM invoices WHERE tenant_id = ?", Timestamp.class, tenantId);
        return Optional.ofNullable(end).map(Timestamp::toInstant);
    }

    /** Empty if an invoice for exactly this window already exists (nothing is created twice). */
    Optional<Invoice> insertIfAbsent(Invoice invoice) {
        List<Invoice> created =
                jdbc.query(
                        "INSERT INTO invoices (tenant_id, period_start, period_end, requests, total_tokens, usage_cost_micros, "
                                + "fx_rate, currency, amount_minor, status, issued_at, due_at) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', ?, ?) "
                                + "ON CONFLICT ON CONSTRAINT invoices_window_unique DO NOTHING RETURNING "
                                + COLUMNS,
                        MAPPER,
                        invoice.tenantId(),
                        Timestamp.from(invoice.periodStart()),
                        Timestamp.from(invoice.periodEnd()),
                        invoice.requests(),
                        invoice.totalTokens(),
                        invoice.usageCostMicros(),
                        invoice.fxRate(),
                        invoice.currency(),
                        invoice.amountMinor(),
                        Timestamp.from(invoice.issuedAt()),
                        Timestamp.from(invoice.dueAt()));
        return created.stream().findFirst();
    }

    Optional<Invoice> findById(UUID id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM invoices WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    List<Invoice> findByTenant(UUID tenantId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM invoices WHERE tenant_id = ? ORDER BY period_end DESC LIMIT 200", MAPPER, tenantId);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
