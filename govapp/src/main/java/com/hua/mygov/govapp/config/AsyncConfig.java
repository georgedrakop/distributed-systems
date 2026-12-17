package com.hua.mygov.govapp.config;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Executor για τις ασύγχρονες κλήσεις σε εξωτερικά API (αποστολή email μέσω Gmail, VerificationEmailListener).
 */
@Configuration
@EnableAsync
public class AsyncConfig {
    @Bean(name = "externalCallsExecutor")
    public Executor externalCallsExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("ext-");
        // Αν γεμίσει η ουρά, η αποστολή τρέχει στο thread του καλούντος αντί να χαθεί (graceful degradation)
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // Στο shutdown/redeploy περιμένουμε τις αποστολές που τρέχουν, ώστε να καταγραφεί το αποτέλεσμά τους
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        executor.initialize();
        return executor;
    }
}