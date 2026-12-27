package hn.yeff.media;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/** Emite permisos temporales para el navegador. Las claves nunca salen del servidor. */
@Component
class BunnyStream {
    private final String library;
    private final String apiKey;
    private final String tokenKey;
    private final RestClient client;

    BunnyStream(@Value("${yeff.bunny.library:}") String library,
                @Value("${yeff.bunny.key:}") String apiKey,
                @Value("${yeff.bunny.token:}") String tokenKey) {
        this.library = library;
        this.apiKey = apiKey;
        this.tokenKey = tokenKey;
        if ((!library.isBlank() || !apiKey.isBlank() || !tokenKey.isBlank())
                && (!library.matches("[0-9]+") || apiKey.isBlank() || tokenKey.isBlank())) {
            throw new IllegalStateException("Falta configurar la biblioteca, la clave de carga o la de reproducción.");
        }
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        client = RestClient.builder().requestFactory(factory)
                .baseUrl("https://video.bunnycdn.com/library/" + library + "/videos")
                .defaultHeader("AccessKey", apiKey).build();
    }

    boolean enabled() { return !library.isBlank(); }

    private void requireProvider() {
        if (!enabled()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Falta configurar el proveedor del video.");
    }

    String create(String title) {
        requireProvider();
        try {
            JsonNode result = client.post().body(Map.of("title", title)).retrieve().body(JsonNode.class);
            if (result != null) return UUID.fromString(result.path("guid").asText()).toString();
        } catch (RestClientException | IllegalArgumentException ignored) { }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "No se pudo reservar el video en Bunny Stream.");
    }

    String status(String remote) {
        requireProvider();
        try {
            var result = client.get().uri("/" + remote).retrieve().body(JsonNode.class);
            if (result != null) return switch (result.path("status").asInt(-1)) {
                case 3 -> "READY";
                case 5, 8 -> "FAILED";
                default -> "PROCESSING";
            };
        } catch (RestClientException ignored) { }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Bunny Stream no confirmó el estado. Reintentá.");
    }

    Map<String, String> uploadHeaders(String remote) {
        requireProvider();
        String expires = String.valueOf(Instant.now().plusSeconds(7200).getEpochSecond());
        return Map.of("VideoId", remote, "LibraryId", library, "AuthorizationExpire", expires,
                "AuthorizationSignature", sha256(library + apiKey + expires + remote),
                "EnabledResolutions", "360p,480p,720p", "EnabledOutputCodecs", "x264", "JitEnabled", "false");
    }

    String embed(String remote) {
        requireProvider();
        long expires = Instant.now().plusSeconds(900).getEpochSecond();
        return "https://player.mediadelivery.net/embed/" + library + "/" + remote + "?token="
                + sha256(tokenKey + remote + expires) + "&expires=" + expires + "&autoplay=false";
    }

    private static String sha256(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
