package com.bns.bnsride.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Optional extra signal for vehicle licenses: looks the plate up in the Israeli Ministry of Transport
 * open registry (data.gov.il). It only covers vehicles registered in Israel (numeric plates), so a
 * plate that is not found says nothing and is never a reason to refuse a driver. The result can only
 * ADD risk (a registered car whose year or expiry differs from what was typed), never remove it.
 * The registry holds no owner name, so nothing here has anything to do with who owns the car.
 * Source to credit in the report: data.gov.il, Israeli Ministry of Transport.
 */
@Service
public class VehicleRegistryClient {

    private static final Logger log = LoggerFactory.getLogger(VehicleRegistryClient.class);
    private static final String RESOURCE_ID = "053cea08-09bc-40ec-8f7a-156f0677aff3";
    private static final Pattern NUMERIC_PLATE = Pattern.compile("^\\d{5,8}$");
    private static final Pattern YEAR = Pattern.compile("\"shnat_yitzur\"\\s*:\\s*(\\d{4})");
    private static final Pattern VALID_UNTIL = Pattern.compile("\"tokef_dt\"\\s*:\\s*\"(\\d{4}-\\d{2}-\\d{2})");

    /** year and validUntil can be null when the registry does not have them */
    public record Info(Integer year, LocalDate validUntil) {
    }

    private final boolean enabled;
    private final String url;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public VehicleRegistryClient(
            @Value("${app.verification.registry-check:true}") boolean enabled,
            @Value("${app.verification.registry-url:https://data.gov.il/api/3/action/datastore_search}") String url) {
        this.enabled = enabled;
        this.url = url;
    }

    /** empty = not looked up, not found, or the service did not answer. All three mean "no signal". */
    public Optional<Info> lookup(String plate) {
        if (!enabled || plate == null || !NUMERIC_PLATE.matcher(plate).matches()) return Optional.empty();
        try {
            String filters = URLEncoder.encode("{\"mispar_rechev\":" + plate + "}", StandardCharsets.UTF_8);
            URI uri = URI.create(url + "?resource_id=" + RESOURCE_ID + "&limit=1&filters=" + filters);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(5))
                    .header("Accept", "application/json")
                    .GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                log.warn("Vehicle registry answered {}", response.statusCode());
                return Optional.empty();
            }
            String body = response.body();
            // a record for exactly this plate must be in the answer
            if (!Pattern.compile("\"mispar_rechev\"\\s*:\\s*" + plate + "\\b").matcher(body).find()) {
                return Optional.empty();
            }
            Integer year = null;
            Matcher m = YEAR.matcher(body);
            if (m.find()) year = Integer.valueOf(m.group(1));
            LocalDate until = null;
            m = VALID_UNTIL.matcher(body);
            if (m.find()) {
                try {
                    until = LocalDate.parse(m.group(1));
                } catch (DateTimeParseException ignored) {
                    // leave null
                }
            }
            return Optional.of(new Info(year, until));
        } catch (java.io.IOException e) {
            log.warn("Vehicle registry is not reachable: {}", e.getMessage());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }
}