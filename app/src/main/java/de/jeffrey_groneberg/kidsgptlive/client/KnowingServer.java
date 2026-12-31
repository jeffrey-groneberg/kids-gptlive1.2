package de.jeffrey_groneberg.kidsgptlive.client;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * In the first hour after a deployment, some servers of Azure do not know the new models yet and answer "not found". A connection
 * always stays with the same server, so asking again only helps with a new one. A server that knows the models is kept.
 */
public final class KnowingServer {
    public static final int NOT_FOUND = 404;
    public static final int MOST_ATTEMPTS = 5;

    private volatile HttpClient http = HttpClient.newHttpClient();

    /** Returns the first answer, unless it is "not found" and another server knows more. */
    public <T> HttpResponse<T> orAnother(HttpResponse<T> first, HttpRequest request, HttpResponse.BodyHandler<T> body)
            throws IOException, InterruptedException {
        HttpResponse<T> response = first;
        for (int attempt = 2; response.statusCode() == NOT_FOUND && attempt <= MOST_ATTEMPTS; attempt++) {
            response = http.send(request, body);
            if (response.statusCode() == NOT_FOUND) {
                http = HttpClient.newHttpClient();
            }
        }
        return response;
    }
}
