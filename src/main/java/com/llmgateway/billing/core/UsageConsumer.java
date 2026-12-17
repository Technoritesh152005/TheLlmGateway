package com.llmgateway.billing.core;

import com.llmgateway.billing.BillingProperties;
import com.llmgateway.metering.UsageEvent;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.css.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import java.time.Duration;
import java.util.*;

@Component
public class UsageConsumer implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(UsageConsumer.class);

    private final LedgerRepository ledger;
    private final TransactionTemplate transaction;
    private final BillingProperties.Consumer settings;
    private final Counter ingested;
    private final Counter duplicates;
    private final Counter corrupt;
    private final Thread worker;
    private volatile boolean running = true;
    private volatile KafkaConsumer<String,String>consumer;

    public UsageConsumer(LedgerRepository ledger, TransactionTemplate transaction, BillingProperties.Consumer settings, Counter ingested, Counter duplicates, Counter corrupt, Thread worker) {
        this.ledger = ledger;
        this.transaction = transaction;
        this.settings = settings;
        this.ingested = registry.counter("gateway.billing.ingested");
        this.duplicates = registry.counter("gateway.billing.duplicates");
        this.corrupt = registry.counter("gateway.billing.corrupt");
        this.worker = new Thread(this::runLoop, "billing-usage-consumer");
        this.worker.setDaemon(true);
        if (settings.enabled()) {
            this.worker.start();
        } else {
            log.warn("Billing consumer is disabled: usage is not written to the ledger.");
        }
    }

    private void runLoop(){
        while(running){
            try{
                consumeForever();
                //we get thsi exception when we closs the comp but the worker is inside poll or inside kafka taking elements. this disrupts the thread and it return this
            }catch(WakeupException e){
                return ;//shutting down
            } catch (RuntimeException e) {
                log.error("Billing consumer crashed, restarting in 5 s: {}", e.toString());
                closeQuietly();
                sleepQuietly(5_000);
            }
        }
        closeQuietly();
    }

    private void closeQuietly() {
        KafkaConsumer<String, String> current = consumer;
        consumer = null;
        if (current != null) {
            try {
                current.close(Duration.ofSeconds(5));
            } catch (RuntimeException ignored) {
                // closing a broken consumer may fail; nothing more to do
            }
        }
    }

    private void consumeForever(){
        //maks the consumer->based on each service which takes the topic
        consumer = newConsumer();
        //this lets state kafka that this consumer will consume item from this topic
        consumer.subscribe(List.of(settings.topic()));
        while(running){
            //it waits for some time if no record in topic. if have then returns
           ConsumerRecords<String,String> records =  consumer.poll(settings.pollTimeout());
           if(records.isEmpty()){
               continue;
           }
           List<UsageEvent> events = new ArrayList<>(records.count());
           Map<TopicPartition ,Long> firstOffsets = new HashMap<>();

           for(ConsumerRecord<String,String > record : records){
               //u need to store the offsets for those partition in topics
               firstOffsets.putIfAbsent(new TopicPartition(record.topic(), record.partition()), record.offset());
               try{
                   //decodes the payload from kafka in usageevent
                   events.add(UsageEvent.decode(record.value()));
               }catch(IllegalArgumentException e ){
                   // A poison message must not block everything behind it: count it, log it, move on.
                   corrupt.increment();
                   log.error("Skipping unreadable usage event at {}-{}@{}", record.topic(), record.partition(), record.offset());
               }
           }
           //u got the event right from kafka. now put those event in batch in transaction in db
           try{
            Integer rows = transaction.execute(status -> ledger.insertAll(events));\
               int fresh = rows == null? 0 : rows;
               ingested.increment(fresh);
               duplicates.increment(events.size() - fresh);
               //this tells kafka that data is stored in db so u can update the offset
               consumer.commitSync(); // only now: the batch is safely in the ledger
           }catch(RuntimeException e){
               if (e instanceof WakeupException) {
                   throw e;
               }
               log.warn("Writing {} events to the ledger failed, will retry: {}", events.size(), e.toString());
               firstOffsets.forEach(consumer::seek); // rewind: the same events are delivered again
               sleepQuietly(2_000);
           }
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private KafkaConsumer<String, String> newConsumer() {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, settings.bootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, settings.groupId());
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false"); // WE decide when an event counts as handled
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"); // a new group starts at the beginning
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, Integer.toString(settings.maxPollRecords()));
        return new KafkaConsumer<>(props);
    }

    @Override
    public void destroy() throws InterruptedException {
        running = false;
        KafkaConsumer<String, String> current = consumer;
        if (current != null) {
            current.wakeup(); // the only KafkaConsumer method that is safe to call from another thread
        }
        worker.join(8_000);
    }


}
