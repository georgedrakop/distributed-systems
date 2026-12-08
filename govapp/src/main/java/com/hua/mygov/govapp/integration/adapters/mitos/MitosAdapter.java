package com.hua.mygov.govapp.integration.adapters.mitos;

import com.hua.mygov.govapp.integration.dto.ProcedureDTO;
import com.hua.mygov.govapp.integration.exception.RemoteContractException;
import com.hua.mygov.govapp.integration.exception.RemoteNotFoundException;
import com.hua.mygov.govapp.integration.exception.RemoteRejectedException;
import com.hua.mygov.govapp.integration.exception.RemoteUnavailableException;
import com.hua.mygov.govapp.integration.ports.ProcedureReceiverPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

/**
 * Adapter του MITOS (GET /v1/services/{id}). Πίνακας 11: connect 2 s / read 5 s (από το RestTemplate bean),
 * έως 2 επαναλήψεις με backoff 200-400 ms σε timeout/5xx, όχι επανάληψη σε 429/4xx.
 * Περιλαμβάνει cache με TTL ανά κωδικό (επέκταση A3) και μετρητές hit/miss για τεκμήριο (T25).
 */
@Component
public class MitosAdapter implements ProcedureReceiverPort {

    private static final Logger log = LoggerFactory.getLogger(MitosAdapter.class);
    private static final int MAX_TRIES = 3; // 1 αρχική + 2 επαναλήψεις
    private static final Pattern CODE = Pattern.compile("^(\\d{6}|[0-9a-fA-F-]{36})$");

    private final RestTemplate restTemplate;
    private final String baseUrl;
    private final String apiKey;
    private final String apiKeyHeader;
    private final Duration cacheTtl;
    private final Clock clock;

    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private final AtomicLong cacheHits = new AtomicLong();
    private final AtomicLong remoteCalls = new AtomicLong();

    private record CacheEntry(ProcedureDTO value, Instant expiresAt) {
    }

    public MitosAdapter(RestTemplate restTemplate,
                        @Value("${MITOS_BASE_URL:https://api.digigov.grnet.gr}") String baseUrl,
                        @Value("${MITOS_API_KEY:}") String apiKey,
                        @Value("${MITOS_API_KEY_HEADER:X-API-Key}") String apiKeyHeader,
                        @Value("${app.mitos.cache-ttl:PT24H}") Duration cacheTtl,
                        Clock clock) {
        this.restTemplate = restTemplate;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.apiKeyHeader = apiKeyHeader;
        this.cacheTtl = cacheTtl;
        this.clock = clock;
    }

