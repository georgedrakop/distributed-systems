package gr.hua.analytics.admin;

import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

/**
 * Συγκεντρώνει τις προβολές, τις αναθέσεις partitions και τα διαθέσιμα replicas
 * ώστε η αρχική σελίδα και οι ενημερώσεις SSE να εμφανίζουν τα ίδια στοιχεία.
 */
@Component
public class DashboardView {

    private final DashboardHistory history;
    private final WorkerAssignments assignments;
    private final RegisteredReplicas replicas;
    private final SpringTemplateEngine templates;

    public DashboardView(
            DashboardHistory history,
            WorkerAssignments assignments,
            RegisteredReplicas replicas,
            SpringTemplateEngine templates) {
        this.history = history;
        this.assignments = assignments;
        this.replicas = replicas;
        this.templates = templates;
    }

    public Map<String, Object> model() {
        return Map.of(
                "history", this.history.snapshot(),
                "group", this.assignments.current(),
                "replicas", this.replicas.current());
    }

    public String render() {
        return this.templates.process("live", new Context(Locale.forLanguageTag("el"), this.model()));
    }
}
