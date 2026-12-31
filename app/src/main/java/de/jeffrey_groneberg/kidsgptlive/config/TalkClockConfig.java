package de.jeffrey_groneberg.kidsgptlive.config;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** One small clock that wakes up all running talks. It only passes on the signal, the work happens elsewhere. */
@Configuration
class TalkClockConfig {
    @Bean(destroyMethod = "shutdownNow")
    ScheduledExecutorService talkClock() {
        return Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("talk-clock").factory());
    }
}
