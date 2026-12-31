package de.jeffrey_groneberg.kidsgptlive.client.encyclopedia;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.PictureSearch;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Photos from an encyclopedia in simple language. All of them may be shown, because they come from Wikimedia Commons. For German
 * it is the Klexikon, where people have chosen every photo for children. The one for English is written for everybody.
 */
@Component
class EncyclopediaPictures implements PictureSearch {
    /** Both run with MediaWiki, so they answer in the same way. */
    private record Encyclopedia(String name, String host, String api) {
        private static Encyclopedia in(Language language) {
            return switch (language) {
                case DE -> new Encyclopedia("Klexikon", "klexikon.zum.de", "/api.php");
                case EN -> new Encyclopedia("Simple English Wikipedia", "simple.wikipedia.org", "/w/api.php");
            };
        }
    }

    /** Wikimedia asks every program to say who it is. */
    private static final String NAME = "kids-gptlive/1.0 (https://github.com/jeffrey-groneberg/kids-gptlive1.2)";
    private static final Set<String> PHOTOS = Set.of("image/jpeg", "image/png");
    private static final Duration PATIENCE = Duration.ofSeconds(8);
    private static final int WIDTH = 1024;
    private static final int SMALLEST = 400;
    private static final int LARGEST_FILE = 12_000_000;
    private static final int MOST = 12;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final JsonMapper json;

    EncyclopediaPictures(JsonMapper json) {
        this.json = json;
    }

    @Override
    public List<Photo> search(String topic, Language language) {
        Encyclopedia encyclopedia = Encyclopedia.in(language);
        JsonNode found = ask(encyclopedia, "query&list=search&srlimit=1&srsearch=" + encoded(topic)).path("query").path("search").path(0);
        if (found.isMissingNode()) {
            return List.of();
        }
        String title = found.path("title").asString();
        // In the order of the article: the first photo shows what it is about.
        List<String> files = ask(encyclopedia, "parse&prop=images&redirects=1&page=" + encoded(title)).path("parse").path("images").valueStream()
                .map(JsonNode::asString).limit(MOST).toList();
        if (files.isEmpty()) {
            return List.of();
        }
        JsonNode answer = ask(encyclopedia, "query&prop=imageinfo&iiprop=url%7Csize%7Cmime&iiurlwidth=" + WIDTH + "&titles="
                + encoded(files.stream().map(file -> "File:" + file).collect(Collectors.joining("|")))).path("query").path("pages");
        Map<String, String> addresses = new HashMap<>();
        for (JsonNode page : answer) {
            JsonNode info = page.path("imageinfo").path(0);
            if (PHOTOS.contains(info.path("mime").asString("")) && Math.min(info.path("width").asInt(0), info.path("height").asInt(0)) >= SMALLEST) {
                String name = page.path("title").asString();
                addresses.put(plain(name.substring(name.indexOf(':') + 1)), info.path("thumburl").asString(info.path("url").asString("")));
            }
        }
        String address = "https://" + encyclopedia.host() + "/wiki/" + encoded(title.replace(' ', '_'));
        List<Photo> result = new ArrayList<>();
        for (String file : files) {
            String photo = addresses.get(plain(file));
            if (photo != null && isOnlyFrom(encyclopedia, photo)) {
                result.add(new Photo(photo, address, title, encyclopedia.name()));
            }
        }
        return result;
    }

    @Override
    public byte[] load(Photo photo) {
        byte[] file = get(photo.file());
        if (file.length > LARGEST_FILE) {
            throw new ModelException("The photo is too large", false);
        }
        return file;
    }

    private JsonNode ask(Encyclopedia encyclopedia, String query) {
        return json.readTree(new String(get("https://" + encyclopedia.host() + encyclopedia.api() + "?format=json&formatversion=2&action=" + query), StandardCharsets.UTF_8));
    }

    private byte[] get(String address) {
        try {
            HttpResponse<byte[]> response = http.send(HttpRequest.newBuilder(URI.create(address)).timeout(PATIENCE).header("User-Agent", NAME).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                throw new ModelException("HTTP " + response.statusCode() + " from " + URI.create(address).getHost(), false);
            }
            return response.body();
        } catch (IOException e) {
            throw new ModelException("No answer from " + URI.create(address).getHost(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelException("Interrupted", e);
        }
    }

    private static boolean isOnlyFrom(Encyclopedia encyclopedia, String address) {
        URI uri = URI.create(address);
        String host = String.valueOf(uri.getHost());
        return "https".equals(uri.getScheme()) && (host.equals(encyclopedia.host()) || host.endsWith(".wikimedia.org"));
    }

    /** The same file is sometimes written with spaces and sometimes with underscores. */
    private static String plain(String file) {
        return file.replace('_', ' ').strip();
    }

    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
