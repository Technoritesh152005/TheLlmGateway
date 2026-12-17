package com.llmgateway.billing.core;

import com.llmgateway.billing.PeriodUsage;
import com.llmgateway.billing.UsageReader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class JdbcUsageReader implements UsageReader {

    private final JdbcTemplate jdbc;
    JdbcUsageReader(JdbcTemplate jdbc){
        this.jdbc = jdbc;
    }


    //this returns a list of tenantId from a particular date
    @Override
    public List<UUID> tenantsWithUsageSince(Instant since) {
       return jdbc.query(
               "SELECT DISTINCT tenant_id FROM usage_ledger WHERE ingested_at >= ?",
               (rs, n) -> rs.getObject("tenant_id", UUID.class),
               Timestamp.from(since));

    }

    //returns a usage of a period duration of a tenant
    @Override
    public PeriodUsage usage(UUID tenantId, Instant from, Instant to) {
        return jdbc.queryForObject(
                "SELECT count(*) AS requests, COALESCE(sum(prompt_tokens + completion_tokens), 0) AS tokens, "
                        + "COALESCE(sum(cost_micros), 0) AS cost FROM usage_ledger "
                        + "WHERE tenant_id = ? AND ingested_at >= ? AND ingested_at < ?",
                (rs, n) -> new PeriodUsage(tenantId, from, to, rs.getLong("requests"), rs.getLong("tokens"), rs.getLong("cost")),
                tenantId,
                Timestamp.from(from),
                Timestamp.from(to));
    }
    }


}
