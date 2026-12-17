package sn.sentinelle.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Pools dédiés (L3.4, L3.6). L'ingestion n'a qu'un fil : les fichiers d'un établissement se
 * référencent les uns les autres et doivent être traités dans l'ordre de dépôt.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
@EnableScheduling
public class AsyncConfiguration {

  public static final String POOL_INGESTION = "poolIngestion";
  public static final String POOL_DETECTION = "poolDetection";

  @Bean(name = POOL_INGESTION)
  ThreadPoolTaskExecutor poolIngestion() {
    ThreadPoolTaskExecutor pool = new ThreadPoolTaskExecutor();
    pool.setCorePoolSize(1);
    pool.setMaxPoolSize(1);
    pool.setQueueCapacity(10_000);
    pool.setThreadNamePrefix("ingestion-");
    pool.setWaitForTasksToCompleteOnShutdown(true);
    pool.setAwaitTerminationSeconds(30);
    return pool;
  }

  @Bean(name = POOL_DETECTION)
  ThreadPoolTaskExecutor poolDetection() {
    ThreadPoolTaskExecutor pool = new ThreadPoolTaskExecutor();
    pool.setCorePoolSize(2);
    pool.setMaxPoolSize(2);
    pool.setQueueCapacity(100);
    pool.setThreadNamePrefix("detection-");
    pool.setWaitForTasksToCompleteOnShutdown(true);
    pool.setAwaitTerminationSeconds(30);
    return pool;
  }
}
