package com.llmgateway.billing.core;

import com.llmgateway.billing.BillingProperties;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Component
public class PriceTable {

    private final List<BillingProperties.Price> prices;
    private final int version;

    PriceTable(BillingProperties props ){
        //longest prefix first
        this.prices
                = props.prices().stream()
                .sorted(Comparator.comparingInt((BillingProperties.Price p)->p.modelPrefix().length()).reversed()).toList();

        this.version = props.priceVersion();
    }

    //returns the cost of input and op tokens total
    public long costMicros(String model, long promptTokens, long completionTokens){
        String modelName = model == null? "": model.toLowerCase(Locale.ROOT);
        for(BillingProperties.Price price : prices){
            if(modelName.startsWith(price.modelPrefix().toLowerCase(Locale.ROOT))){
                return Math.round(promptTokens*price.inputPerMillion() + completionTokens*price.outputPerMillion());
            }
        }
        return 0;
    }
    public int version() {
        return version;
    }
}
