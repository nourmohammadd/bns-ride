package com.bns.bnsride.commute;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

// Only public meeting points leave the server. Configure a local OSRM driving instance for road ETAs.
@Service
public class Roads {
    public static final String CAMPUS = "Birzeit campus";
    record Point(double lat, double lon) {}
    static final Map<String,Point> STOPS = Map.of(
        CAMPUS,new Point(31.9582,35.1809), "Birzeit town", new Point(31.9697,35.1941),
        "Surda",new Point(31.9376,35.2033), "Abu Qash",new Point(31.9464,35.1841),
        "Ramallah centre",new Point(31.9038,35.2034), "Al-Bireh centre",new Point(31.9050,35.2155));
    record Leg(double km,int minutes) {}
    record Response(List<Route> routes) {}
    record Route(double distance,double duration) {}
    private final String url;
    private final RestClient client;
    private final Map<String,Leg> cache = new ConcurrentHashMap<>();
    public Roads(@Value("${commute.routing-url:}") String url) {
        this.url = url;
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        client = RestClient.builder().requestFactory(factory).build();
    }
    boolean estimated() { return url.isBlank(); }
    Leg leg(String from,String to) {
        if (from.equals(to)) return new Leg(0,0);
        return cache.computeIfAbsent(from+"|"+to, key -> {
            Point a=STOPS.get(from), b=STOPS.get(to);
            if (estimated()) {
                double km = Math.hypot((a.lat-b.lat)*111.2,(a.lon-b.lon)*94.4)*1.35;
                return new Leg(km, (int)Math.ceil(km*2.4));
            }
            String coords=a.lon+","+a.lat+";"+b.lon+","+b.lat;
            var response=client.get().uri(url+"/route/v1/driving/"+coords+"?overview=false").retrieve().body(Response.class);
            if (response==null || response.routes()==null || response.routes().isEmpty())
                throw new IllegalStateException("Road routing unavailable");
            var r=response.routes().get(0);
            return new Leg(r.distance()/1000,(int)Math.ceil(r.duration()/60));
        });
    }
}
