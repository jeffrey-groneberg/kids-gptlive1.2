package de.jeffrey_groneberg.kidsgptlive.client.azure;

import java.util.Map;

import com.azure.core.credential.TokenCredential;
import com.azure.monitor.opentelemetry.autoconfigure.AzureMonitorAutoConfigure;
import com.azure.monitor.opentelemetry.autoconfigure.AzureMonitorAutoConfigureOptions;
import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdkBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Sends the traces of the package {@code telemetry} to Application Insights and nothing else. In particular it does not send the log,
 * because that can contain what somebody has said.
 */
@Configuration
class AzureMonitor {
    /** Spring closes it at the end, and then it sends what is still waiting. */
    @Bean
    OpenTelemetry openTelemetry(AssistProperties properties, TokenCredential credential) {
        String connection = properties.azure().applicationInsights();
        return connection.isBlank() ? OpenTelemetry.noop()
                : sendingTo(new AzureMonitorAutoConfigureOptions().connectionString(connection).credential(credential));
    }

    static OpenTelemetrySdk sendingTo(AzureMonitorAutoConfigureOptions applicationInsights) {
        AutoConfiguredOpenTelemetrySdkBuilder builder = AutoConfiguredOpenTelemetrySdk.builder().disableShutdownHook();
        AzureMonitorAutoConfigure.customize(builder, applicationInsights);
        return builder.addPropertiesCustomizer(usual -> Map.of(
                "otel.service.name", "kids-gptlive",
                "otel.metrics.exporter", "none",
                "otel.logs.exporter", "none",
                "applicationinsights.live.metrics.enabled", "false",
                // Reports of the library about itself.
                "applicationinsights_sdkstats_disabled_all", "true")).build().getOpenTelemetrySdk();
    }
}
