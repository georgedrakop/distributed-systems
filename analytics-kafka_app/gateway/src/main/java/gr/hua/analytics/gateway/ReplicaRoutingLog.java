package gr.hua.analytics.gateway;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR;

import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ReactiveLoadBalancerClientFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Καταγράφει τη διεύθυνση και τη θύρα του replica που επέλεξε το gateway για κάθε αίτημα analytics.
 */
@Component
public class ReplicaRoutingLog implements GlobalFilter, Ordered {

    private static final Logger LOG = LoggerFactory.getLogger(ReplicaRoutingLog.class);

    @Override
    public int getOrder() {
        // Το φίλτρο εκτελείται μετά την επιλογή replica, όταν είναι πλέον γνωστή η πραγματική θύρα.
        return ReactiveLoadBalancerClientFilter.LOAD_BALANCER_CLIENT_FILTER_ORDER + 1;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        URI destination = exchange.getAttribute(GATEWAY_REQUEST_URL_ATTR);
        if (destination != null && (path.equals("/events") || path.equals("/analytics.js"))) {
            LOG.info(
                    "route {} {} -> {}:{}",
                    exchange.getRequest().getMethod(),
                    path,
                    destination.getHost(),
                    destination.getPort());
        }
        return chain.filter(exchange);
    }
}
