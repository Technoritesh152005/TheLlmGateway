package com.llmgateway.payment.core;

import com.llmgateway.billing.UsageReader;
import com.llmgateway.billing.core.LedgerRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

//creates the invoice
public class InvoiceService {

    private static final Logger log = LoggerFactory.getLogger(InvoiceService.class);

    private final UsageReader usage;
    private final InvoiceCalculator calculator;

    public InvoiceService(UsageReader usage, InvoiceCalculator calculator, InvoiceRepository repository, PaymentProperties properties, TransactionTemplate transactionTemplate, Clock clock, MeterRegistry registry) {
        this.usage = usage;
        this.calculator = calculator;
        this.repository = repository;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.registry = registry;
    }

    private  final InvoiceRepository repository;
    private final PaymentProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final MeterRegistry registry;

}
