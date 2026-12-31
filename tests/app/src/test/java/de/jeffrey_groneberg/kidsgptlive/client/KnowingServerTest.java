package de.jeffrey_groneberg.kidsgptlive.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Azure with several servers: each connection belongs to one of them, and only some of them know the new model. */
class KnowingServerTest {
    private static final HttpResponse.BodyHandler<String> TEXT = HttpResponse.BodyHandlers.ofString();

    private final KnowingServer servers = new KnowingServer();
    private final HttpClient usual = HttpClient.newHttpClient();
    private final List<Integer> answers = new ArrayList<>();
    private HttpServer azure;

    /** @param unknown so many servers do not know the model, and only then comes one that does */
    private HttpRequest azureWhere(int unknown) throws Exception {
        Set<Integer> connections = ConcurrentHashMap.newKeySet();
        azure = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        azure.createContext("/", exchange -> {
            connections.add(exchange.getRemoteAddress().getPort());
            int status = new ArrayList<>(connections).size() > unknown ? 200 : 404;
            answers.add(status);
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        azure.start();
        return HttpRequest.newBuilder(URI.create("http://localhost:" + azure.getAddress().getPort() + "/")).build();
    }

    @AfterEach
    void stop() {
        azure.stop(0);
    }

    @Test
    void anotherServerIsAskedUntilOneKnowsTheModelAndThatOneIsKept() throws Exception {
        HttpRequest request = azureWhere(3);

        assertThat(servers.orAnother(usual.send(request, TEXT), request, TEXT).statusCode()).isEqualTo(200);
        assertThat(answers).containsExactly(404, 404, 404, 200);
    }

    @Test
    void whatNobodyKnowsStaysUnknown() throws Exception {
        HttpRequest request = azureWhere(100);

        assertThat(servers.orAnother(usual.send(request, TEXT), request, TEXT).statusCode()).isEqualTo(404);
        assertThat(answers).hasSize(KnowingServer.MOST_ATTEMPTS);
    }
}
