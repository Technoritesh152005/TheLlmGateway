package com.llmgateway.provider;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class ProviderRegistry {

    //it injects adapter like gemeini,groq,cgpt
    private final List<ProviderAdapter> adapters;

    ProviderRegistry(List<ProviderAdapter> adapters){
        this.adapters = List.copyOf(adapters);
    }

    //this checks whether the model is present and return adapter based on model request
    public ProviderAdapter forModel(String model){
        for(ProviderAdapter adapter: adapters){
            if(adapter.supportsModel(model)){
                return adapter;
            }
        }
        throws ProviderException.modelNotFound(model);
    }

    //find adapter through provider
    public Optional<ProviderAdapter> byId(String provider){
        return adapters.stream().filter(adapter ->adapter.providerId().equals(provider)).finf;
    }
}
