package com.llmgateway.metering.core;

import com.llmgateway.metering.MeteringProperties;
import com.llmgateway.metering.UsageEvent;
import com.llmgateway.metering.UsageRecorder;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Writes usage events to the Postgres OUTBOX table, off the request path.
 *
 * <p>record() only puts the event in a bounded in-memory queue (microseconds); a background thread
 * writes events to Postgres in BATCHES. Batching turns thousands of tiny inserts into a few big
 * ones, so the database is never the bottleneck of the gateway.
 *
 * <p>Honest trade-off: events still in the queue when the process is killed (at most ~100 ms of
 * traffic) are lost. A stricter design would write the row inside the request, at a latency cost.
 * Overload: a full queue drops new events and counts them (gateway.usage.outbox.dropped) instead
 * of slowing requests down.
 */

//the job is to take an event and save it in postgres table . it adds in batch and maintaisna queue of events of a particular size
@Component
final class OutboxWriter implements UsageRecorder, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(OutboxWriter.class);

    // ON CONFLICT DO NOTHING: writing the same event twice is harmless (idempotent).
    private static final String INSERT =
            "INSERT INTO usage_outbox (event_id, tenant_id, payload) VALUES (?, ?, ?) "
                    + "ON CONFLICT (event_id) DO NOTHING";

    private final BlockingQueue<UsageEvent> queue;
    private final JdbcTemplate jdbc;
    private final MeteringProperties properties;
    private final Counter written;
    private final Counter dropped;
    private final Thread worker;
    private volatile boolean running = true;

    OutboxWriter(JdbcTemplate jdbc, MeteringProperties properties, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.queue = new ArrayBlockingQueue<>(properties.queueCapacity());
        this.written = registry.counter("gateway.usage.outbox.written");
        this.dropped = registry.counter("gateway.usage.outbox.dropped");
        registry.gauge("gateway.usage.outbox.queue", queue, BlockingQueue::size);
        this.worker = new Thread(this::runLoop, "usage-outbox-writer");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    @Override
    public void record(UsageEvent event) {
        if (!queue.offer(event)) {
            dropped.increment();
            log.error("Usage queue is full, dropping event {}", event.eventId());
        }
    }

    private void runLoop() {
        List<UsageEvent> batch = new ArrayList<>(properties.batchSize());
        while (running || !queue.isEmpty()) {
            try {
                UsageEvent first = queue.poll(properties.flushInterval().toMillis(), TimeUnit.MILLISECONDS);
                if (first == null) {
                    continue;
                }
                batch.add(first);
                queue.drainTo(batch, properties.batchSize() - 1);
                writeWithRetry(batch);
                batch.clear();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** If Postgres is down keep trying (the queue absorbs the wait); give up only when shutting down. */
    private void writeWithRetry(List<UsageEvent> batch) throws InterruptedException {
        for (int attempt = 1; ; attempt++) {
            try {
                List<Object[]> rows = new ArrayList<>(batch.size());
                for (UsageEvent event : batch) {
                    rows.add(new Object[] {event.eventId(), event.tenantId(), event.encode()});
                }
                jdbc.batchUpdate(INSERT, rows);
                written.increment(batch.size());
                return;
            } catch (RuntimeException e) {
                log.warn("Writing {} usage events failed (attempt {}): {}", batch.size(), attempt, e.toString());
                if (!running && attempt >= 3) {
                    dropped.increment(batch.size());
                    return;
                }
                Thread.sleep(Math.min(5_000, 200L * attempt));
            }
        }
    }

    /** On shutdown: stop accepting, let the worker write what is queued. */
    @Override
    public void destroy() throws InterruptedException {
        running = false;
        worker.join(5_000);
    }
}
