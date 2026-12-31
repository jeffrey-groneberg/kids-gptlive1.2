package de.jeffrey_groneberg.kidsgptlive;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The file that is really started: one jar with the app and its page, and nothing else. */
class PackagedAppTest {
    private static final Path JAR = Path.of("../../app/target/kids-gptlive-exec.jar");
    private static final Path TESTS = Path.of("target/test-classes");
    private static final String TEST_LIBRARIES = "BOOT-INF/lib/(junit|mockito|assertj|testcontainers|archunit|spring-test|spring-boot-.*test|opentelemetry-sdk-testing|awaitility|hamcrest).*";

    @TempDir
    Path folder;

    @BeforeAll
    static void isBuilt() {
        assertThat(JAR).as("\"mvn verify\" builds it before the tests").exists();
    }

    @Test
    void itContainsThePageButNoTests() throws IOException {
        List<String> ourTests;
        try (Stream<Path> files = Files.walk(TESTS)) {
            ourTests = files.filter(Files::isRegularFile).map(file -> "BOOT-INF/classes/" + TESTS.relativize(file).toString().replace(File.separatorChar, '/')).toList();
        }
        try (JarFile jar = new JarFile(JAR.toFile())) {
            List<String> names = jar.stream().map(JarEntry::getName).toList();
            assertThat(names).as("the page, built before with \"npm run build\" in the folder web").contains("BOOT-INF/classes/static/index.html");
            assertThat(ourTests).hasSizeGreaterThan(20);
            assertThat(names).doesNotContainAnyElementsOf(ourTests).noneMatch(name -> name.matches(TEST_LIBRARIES));
        }
    }

    private Process start(String foundry, int port) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", JAR.toString())
                .redirectErrorStream(true).redirectOutput(folder.resolve("log.txt").toFile());
        builder.environment().remove("APPLICATIONINSIGHTS_CONNECTION_STRING");
        builder.environment().put("FOUNDRY_RESOURCE", foundry);
        builder.environment().put("ASSIST_DATA_DIR", folder.resolve("data").toString());
        builder.environment().put("SERVER_PORT", String.valueOf(port));
        return builder.start();
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    @Test
    void oneProcessDeliversThePageAndItsData() throws Exception {
        int port = freePort();
        Process app = start("not-used", port);
        try (HttpClient browser = HttpClient.newHttpClient()) {
            assertThat(get(browser, port, "/api/family", app)).contains("\"assistantName\":\"Blubb\"");
            assertThat(get(browser, port, "/", app)).contains("<div id=\"root\">");
        } finally {
            app.destroy();
        }
        assertThat(app.waitFor(20, TimeUnit.SECONDS)).as("it stops when it is asked to").isTrue();
    }

    private String get(HttpClient browser, int port, String path, Process app) throws Exception {
        long patience = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (true) {
            try {
                HttpResponse<String> answer = browser.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(), HttpResponse.BodyHandlers.ofString());
                assertThat(answer.statusCode()).as(path).isEqualTo(200);
                return answer.body();
            } catch (ConnectException notYet) {
                assertThat(app.isAlive() && System.nanoTime() < patience).as(() -> "It does not start:\n" + log()).isTrue();
                Thread.sleep(200);
            }
        }
    }

    @Test
    void withoutItsOnlySettingItSaysWhatToDo() throws Exception {
        Process app = start("", freePort());

        assertThat(app.waitFor(60, TimeUnit.SECONDS)).isTrue();
        assertThat(app.exitValue()).isNotZero();
        assertThat(log()).contains("Set FOUNDRY_RESOURCE to the name of your Microsoft Foundry resource");
    }

    private String log() {
        try {
            return Files.readString(folder.resolve("log.txt"));
        } catch (IOException e) {
            return e.toString();
        }
    }
}
