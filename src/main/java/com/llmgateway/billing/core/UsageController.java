package com.llmgateway.billing.core;

import com.llmgateway.shared.BlockingJdbc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

//admin based controller for showing data for their company
//shows a tenamt id how much they used the cost and usage
@RestController
@RequestMapping("/admin/v1/tenants/{tenantId}/usage")
public class UsageController {
    private static final int MAX_DAYS = 90;

    private static final String Query =
            "SELECT CAST(occurred_at AT TIME ZONE 'UTC' AS date) AS day, provider, model, count(*) AS requests, "
                    + "sum(prompt_tokens) AS prompt_tokens, sum(completion_tokens) AS completion_tokens, "
                    + "sum(cost_micros) AS cost_micros "
                    + "FROM usage_ledger WHERE tenant_id = ? AND occurred_at >= ? "
                    + "GROUP BY 1, 2, 3 ORDER BY day DESC, cost_micros DESC";

    private final  JdbcTemplate jdbc;
    private final BlockingJdbc blocking;

    UsageController(BlockingJdbc blocking , JdbcTemplate jdbc){
        this.jdbc = jdbc;
        this.blocking = blocking;
    }

    //get the usage data of 7 days default. it returns mono means async and for that as jdbc return block we return or call blocking so that it makes it async and let the request thread handle pther event
    Mono<List<UsageSummaryRow>> usage (@PathVariable UUID tenantId, @RequestParam(defaultValue = "7") int days){
        int bounded = Math.min(Math.max(days,1),MAX_DAYS);
        //from now time it returns bpunded time back to get data from particular time
        Timestamp since = Timestamp.from(Instant.now().minus(bounded, ChronoUnit.DAYS));
        return blocking.call(
                ()->
                        jdbc.query(
                            Query,
                                (rs, n) -> {
                                    long cost = rs.getLong("cost_micros");
                                    return new UsageSummaryRow(
                                            rs.getObject("day", LocalDate.class),
                                            rs.getString("provider"),
                                            rs.getString("model"),
                                            rs.getLong("requests"),
                                            rs.getLong("prompt_tokens"),
                                            rs.getLong("completion_tokens"),
                                            cost,
                                            cost / 1_000_000.0);
                                },
                                tenantId,
                                since
                        )
        );
    }
}
