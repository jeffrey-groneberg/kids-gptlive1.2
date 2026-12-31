package de.jeffrey_groneberg.kidsgptlive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Starts the family assistant. */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class KidsGptLiveApplication {
    public static void main(String[] args) throws IOException {
        // Letters are drawn with Java2D, which must not look for a screen.
        System.setProperty("java.awt.headless", "true");
        // SQLite creates the database file, but not the folder around it.
        String dataDir = System.getenv().getOrDefault("ASSIST_DATA_DIR", "data");
        Files.createDirectories(Path.of(dataDir));
        SpringApplication.run(KidsGptLiveApplication.class, args);
    }
}
