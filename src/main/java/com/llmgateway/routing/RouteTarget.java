package com.llmgateway.routing;

public record RouteTarget (
        String providerId, String model, double costperMillionTokens
){
    //it parse the provider route
    static RouteTarget parse(String target, double cost){
    int slash = target.indexOf('/');
    if(slash <=0 || slash == target.length()-1){
        throw new IllegalArgumentException("Route target must look live provider/model : " + target);

    }
    return new RouteTarget(target.substring(0,slash), target.substring(slash+1),cost);
    }
}
