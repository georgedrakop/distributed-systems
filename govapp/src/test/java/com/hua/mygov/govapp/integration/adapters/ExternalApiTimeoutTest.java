package com.hua.mygov.govapp.integration.adapters;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.hua.mygov.govapp.config.RestApiClientConfig;
import com.hua.mygov.govapp.integration.adapters.email.Gmail;
import com.hua.mygov.govapp.integration.adapters.emailcheck.AbstractApiEmailVerifier;
import com.hua.mygov.govapp.integration.adapters.mitos.MitosAdapter;
import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import com.hua.mygov.govapp.integration.exception.RemoteNotFoundException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.exception.RemoteUncertainException;
import com.hua.mygov.govapp.integration.mapper.MitosProcedureMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Clock;
import java.time.Duration;
import java.util.Properties;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.serviceUnavailable;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Β8α (και Β8β, Β8γ, Β11γ): οι εξωτερικές υπηρεσίες αντικαθίστανται από WireMock, που απαντά με ΠΡΑΓΜΑΤΙΚΗ
 * καθυστέρηση ή σφάλμα. Οι adapters χρησιμοποιούν τον ίδιο RestTemplate με την εφαρμογή
 * ({@link RestApiClientConfig#withTimeouts}).
 * <ul>
 *   <li>POST στο Gmail με τα timeouts της εφαρμογής (read 5 s): κόβεται στα ~5 s, γίνεται UNCERTAIN, ΚΑΜΙΑ επανάληψη.</li>
 *   <li>GET (MITOS, AbstractAPI): bounded retry, 3 προσπάθειες, και μετά «μη διαθέσιμο». Εδώ με read 1 s για ταχύτητα·
 *       ο μηχανισμός είναι ο ίδιος.</li>
 *   <li>Offline, 5xx και 404 διακρίνονται μεταξύ τους (Β8γ).</li>
 * </ul>
 * Δεν χρειάζεται Docker ούτε Spring context. Ο WireMock ανοίγει σε τυχαίο ελεύθερο port.
 */
class ExternalApiTimeoutTest {

    /** Οι τιμές της εφαρμογής, όπως στο application.yaml (ελέγχονται στο πρώτο test). */
    static final Duration APP_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    static final Duration APP_READ_TIMEOUT = Duration.ofSeconds(5);
    /** Μικρότερο read timeout για τα tests με επαναλήψεις, ώστε να μην κρατούν 15 s. */
    static final Duration FAST_READ_TIMEOUT = Duration.ofSeconds(1);

    static final String MITOS_CODE = "123456";
    static final String MITOS_PATH = "/v1/services/" + MITOS_CODE;
    static final String MITOS_OK = """
            {"data":{"id":"123456","title":{"el":"Πιστοποιητικό εγγυτέρων συγγενών"},
             "metadata":{"process":{"description":"Έκδοση πιστοποιητικού"}}}}""";

    @RegisterExtension
    static WireMockExtension wm = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    // =============================================================== ρύθμιση

    @Test
    void timeouts_areExplicitInApplicationYaml() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yaml"));
        Properties props = yaml.getObject();

        assertThat(props).isNotNull();
        assertThat(props.getProperty("app.http.connect-timeout")).isEqualTo("2s");
        assertThat(props.getProperty("app.http.read-timeout")).isEqualTo("5s");
    }

    // =============================================================== POST (Gmail): όχι επανάληψη

    @Test
    void gmailPost_slowerThanReadTimeout_isCutAtFiveSeconds_uncertain_andNotRetried() {
        stubGoogleToken();
        wm.stubFor(post(urlEqualTo("/gmail/send")).willReturn(aResponse().withStatus(200).withFixedDelay(7_000)));
        Gmail gmail = gmail(RestApiClientConfig.withTimeouts(APP_CONNECT_TIMEOUT, APP_READ_TIMEOUT));

        long start = System.nanoTime();
        assertThatThrownBy(() -> gmail.sendEmail("maria@example.com", 123456))
                .isInstanceOf(RemoteUncertainException.class);              // «μάλλον στάλθηκε»
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(elapsed).isBetween(Duration.ofMillis(4_500), Duration.ofMillis(6_500)); // το read timeout των 5 s
        wm.verify(1, postRequestedFor(urlEqualTo("/gmail/send")));        // μία μόνο αποστολή, χωρίς retry
    }

    @Test
    void gmailPost_5xx_isUnavailable_notUncertain_andNotRetried() {
        stubGoogleToken();
        wm.stubFor(post(urlEqualTo("/gmail/send")).willReturn(serviceUnavailable()));
        Gmail gmail = gmail(RestApiClientConfig.withTimeouts(APP_CONNECT_TIMEOUT, APP_READ_TIMEOUT));

        assertThatThrownBy(() -> gmail.sendEmail("maria@example.com", 123456))
                .isInstanceOf(RemoteUnavailableException.class)            // ξέρουμε ότι ΔΕΝ στάλθηκε
                .isNotInstanceOf(RemoteUncertainException.class);
        wm.verify(1, postRequestedFor(urlEqualTo("/gmail/send")));
    }

    // =============================================================== GET (MITOS, AbstractAPI): bounded retry

    @Test
    void mitosGet_alwaysSlow_threeAttempts_thenUnavailable_inBoundedTime() {
        wm.stubFor(get(urlEqualTo(MITOS_PATH)).willReturn(okJson(MITOS_OK).withFixedDelay(1_500)));
        MitosAdapter mitos = mitos(RestApiClientConfig.withTimeouts(APP_CONNECT_TIMEOUT, FAST_READ_TIMEOUT),
                wm.baseUrl());

        long start = System.nanoTime();
        assertThatThrownBy(() -> mitos.ProcedureRequirments(MITOS_CODE))
                .isInstanceOf(RemoteUnavailableException.class);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        wm.verify(3, getRequestedFor(urlEqualTo(MITOS_PATH)));            // 1 + 2 επαναλήψεις, όχι περισσότερες
        assertThat(elapsed).isLessThan(Duration.ofSeconds(6));            // 3 × 1 s + 0,2 + 0,4 s backoff + περιθώριο
    }

    @Test
    void mitosGet_slowOnce_thenFast_succeedsOnSecondAttempt() {
        wm.stubFor(get(urlEqualTo(MITOS_PATH)).inScenario("slow-then-fast")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(okJson(MITOS_OK).withFixedDelay(1_500))
                .willSetStateTo("fast"));
        wm.stubFor(get(urlEqualTo(MITOS_PATH)).inScenario("slow-then-fast")
                .whenScenarioStateIs("fast")
                .willReturn(okJson(MITOS_OK)));
        MitosAdapter mitos = mitos(RestApiClientConfig.withTimeouts(APP_CONNECT_TIMEOUT, FAST_READ_TIMEOUT),
                wm.baseUrl());

        ProcedureDTO procedure = mitos.ProcedureRequirments(MITOS_CODE);

        assertThat(procedure.id()).isEqualTo(MITOS_CODE);
        assertThat(procedure.titleEl()).isEqualTo("Πιστοποιητικό εγγυτέρων συγγενών");
        wm.verify(2, getRequestedFor(urlEqualTo(MITOS_PATH)));
    }

    @Test
    void mitosGet_404_isNotFound_withoutRetry() {
        wm.stubFor(get(urlEqualTo(MITOS_PATH)).willReturn(aResponse().withStatus(404)));
        MitosAdapter mitos = mitos(RestApiClientConfig.withTimeouts(APP_CONNECT_TIMEOUT, FAST_READ_TIMEOUT),
                wm.baseUrl());

        assertThatThrownBy(() -> mitos.ProcedureRequirments(MITOS_CODE))
                .isInstanceOf(RemoteNotFoundException.class);              // business απάντηση, όχι βλάβη
        wm.verify(1, getRequestedFor(urlEqualTo(MITOS_PATH)));
    }

    @Test
    void mitosOffline_connectionRefused_isUnavailable_quickly() throws IOException {
        String closedPortUrl = "http://localhost:" + freePort();          // κανείς δεν ακούει εκεί
        MitosAdapter mitos = mitos(RestApiClientConfig.withTimeouts(APP_CONNECT_TIMEOUT, APP_READ_TIMEOUT),
                closedPortUrl);

        long start = System.nanoTime();
        assertThatThrownBy(() -> mitos.ProcedureRequirments(MITOS_CODE))
                .isInstanceOf(RemoteUnavailableException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void abstractApiGet_slowButWithinTimeout_succeeds() {
        wm.stubFor(get(urlPathEqualTo("/v1/"))
                .willReturn(okJson("{\"deliverability\":\"DELIVERABLE\"}").withFixedDelay(300)));
        AbstractApiEmailVerifier verifier = abstractApi(
                RestApiClientConfig.withTimeouts(APP_CONNECT_TIMEOUT, FAST_READ_TIMEOUT));

        assertThat(verifier.isDeliverable("maria@example.com")).isTrue();
        wm.verify(1, getRequestedFor(urlPathEqualTo("/v1/")));
    }

    @Test
    void abstractApiGet_slowerThanReadTimeout_threeAttempts_thenUnavailable() {
        wm.stubFor(get(urlPathEqualTo("/v1/"))
                .willReturn(okJson("{\"deliverability\":\"DELIVERABLE\"}").withFixedDelay(1_500)));
        AbstractApiEmailVerifier verifier = abstractApi(
                RestApiClientConfig.withTimeouts(APP_CONNECT_TIMEOUT, FAST_READ_TIMEOUT));

        assertThatThrownBy(() -> verifier.isDeliverable("maria@example.com"))
                .isInstanceOf(RemoteUnavailableException.class);
        wm.verify(3, getRequestedFor(urlPathEqualTo("/v1/")));
    }

    // =============================================================== helpers

    private static void stubGoogleToken() {
        wm.stubFor(post(urlEqualTo("/google/token"))
                .willReturn(okJson("{\"access_token\":\"test-access-token\",\"expires_in\":3600}")));
    }

    private static Gmail gmail(RestTemplate restTemplate) {
        Gmail gmail = new Gmail(restTemplate);
        ReflectionTestUtils.setField(gmail, "tokenUrl", wm.baseUrl() + "/google/token");
        ReflectionTestUtils.setField(gmail, "GmailUrl", wm.baseUrl() + "/gmail/send");
        ReflectionTestUtils.setField(gmail, "clientId", "test-client");
        ReflectionTestUtils.setField(gmail, "clientSecret", "test-secret");
        ReflectionTestUtils.setField(gmail, "refreshToken", "test-refresh");
        return gmail;
    }

    private static MitosAdapter mitos(RestTemplate restTemplate, String baseUrl) {
        return new MitosAdapter(restTemplate, baseUrl, "", "X-API-Key", Duration.ofHours(24), Clock.systemUTC(),
                new MitosProcedureMapper());
    }

    private static AbstractApiEmailVerifier abstractApi(RestTemplate restTemplate) {
        return new AbstractApiEmailVerifier(restTemplate, "test-key", wm.baseUrl() + "/v1/");
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
