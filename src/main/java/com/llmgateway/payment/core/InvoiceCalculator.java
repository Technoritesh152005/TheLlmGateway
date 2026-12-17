package com.llmgateway.payment.core;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class InvoiceCalculator {

    //stores the exchange rate
    record Charge(BigDecimal fxRate, String currency, long amountMinor){}

    private final PaymentProperties.Fx fx;
    InvoiceCalculator(PaymentProperties properties){
        this.fx = properties.fx();
    }

    Charge chargeasPerCurrency(long costMicros){
        BigDecimal dollars = BigDecimal.valueOf(costMicros).movePointLeft(6);
        long minor = dollars.multiply(fx.rate()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        return new Charge(fx.rate(), fx.currency(), minor);
    }
}
