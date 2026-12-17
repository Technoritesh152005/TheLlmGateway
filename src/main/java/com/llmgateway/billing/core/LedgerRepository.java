package com.llmgateway.billing.core;

import com.llmgateway.metering.UsageEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

@Repository
public class LedgerRepository {

    //inserts the usage event data in billing table
    private static final String INSERT =
            "INSERT INTO usage_ledger (event_id, tenant_id, key_id, provider, model, prompt_tokens, completion_tokens, "
                    + "estimated, outcome, streaming, ttft_ms, latency_ms, attempts, cost_micros, price_version, occurred_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (event_id) DO NOTHING";

    private final JdbcTemplate jdbc;
    private final PriceTable prices;

    LedgerRepository(JdbcTemplate jdbc , PriceTable prices){
        this.jdbc = jdbc;
        this.prices = prices;
    }

    //inserting events in db
    //returns the number of rows added
    int insertAll(List<UsageEvent> events) {
        List<Object[]> rows = new ArrayList<>(events.size());
        for (UsageEvent e : events) {
            long cost = prices.costMicros(e.model(), e.promptTokens(), e.completionTokens());
            rows.add(new Object[] {e.eventId(), e.tenantId(), e.keyId(), e.provider(), e.model(), e.promptTokens(),
                    e.completionTokens(), e.estimated(), e.outcome().name(), e.streaming(), e.ttftMillis(), e.latencyMillis(),
                    e.attempts(), cost, prices.version(), Timestamp.from(e.occurredAt())});
        }
        int inserted = 0;
        for (int result : jdbc.batchUpdate(INSERT, rows)) {
            inserted += result == java.sql.Statement.SUCCESS_NO_INFO ? 1 : result;
        }
        return inserted;
    }
}
