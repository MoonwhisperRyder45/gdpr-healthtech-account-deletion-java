package example.healthcare;

import java.net.http.HttpClient;
import java.util.List;

public class AccountDeletionServiceTest {
    public static void main(String[] args) throws Exception {
        RecordingClient client = new RecordingClient();
        DeletionExample.AccountDeletionService service = new DeletionExample.AccountDeletionService(client);
        DeletionExample.DeletionResult result = service.delete(
                new DeletionExample.DeletionRequest("patient-42", "key-17", "appointment-884"));
        check(result.revokedSessions() == 2, "all sessions are revoked");
        check(result.keyRevoked(), "account credential is revoked");
        check(client.actions.equals(List.of("list:patient-42", "session:s-1", "session:s-2", "key:key-17")), "ordering is explicit");
        check(!DeletionExample.PatientSafeNotification.forResult(result).contains("diagnosis"), "notification is patient-safe");
        System.out.println("PASS account deletion decision");
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    static final class RecordingClient extends DeletionExample.InfraiClient {
        final java.util.ArrayList<String> actions = new java.util.ArrayList<>();
        RecordingClient() { super("https://api.infrai.cc/v1", "test-key", HttpClient.newHttpClient()); }
        @Override java.util.List<String> listSessionIds(String userId) { actions.add("list:" + userId); return List.of("s-1", "s-2"); }
        @Override void revokeSession(String id) { actions.add("session:" + id); }
        @Override void revokeAccountKey(String id) { actions.add("key:" + id); }
    }
}
