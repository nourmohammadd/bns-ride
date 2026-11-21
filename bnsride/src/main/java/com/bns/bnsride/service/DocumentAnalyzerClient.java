package com.bns.bnsride.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class DocumentAnalyzerClient {

    private static final Logger log = LoggerFactory.getLogger(DocumentAnalyzerClient.class);

    /**
     * expiry     EXACT / NONE         the typed date is printed AND is the latest date on the document
     * number     EXACT / NEAR / NONE  the typed license number or plate
     * structure  OK / WEAK / SKIP     does the photo carry the printed structure of the real document
     * family     EXACT / NEAR / NONE / SKIP   typed family name (field 1) is on the card
     * given      same for the given name (field 2)
     * order      OK / BAD / UNKNOWN   family name printed above the given name
     * bind       GOOD / WEAK / NONE / UNKNOWN  the names on the card belong to the account name
     */
    public record Result(boolean available, String expiry, String number, boolean typeEvidence,
                         boolean nameChecked, int nameMatched, int nameTotal,
                         String structure, String family, String given, String order, String bind) {
        static Result unavailable() {
            return new Result(false, "NONE", "NONE", false, false, 0, 0,
                    "SKIP", "SKIP", "SKIP", "UNKNOWN", "UNKNOWN");
        }
    }

    private final String baseUrl;
    private final int timeoutSeconds;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public DocumentAnalyzerClient(
            @Value("${app.verification.analyzer-url:}") String baseUrl,
            @Value("${app.verification.analyzer-timeout-seconds:45}") int timeoutSeconds) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.timeoutSeconds = timeoutSeconds;
    }

    public boolean enabled() {
        return !baseUrl.isEmpty();
    }

    public Result analyze(byte[] jpeg, String docType, LocalDate expiry,
                          String claimedNumber, String fullName,
                          String familyName, String givenName) {
        if (!enabled() || jpeg == null) return Result.unavailable();

        String boundary = "----bns" + UUID.randomUUID();
        try {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            field(body, boundary, "docType", docType);
            field(body, boundary, "expiryDate", expiry.toString());
            field(body, boundary, "claimedNumber", claimedNumber == null ? "" : claimedNumber);
            field(body, boundary, "fullName", fullName == null ? "" : fullName);
            field(body, boundary, "familyName", familyName == null ? "" : familyName);
            field(body, boundary, "givenName", givenName == null ? "" : givenName);
            write(body, "--" + boundary + "\r\n");
            write(body, "Content-Disposition: form-data; name=\"file\"; filename=\"document.jpg\"\r\n");
            write(body, "Content-Type: image/jpeg\r\n\r\n");
            body.write(jpeg);
            write(body, "\r\n--" + boundary + "--\r\n");

            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/analyze"))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                    .build();

            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                log.warn("Document analyzer answered {}: {}", response.statusCode(), response.body());
                return Result.unavailable();
            }

            Map<String, String> kv = new HashMap<>();
            for (String line : response.body().split("\n")) {
                int eq = line.indexOf('=');
                if (eq > 0) kv.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
            }
            return new Result(true,
                    kv.getOrDefault("expiry", "NONE"),
                    kv.getOrDefault("number", "NONE"),
                    "true".equals(kv.get("typeEvidence")),
                    "true".equals(kv.get("nameChecked")),
                    intOf(kv.get("nameMatched")),
                    intOf(kv.get("nameTotal")),
                    kv.getOrDefault("structure", "SKIP"),
                    kv.getOrDefault("family", "SKIP"),
                    kv.getOrDefault("given", "SKIP"),
                    kv.getOrDefault("order", "UNKNOWN"),
                    kv.getOrDefault("bind", "UNKNOWN"));
        } catch (IOException e) {
            log.warn("Document analyzer is not reachable: {}", e.getMessage());
            return Result.unavailable();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.unavailable();
        }
    }

    private static int intOf(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void field(ByteArrayOutputStream out, String boundary,
                              String name, String value) throws IOException {
        write(out, "--" + boundary + "\r\n");
        write(out, "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
        write(out, value);
        write(out, "\r\n");
    }

    private static void write(ByteArrayOutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.UTF_8));
    }
}