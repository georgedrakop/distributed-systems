package com.hua.mygov.govapp.core.correlation;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Το φίλτρο correlation ID: κρατά ένα ασφαλές εισερχόμενο ID, αλλιώς φτιάχνει νέο, και καθαρίζει το MDC.
 */
class CorrelationIdFilterTest {

    CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    void keepsIncomingId_inMdcAndResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin");
        request.addHeader(CorrelationId.HEADER, "abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> seen.set(MDC.get(CorrelationId.MDC_KEY)));

        assertThat(seen.get()).isEqualTo("abc-123");
        assertThat(response.getHeader(CorrelationId.HEADER)).isEqualTo("abc-123");
        assertThat(MDC.get(CorrelationId.MDC_KEY)).isNull();          // καθαρίστηκε μετά το αίτημα
    }

    @Test
    void createsNewId_whenMissing() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();

        filter.doFilter(new MockHttpServletRequest("GET", "/"), response,
                (req, res) -> seen.set(MDC.get(CorrelationId.MDC_KEY)));

        assertThat(seen.get()).isNotBlank();
        assertThat(response.getHeader(CorrelationId.HEADER)).isEqualTo(seen.get());
    }

    @Test
    void replacesUnsafeId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        request.addHeader(CorrelationId.HEADER, "bad\nINFO fake log line");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { });

        assertThat(response.getHeader(CorrelationId.HEADER))
                .doesNotContain("\n")
                .isNotEqualTo("bad\nINFO fake log line");
    }
}
