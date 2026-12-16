package com.llmgateway.metering.core;



import com.llmgateway.metering.MeteringProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;


//it tkaes those evenets from database which r not published to kafka for billing service and analaytics
@Component
final class OutboxRelay implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final long CLEANUP_EVERY_MILLIS = 10 * 60 * 1000L;

    //spring throws or remove this objects and by that time it closes running status and
    //also worker interrupt close the producer instance
    @Override
    public void destroy() throws InterruptedException {
        running = false;
        worker.interrupt();
        worker.join(5_000);
        if (producer != null) {
            producer.close(java.time.Duration.ofSeconds(5));
        }
    }

    //row is a record for storing database record
    private record Row(long id, UUID tenantId, String payload) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final MeteringProperties.Relay settings;
    private final Counter published;
    private final Counter failures;
    //a seperate thread working in background which takes non published usage event from db
    private final Thread worker;
    private volatile boolean running = true;
    //send the kafka data in string and string where key is tenantid
    private KafkaProducer<String, String> producer; // created on first use, only touched by the worker
    private long lastCleanup = System.currentTimeMillis();

    OutboxRelay(JdbcTemplate jdbc, TransactionTemplate transaction, MeteringProperties properties, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.settings = properties.relay();
        this.published = registry.counter("gateway.usage.relay.published");
        this.failures = registry.counter("gateway.usage.relay.failures");
        this.worker = new Thread(this::runLoop, "usage-outbox-relay");
        this.worker.setDaemon(true);
        if (settings.enabled()) {
            this.worker.start();
        } else {
            log.warn("Usage relay is disabled: usage events stay in the outbox table.");
        }
    }

    //when thread created it runs this loop
    private void runLoop(){
    while(running){
        try{
            //execute the some instruction in transaction
            //if any one transaction fails revert all the changes and try again
            boolean returned = transaction.execute(status-> publishBatch() );
            //id data didnt get et thread sleep for some while
            if(!Boolean.TRUE.equals(returned)){
                Thread.sleep(settings.pollInterval().toMillis());
            }
            cleanUpOldRows();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (RuntimeException e) {
            failures.increment();
            log.warn("Publishing usage events failed, will retry (rows stay in the outbox): {}", e.toString());
            sleepQuietly(2_000);
        }
    }
    }

    /** Published rows are only kept for the retention period (for debugging), then removed. */
    private void cleanUpOldRows() {
        long now = System.currentTimeMillis();
        if (now - lastCleanup < CLEANUP_EVERY_MILLIS) {
            return;
        }
        lastCleanup = now;
        int removed =
                jdbc.update(
                        "DELETE FROM usage_outbox WHERE published_at IS NOT NULL AND published_at < ?",
                        Timestamp.from(Instant.now().minus(settings.retention())));
        if (removed > 0) {
            log.info("Removed {} published outbox rows", removed);
        }
    }

    //this make query in psotgres and if found data then return data and also sends batch of events to kafka and if all success updates it in table
    private boolean publishBatch(){
        List<Row> rows =
                jdbc.query(
                        "SELECT id, tenant_id, payload FROM usage_outbox WHERE published_at IS NULL "
                                + "ORDER BY id LIMIT ? FOR UPDATE SKIP LOCKED",
                        (rs, n) -> new Row(rs.getLong("id"), rs.getObject("tenant_id", UUID.class), rs.getString("payload")),
                        settings.batchSize());
        if(rows.isEmpty()){
            return false;
        }

        //if u have producer instance use it else make one
        KafkaProducer<String,String> kafka = producer();
        // kafka returns acknowledgement for every evet send
        List< Future< RecordMetadata>> acks = new ArrayList<>(rows.size());
        for(Row row : rows){
            //for each event taken from db publish and get their acks and add it in ack
            acks.add(kafka.send(new ProducerRecord<>(settings.topic(), row.tenantId().toString(), row.payload())));
        }
        kafka.flush();
        try{
            for (Future<RecordMetadata> ack : acks) {
                ack.get(15, TimeUnit.SECONDS); // wait until Kafka has really stored it
            }
        }catch(Exception e ){
        throw new IllegalStateException("Kafka did not confirm the batch",e);
        }

        Long[]ids = rows.stream().map(Row::id).toArray(Long[]::new);
        jdbc.update(
                "UPDATE usage_outbox SET published_at = now() WHERE id = ANY (?)",
                ps -> ps.setArray(1, ps.getConnection().createArrayOf("bigint", ids)));
        published.increment(rows.size());
        return true;
    }

    //this makes kafka producer which sends data in form of key value pair
    private KafkaProducer<String,String> producer(){
        if(producer == null){
            //make producer by passing the properties or configurstion
            Properties props = new Properties();
            props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, settings.bootstrapServers());
            props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
            props.put(ProducerConfig.ACKS_CONFIG, "all"); // wait for all in-sync replicas: no silent loss
            props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true"); // no duplicates from producer retries
            props.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, "lz4");
            props.put(ProducerConfig.LINGER_MS_CONFIG, "20"); // group messages into bigger network batches
            props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, "5000"); // Kafka unreachable: fail fast, retry later
            props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, "10000");
            props.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, "20000");
            producer = new KafkaProducer<>(props);
        }
        return producer;
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

}
