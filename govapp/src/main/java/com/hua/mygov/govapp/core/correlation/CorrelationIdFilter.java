package com.hua.mygov.govapp.core.correlation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Δίνει correlation ID σε κάθε αίτημα HTTP: κρατά το {@code X-Correlation-Id} αν το έστειλε ο client
 * (ή το gateway) και είναι ασφαλές, αλλιώς φτιάχνει νέο. Το βάζει στο MDC για όλη τη διάρκεια του αιτήματος
 * και το επιστρέφει στην απάντηση, ώστε να βρίσκεται και από τον browser.
 * Τρέχει πρώτο, πριν από το Spring Security, ώστε να υπάρχει και στα logs του login.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = CorrelationId.acceptOrNew(request.getHeader(CorrelationId.HEADER));
        MDC.put(CorrelationId.MDC_KEY, id);
        response.setHeader(CorrelationId.HEADER, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(CorrelationId.MDC_KEY);   // το thread θα εξυπηρετήσει άλλο αίτημα
        }
    }
}
