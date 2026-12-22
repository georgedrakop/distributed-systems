package com.hua.mygov.statsworker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.event.EventListener;

/**
 * Ο stats-worker: ανεξάρτητη διεργασία που διαβάζει τα επιχειρηματικά γεγονότα του govapp από το topic
 * {@code govapp.changes}, κρατά δική του εικόνα στο schema {@code stats} και δημοσιεύει τα στατιστικά στο
 * {@code govapp.stats}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class StatsWorkerApplication {

    private static final Logger LOG = LoggerFactory.getLogger(StatsWorkerApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(StatsWorkerApplication.class, args);
    }

    /** Το PID χρειάζεται για το demo αστοχιών: {@code Stop-Process -Id <PID> -Force}. */
    @EventListener(ApplicationReadyEvent.class)
    void ready(ApplicationReadyEvent event) {
        String name = event.getApplicationContext().getEnvironment().getProperty("worker.name");
        LOG.info("ready worker={} pid={}", name, ProcessHandle.current().pid());
    }
}
