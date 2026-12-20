package gr.hua.analytics.gateway;

import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;

/**
 * Ορίζει ποιες δημόσιες διαδρομές οδηγούν στο analytics API και ποιες στο govapp.
 * Και για τα δύο δίνει στον load balancer το όνομα της υπηρεσίας στο Eureka,
 * ώστε να επιλέξει ένα από τα διαθέσιμα instances.
 */
@Configuration
public class PublicRoutes {

    @Bean
    RouteLocator publicRouteLocator(RouteLocatorBuilder builder) {
        return builder.routes()
                .route("script", route -> route.path("/analytics.js")
                        .and()
                        .method(HttpMethod.GET)
                        .uri("lb://analytics-api"))
                .route("events", route -> route.path("/events")
                        .and()
                        .method(HttpMethod.POST)
                        .uri("lb://analytics-api"))
                // Ελέγχεται τελευταία: ό,τι δεν ταίριαξε στις παραπάνω διαδρομές πηγαίνει σε ένα govapp.
                .route("govapp", route -> route.order(Ordered.LOWEST_PRECEDENCE)
                        .path("/**")
                        .uri("lb://govapp"))
                .build();
    }
}