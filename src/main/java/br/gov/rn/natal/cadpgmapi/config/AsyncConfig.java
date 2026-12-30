package br.gov.rn.natal.cadpgmapi.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;

@Configuration
@EnableAsync
public class AsyncConfig {
    /**
     * Executor @Async("asyncExecutor") alinhado às Virtual Threads do Java 21 (spring.threads.virtual.enabled=true).
     * - setConcurrencyLimit(50): protege o pool HikariCP (20 conexões em prod) contra rajadas assíncronas.
     * - setTaskTerminationTimeout(30_000L): aguarda até 30s no graceful shutdown antes de encerrar a JVM.
     */
    @Bean(name = "asyncExecutor")
    public TaskExecutor asyncExecutor() {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("async-vt-");
        executor.setVirtualThreads(true);
        executor.setConcurrencyLimit(50);
        executor.setTaskTerminationTimeout(30_000L);
        return executor;
    }
}