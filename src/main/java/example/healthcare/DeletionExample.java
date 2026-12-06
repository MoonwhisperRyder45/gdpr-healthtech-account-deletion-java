package example.healthcare;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class DeletionExample {
    public static void main(String[] args) throws Exception {
        String key = System.getenv("INFRAI_API_KEY");
        if (key == null || key.isBlank()) {
            System.out.println("Set INFRAI_API_KEY to run the live-shaped example.");
            return;
        }
        String baseUrl = System.getenv().getOrDefault("INFRAI_BASE_URL", "https://api.infrai.cc/v1");
        String userId = requiredEnvironment("INFRAI_USER_ID");
        String accountKeyId = requiredEnvironment("INFRAI_ACCOUNT_KEY_ID");
        String appointmentId = requiredEnvironment("INFRAI_APPOINTMENT_ID");
        InfraiClient client = new InfraiClient(baseUrl, key, HttpClient.newHttpClient());
        AccountDeletionService service = new AccountDeletionService(client);
        DeletionResult result = service.delete(new DeletionRequest(userId, accountKeyId, appointmentId));
        System.out.println(result);
        System.out.println(PatientSafeNotification.forResult(result));
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Set " + name + " to run the example.");
        return value;
    }

    static record DeletionRequest(String userId, String accountKeyId, String appointmentId) {}
    static record DeletionResult(String userId, int revokedSessions, boolean keyRevoked, String appointmentId) {}

    static final class AccountDeletionService {
        private final InfraiClient client;
        AccountDeletionService(InfraiClient client) { this.client = client; }

        DeletionResult delete(DeletionRequest request) throws IOException, InterruptedException {
            List<String> sessions = client.listSessionIds(request.userId());
            for (String sessionId : sessions) client.revokeSession(sessionId);
            client.revokeAccountKey(request.accountKeyId());
            return new DeletionResult(request.userId(), sessions.size(), true, request.appointmentId());
        }
    }

    static final class PatientSafeNotification {
        static String forResult(DeletionResult result) {
            return "Operations task: account deletion completed for user " + result.userId() + ".";
        }
    }

    static class InfraiClient {
        static final String SESSION_LIST_CAPABILITY = "auth.session.list_for_user";
        private final String baseUrl;
        private final String key;
        private final HttpClient http;
        InfraiClient(String baseUrl, String key, HttpClient http) {
            this.baseUrl = baseUrl; this.key = key; this.http = http;
        }
        List<String> listSessionIds(String userId) throws IOException, InterruptedException {
            String body = send("GET", "/auth/session/list_for_user/" + userId, "");
            List<String> ids = new ArrayList<>();
            String marker = "\"session_id\":\"";
            int at = 0;
            while ((at = body.indexOf(marker, at)) >= 0) {
                int start = at + marker.length(), end = body.indexOf('"', start);
                if (end < 0) break;
                ids.add(body.substring(start, end)); at = end + 1;
            }
            return ids;
        }
        void revokeSession(String sessionId) throws IOException, InterruptedException {
            send("POST", "/auth/session/revoke/" + sessionId, "{\"session_id\":\"" + sessionId + "\"}");
        }
        void revokeAccountKey(String id) throws IOException, InterruptedException {
            send("DELETE", "/account/keys/revoke/" + id, "");
        }
        private String send(String method, String path, String body) throws IOException, InterruptedException {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body)).build();
            for (int attempt = 0; attempt < 3; attempt++) {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                String envelope = response.body();
                if (response.statusCode() != 429) {
                    if (envelope.contains("\"ok\":false")) throw new IOException("Infrai request rejected: " + envelope);
                    if (response.statusCode() >= 400) throw new IOException("Infrai HTTP response: " + response.statusCode());
                    return envelope;
                }
                Thread.sleep(retryDelayMillis(response, attempt));
            }
            throw new IOException("Retry budget exhausted");
        }

        private long retryDelayMillis(HttpResponse<String> response, int attempt) {
            String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
            if (retryAfter != null) {
                try {
                    return Math.max(0L, Long.parseLong(retryAfter.trim()) * 1000L);
                } catch (NumberFormatException ignored) {
                    try {
                        long delay = ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME)
                                .toInstant().toEpochMilli() - System.currentTimeMillis();
                        return Math.max(0L, delay);
                    } catch (RuntimeException ignoredDate) {
                        // Fall back to the bounded exponential delay for malformed headers.
                    }
                }
            }
            return (long) Math.pow(2, attempt) * 250L;
        }
    }
}
