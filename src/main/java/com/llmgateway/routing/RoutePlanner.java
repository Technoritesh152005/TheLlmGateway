package com.llmgateway.routing;

import com.llmgateway.provider.ProviderAdapter;
import com.llmgateway.provider.ProviderException;
import com.llmgateway.provider.ProviderRegistry;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

//here we just take model and return list of ordered list of providers we need to send
@Component
public class RoutePlanner {

    private final RoutingProperties properties;
    private final ProviderRegistry providers;
    private final ProviderGuard guard;
    private final LatencyTracker latency;
    //model name -> target and cost
    private final Map<String, List<RouteTarget>> targetByRoutes = new HashMap<>();
    private final Map<String , RoutingProperties.Strategy> strategyByRoutes = new HashMap<>();

    private final Map<String, AtomicLong> rotation = new ConcurrentHashMap<>();

    RoutePlanner(
            RoutingProperties properties, ProviderRegistry providers, ProviderGuard guard, LatencyTracker latency) {
        this.properties = properties;
        this.providers = providers;
        this.guard = guard;
        this.latency = latency;
        // Check the configuration at STARTUP: a typo in a provider name must not wait for a request.
        properties.routes().forEach((name, route) -> {
            List<RouteTarget> targets =
                    route.targets().stream().map(t -> RouteTarget.parse(t.target(), t.costPerMillionTokens())).toList();
            for (RouteTarget target : targets) {
                if (providers.byId(target.providerId()).isEmpty()) {
                    throw new IllegalStateException(
                            "Route '" + name + "' uses unknown provider '" + target.providerId() + "'");
                }
            }
            targetByRoutes.put(name.toLowerCase(Locale.ROOT), targets);
            strategyByRoutes.put(name.toLowerCase(Locale.ROOT), route.strategy());
        });
    }

//this gets a model and a allowfallback boolean value
    List<RouteTarget> plan(String model, boolean allowfallback){
        String key = model.toLowerCase(Locale.ROOT);
        List<RouteTarget> targets = targetByRoutes.get(key);
        //if that model dont have any target,cost permillion tokens srry bro
        //if not configured in map get their adapter anfd set it1
        if(targets == null){
            ProviderAdapter adapter = providers.forModel(model);
            return List.of(new RouteTarget(adapter.providerId(), model , 0));
        }

        List<RouteTarget> ordered = order(key,strategyByRoutes.get(key) , targets);
        //now u got the ordered list
        if(!allowfallback){
            return List.of(ordered.get(0));
        }
        //check whether the each provider list is healthy from circyuit breaker
        List<RouteTarget> healthy = ordered.stream().filter(t -> guard.isOpen(t.providerId())).toList();
        if(healthy.isEmpty()){
            throw ProviderException.unavailable("gateway", "no provider is currently available babe, need to wait as all r broke like me");
        }
        int limit = properties.maxAttempts();;
        //u only return max attempts model cause it can add latency
        return healthy.size()> limit ? healthy.subList(0,limit): healthy;


    }

    private List<RouteTarget> order(String routeKey , RoutingProperties.Strategy strategy,List<RouteTarget> targets){
        List<RouteTarget> list = new ArrayList<>(targets);
        switch (strategy){
            case PRIORITY -> {

            }case ROUND_ROBIN -> {
                long turn = rotation.computeIfAbsent(routeKey, k -> new AtomicLong()).getAndIncrement();
                java.util.Collections.rotate(list, -(int) Math.floorMod(turn, (long) list.size()));
            }
            case LOWEST_LATENCY -> list.sort(Comparator.comparingDouble(t -> latency.average(t.providerId()).orElse(0)));
            case LOWEST_COST ->  list.sort(Comparator.comparingDouble(RouteTarget::costperMillionTokens));
        }
    return list;
    }

    //return the order

}
