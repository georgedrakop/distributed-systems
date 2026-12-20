package gr.hua.analytics.api;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Δημιουργεί το αναγνωριστικό του επισκέπτη από τέσσερις ελληνικές λέξεις.
 * Το κωδικοποιεί για το cookie και ελέγχει τις λέξεις όταν ο επισκέπτης επιστρέφει.
 */
@Component
public class VisitorNames {

    private final SecureRandom random = new SecureRandom();
    private final List<String> words;
    private final Set<String> vocabulary;

    public VisitorNames() throws IOException {
        var resource = new ClassPathResource("visitor-words.txt");
        try (var reader =
                new BufferedReader(new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            this.words = reader.lines().toList();
        }
        this.vocabulary = Set.copyOf(this.words);
        if (this.vocabulary.size() != 1024 || this.words.size() != 1024) {
            throw new IllegalStateException("Expected 1024 distinct visitor words");
        }
    }

    public String create() {
        var name = new StringJoiner("-");
        for (int index = 0; index < 4; index++) {
            name.add(this.words.get(this.random.nextInt(this.words.size())));
        }
        return name.toString();
    }

    public String encode(String name) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(name.getBytes(StandardCharsets.UTF_8));
    }

    public Optional<String> read(String cookie) {
        if (cookie == null || cookie.length() > 256) {
            return Optional.empty();
        }

        try {
            String name = new String(Base64.getUrlDecoder().decode(cookie), StandardCharsets.UTF_8);
            List<String> parts = List.of(name.split("-", -1));
            if (parts.size() == 4 && this.vocabulary.containsAll(parts)) {
                return Optional.of(name);
            }
        } catch (IllegalArgumentException invalidEncoding) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