    @Override
    public ProcedureDTO ProcedureRequirments(String procedureCode) {
        if (procedureCode == null || !CODE.matcher(procedureCode.trim()).matches()) {
            throw new RemoteNotFoundException("Μη έγκυρος κωδικός διαδικασίας MITOS: " + procedureCode, null);
        }
        String code = procedureCode.trim();

        CacheEntry cached = cache.get(code);
        if (cached != null && cached.expiresAt().isAfter(clock.instant())) {
            cacheHits.incrementAndGet();
            log.debug("MITOS cache hit για {}", code);
            return cached.value();
        }

        ProcedureDTO fresh = fetchWithRetry(code);
        cache.put(code, new CacheEntry(fresh, clock.instant().plus(cacheTtl)));
        return fresh;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private ProcedureDTO fetchWithRetry(String code) {
        String url = UriComponentsBuilder.fromUriString(baseUrl)
                .path("/v1/services/{code}")
                .buildAndExpand(code)
                .toUriString();

        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        if (apiKey != null && !apiKey.isBlank()) {
            headers.set(apiKeyHeader, apiKey);
        }
        HttpEntity<Void> request = new HttpEntity<>(headers);

        RuntimeException last = null;
        for (int attempt = 1; attempt <= MAX_TRIES; attempt++) {
            try {
                remoteCalls.incrementAndGet();
                ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, request, Map.class);
                return parse(code, response.getBody());

            } catch (HttpClientErrorException e) {
                if (e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                    throw new RemoteNotFoundException("Η διαδικασία " + code + " δεν υπάρχει στο MITOS.", e);
                }
                // 429 και λοιπά 4xx: καμία επανάληψη (Πίνακας 11)
                if (e.getStatusCode().value() == HttpStatus.TOO_MANY_REQUESTS.value()) {
                    log.warn("MITOS 429 για {}", code);
                    throw new RemoteUnavailableException("Το MITOS περιορίζει προσωρινά τις κλήσεις.", e);
                }
                log.error("MITOS 4xx {} για {}", e.getStatusCode(), code);
                throw new RemoteRejectedException("Το MITOS απέρριψε την κλήση.", e);

            } catch (ResourceAccessException | HttpServerErrorException e) {
                // Timeout ή 5xx: το GET είναι idempotent, επιτρέπεται bounded retry
                last = e;
                log.warn("MITOS προσπάθεια {}/{} για {} απέτυχε: {}", attempt, MAX_TRIES, code, e.getMessage());
                if (attempt < MAX_TRIES) {
                    sleep(200L * attempt); // 200 ms, 400 ms
                }
            } catch (RestClientException e) {
                // π.χ. μη αναγνώσιμο JSON
                throw new RemoteContractException("Μη έγκυρη απάντηση από το MITOS.", e);
            }
        }
        throw new RemoteUnavailableException(
                "Δεν είναι δυνατή προσωρινά η ανάκτηση των απαιτήσεων της υπηρεσίας από το MITOS.", last);
    }

    /** Ανεκτική ανάγνωση: άγνωστα πεδία αγνοούνται, λείπει id ή τίτλος -> σφάλμα συμβολαίου. */
    @SuppressWarnings("unchecked")
    ProcedureDTO parse(String code, Map<String, Object> body) {
        if (body == null) {
            throw new RemoteContractException("Κενή απάντηση από το MITOS για " + code, null);
        }
        Object dataObj = body.get("data");
        if (!(dataObj instanceof Map)) {
            throw new RemoteContractException("Λείπει το πεδίο data από την απάντηση του MITOS.", null);
        }
        Map<String, Object> data = (Map<String, Object>) dataObj;

        String id = str(data.get("id"));
        Map<String, Object> title = map(data.get("title"));
        String titleEl = str(title.get("el"));
        String titleEn = str(title.get("en"));
        if (id == null || (titleEl == null && titleEn == null)) {
            throw new RemoteContractException("Η απάντηση του MITOS δεν έχει id ή τίτλο.", null);
        }

        Map<String, Object> metadata = map(data.get("metadata"));
        Map<String, Object> process = map(metadata.get("process"));
        Map<String, Object> glance = map(metadata.get("glance"));
        Map<String, Object> glanceEvidences = map(glance.get("evidences"));

        List<ProcedureDTO.Evidence> evidences = new ArrayList<>();
        Object evidencesObj = metadata.get("process_evidences");
        if (evidencesObj instanceof List<?> list) {
            for (Object item : list) {
                Map<String, Object> ev = map(item);
                String type = str(ev.get("process_evidence_type"));
                String description = str(ev.get("process_evidence_description"));
                if (type != null || description != null) {
                    evidences.add(new ProcedureDTO.Evidence(type, description));
                }
            }
        }

        return new ProcedureDTO(
                id,
                str(data.get("uuid")),
                titleEl,
                titleEn,
                str(process.get("description")),
                str(process.get("deadline_duration")),
                glanceEvidences.get("value") instanceof String s ? s : null,
                List.copyOf(evidences));
    }

    /** Για τεκμήριο A3 / test T25. */
    public long getCacheHits() {
        return cacheHits.get();
    }

    public long getRemoteCalls() {
        return remoteCalls.get();
    }

    public void evictAll() {
        cache.clear();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    private static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? null : s;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
