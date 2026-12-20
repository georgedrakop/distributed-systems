package gr.hua.analytics.admin;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Στέλνει το ενημερωμένο HTML του πίνακα στους συνδεδεμένους browsers μέσω SSE.
 * Κάθε νέα σύνδεση λαμβάνει την τρέχουσα εικόνα, ακόμη κι αν δεν έχει φτάσει νέο event.
 */
@Component
public class DashboardStream {

    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);

    private final DashboardView view;
    private final Set<SseEmitter> clients = ConcurrentHashMap.newKeySet();
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private final AtomicBoolean updateQueued = new AtomicBoolean();

    public DashboardStream(DashboardView view) {
        this.view = view;
    }

    public SseEmitter subscribe() {
        var client = new SseEmitter(0L);
        client.onCompletion(() -> this.clients.remove(client));
        client.onTimeout(client::complete);
        client.onError(error -> this.clients.remove(client));
        this.clients.add(client);
        this.queueSnapshot();
        return client;
    }

    @EventListener(DashboardChanged.class)
    public void queueSnapshot() {
        if (this.clients.isEmpty() || !this.updateQueued.compareAndSet(false, true)) {
            return;
        }

        // Όσες αλλαγές φτάσουν πριν αρχίσει η αποστολή θα φανούν μαζί στην ίδια εικόνα του πίνακα.
        this.sender.execute(() -> {
            this.updateQueued.set(false);
            String html = this.view.render();
            this.broadcast(() -> SseEmitter.event().name("dashboard").data(html, HTML));
        });
    }

    @Scheduled(fixedDelay = 15000)
    public void heartbeat() {
        if (!this.clients.isEmpty()) {
            this.sender.execute(() -> this.broadcast(() -> SseEmitter.event().comment("keep-alive")));
        }
    }

    private void broadcast(Supplier<SseEmitter.SseEventBuilder> event) {
        for (SseEmitter client : this.clients) {
            try {
                client.send(event.get());
            } catch (IOException | IllegalStateException disconnected) {
                this.clients.remove(client);
            }
        }
    }

    @PreDestroy
    public void close() {
        this.clients.forEach(SseEmitter::complete);
        this.sender.shutdownNow();
    }
}
