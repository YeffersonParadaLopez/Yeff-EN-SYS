package hn.yeff.identity;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;

import static java.nio.charset.StandardCharsets.US_ASCII;

/** Un secreto por navegador y cuenta. Solo el resumen del secreto llega a la base. */
final class BrowserKey {
    static final Duration LIFETIME = Duration.ofDays(180);
    private static final SecureRandom RANDOM = new SecureRandom();

    private BrowserKey() {}

    static String generate(int bytes) {
        byte[] buffer = new byte[bytes];
        RANDOM.nextBytes(buffer);
        return HexFormat.of().formatHex(buffer);
    }

    static String digest(String key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible.", ex);
        }
    }

    static String from(HttpServletRequest request, long id) {
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (cookie.getName().equals(name(id)) && cookie.getValue().matches("[a-f0-9]{64}")) {
                    return digest(cookie.getValue());
                }
            }
        }
        return null;
    }

    static ResponseCookie issue(long id, String key, boolean secure) {
        return ResponseCookie.from(name(id), key).path("/api").httpOnly(true).secure(secure)
                .sameSite("Strict").maxAge(LIFETIME).build();
    }

    private static String name(long id) {
        return "YEFF_BROWSER_" + id;
    }
}
