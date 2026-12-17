package com.hua.mygov.govapp.integration.adapters;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.hua.mygov.govapp.config.RestApiClientConfig;
import com.hua.mygov.govapp.integration.adapters.mitos.MitosAdapter;
import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import com.hua.mygov.govapp.integration.exception.RemoteNotFoundException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.mapper.MitosProcedureMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serviceUnavailable;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Επέκταση Α3: cache των απαντήσεων του MITOS (εξωτερικό GET) στον {@link MitosAdapter}.
 * <ul>
 *   <li><b>Key</b>: ο κωδικός διαδικασίας. <b>Scope</b>: μία cache ανά instance της εφαρμογής (στη μνήμη).
 *       <b>TTL</b>: {@code app.mitos.cache-ttl} (24 h στην εφαρμογή, 10 min εδώ).</li>
 *   <li><b>Μετρήσιμο hit</b>: ο WireMock μετρά τα πραγματικά HTTP αιτήματα· ο adapter μετρά hits και κλήσεις.</li>
 *   <li><b>Λήξη και invalidation</b>: μετά το TTL ή με {@code evictAll()} γίνεται νέα κλήση.</li>
 *   <li><b>Κίνδυνος stale data</b>: αν το MITOS αλλάξει μέσα στο TTL, η εφαρμογή δείχνει την παλιά τιμή μέχρι τη λήξη.</li>
 *   <li>Σφάλματα (404, μη διαθέσιμο) ΔΕΝ μπαίνουν στην cache.</li>
 * </ul>
 * Το ρολόι προχωρά μέσα στο test, άρα η λήξη ελέγχεται χωρίς πραγματική αναμονή. Δεν χρειάζεται Docker.
 */
class MitosCacheTest {

    static final Duration TTL = Duration.ofMinutes(10);
    static final String CODE = "123456";
    static final String PATH = "/v1/services/" + CODE;

    @RegisterExtension
    static WireMockExtension wm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    MutableClock clock;
    MitosAdapter mitos;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-14T10:00:00Z"));
        mitos = new MitosAdapter(
                RestApiClientConfig.withTimeouts(Duration.ofSeconds(2), Duration.ofSeconds(1)),
                wm.baseUrl(), "", "X-API-Key", TTL, clock, new MitosProcedureMapper());
    }

    @Test
    void secondRead_withinTtl_isCacheHit_withoutSecondHttpCall() {
        wm.stubFor(get(urlEqualTo(PATH)).willReturn(okJson(body("Πιστοποιητικό"))));

        ProcedureDTO first = mitos.ProcedureRequirments(CODE);
        clock.advance(Duration.ofMinutes(5));
        ProcedureDTO second = mitos.ProcedureRequirments(CODE);

        assertThat(second).isEqualTo(first);
        wm.verify(1, getRequestedFor(urlEqualTo(PATH)));     // πριν: 1 κλήση, μετά: πάλι 1 (όχι 2)
        assertThat(mitos.getRemoteCalls()).isEqualTo(1);
        assertThat(mitos.getCacheHits()).isEqualTo(1);
    }

    @Test
    void afterTtl_entryExpires_andRemoteIsCalledAgain() {
        wm.stubFor(get(urlEqualTo(PATH)).willReturn(okJson(body("Πιστοποιητικό"))));

        mitos.ProcedureRequirments(CODE);
        clock.advance(TTL.minusSeconds(1));                   // λίγο πριν τη λήξη: ακόμα από την cache
        mitos.ProcedureRequirments(CODE);
        wm.verify(1, getRequestedFor(urlEqualTo(PATH)));

        clock.advance(Duration.ofSeconds(2));                 // μετά τη λήξη: νέα κλήση
        mitos.ProcedureRequirments(CODE);
        wm.verify(2, getRequestedFor(urlEqualTo(PATH)));
        assertThat(mitos.getCacheHits()).isEqualTo(1);
    }

    @Test
    void staleData_withinTtl_untilExpiry_documentedRisk() {
        wm.stubFor(get(urlEqualTo(PATH)).willReturn(okJson(body("Παλιός τίτλος"))));
        assertThat(mitos.ProcedureRequirments(CODE).titleEl()).isEqualTo("Παλιός τίτλος");

        wm.stubFor(get(urlEqualTo(PATH)).willReturn(okJson(body("Νέος τίτλος"))));   // το MITOS άλλαξε
        clock.advance(Duration.ofMinutes(1));
        assertThat(mitos.ProcedureRequirments(CODE).titleEl())
                .as("μέσα στο TTL η εφαρμογή βλέπει την παλιά τιμή (stale)")
                .isEqualTo("Παλιός τίτλος");

        clock.advance(TTL);
        assertThat(mitos.ProcedureRequirments(CODE).titleEl()).isEqualTo("Νέος τίτλος");
    }

    @Test
    void evictAll_invalidatesCache() {
        wm.stubFor(get(urlEqualTo(PATH)).willReturn(okJson(body("Πιστοποιητικό"))));

        mitos.ProcedureRequirments(CODE);
        mitos.evictAll();                                     // π.χ. όταν ο Admin ξαναεισάγει από το MITOS
        mitos.ProcedureRequirments(CODE);

        wm.verify(2, getRequestedFor(urlEqualTo(PATH)));
        assertThat(mitos.getCacheHits()).isZero();
    }

    @Test
    void cacheKey_isTheProcedureCode() {
        wm.stubFor(get(urlEqualTo(PATH)).willReturn(okJson(body("Πρώτη"))));
        wm.stubFor(get(urlEqualTo("/v1/services/654321")).willReturn(okJson(body("Δεύτερη", "654321"))));

        assertThat(mitos.ProcedureRequirments(CODE).titleEl()).isEqualTo("Πρώτη");
        assertThat(mitos.ProcedureRequirments("654321").titleEl()).isEqualTo("Δεύτερη");
        assertThat(mitos.ProcedureRequirments(CODE).titleEl()).isEqualTo("Πρώτη");

        assertThat(mitos.getRemoteCalls()).isEqualTo(2);
        assertThat(mitos.getCacheHits()).isEqualTo(1);
    }

    @Test
    void failures_areNotCached() {
        wm.stubFor(get(urlEqualTo(PATH)).willReturn(aResponse().withStatus(404)));
        assertThatThrownBy(() -> mitos.ProcedureRequirments(CODE)).isInstanceOf(RemoteNotFoundException.class);

        wm.stubFor(get(urlEqualTo(PATH)).willReturn(serviceUnavailable()));
        assertThatThrownBy(() -> mitos.ProcedureRequirments(CODE)).isInstanceOf(RemoteUnavailableException.class);

        wm.stubFor(get(urlEqualTo(PATH)).willReturn(okJson(body("Πιστοποιητικό"))));
        assertThat(mitos.ProcedureRequirments(CODE).titleEl()).isEqualTo("Πιστοποιητικό");

        wm.verify(1 + 3 + 1, getRequestedFor(urlEqualTo(PATH)));   // 404 χωρίς retry, 503 με 3 προσπάθειες, μετά OK
        assertThat(mitos.getCacheHits()).isZero();
    }

    // =============================================================== helpers

    private static String body(String titleEl) {
        return body(titleEl, CODE);
    }

    private static String body(String titleEl, String id) {
        return "{\"data\":{\"id\":\"" + id + "\",\"title\":{\"el\":\"" + titleEl + "\"},"
                + "\"metadata\":{\"process\":{\"description\":\"Περιγραφή\"}}}}";
    }

    /** Ρολόι που προχωρά μόνο όταν το ζητήσει το test. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            this.now = this.now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return this.now;
        }
    }
}
