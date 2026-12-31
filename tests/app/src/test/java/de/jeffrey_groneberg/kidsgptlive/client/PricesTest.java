package de.jeffrey_groneberg.kidsgptlive.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.io.ClassPathResource;

/** The app finds the price of a model by the name of its deployment. Without a price, the model would seem to be free. */
class PricesTest {
    @Test
    void everyModelOfTheTemplateHasAPrice() throws IOException {
        List<String> deployments = Pattern.compile("name: '(.+)'\\s+sku: '").matcher(Files.readString(Path.of("../../infra/azure/foundry.bicep")))
                .results().map(match -> match.group(1)).toList();
        EnumerablePropertySource<?> settings = (EnumerablePropertySource<?>) new YamlPropertySourceLoader()
                .load("settings", new ClassPathResource("application.yaml")).getFirst();

        assertThat(deployments).contains("mai-image-27-flash", "mai-image-26-flash").hasSize(5)
                .allSatisfy(name -> assertThat(settings.getPropertyNames()).anyMatch(key -> key.startsWith("assist.prices[" + name + "].")));
    }
}
