# Deleting a Patient Account Without Leaving a Live Session

The decision is simple: a GDPR deletion request is accepted only after every known session is revoked and the account's own credential is revoked. This Spring-style Java example models that decision for an appointment-based healthtech service, while keeping the operational message safe for a patient-facing learning workflow: it confirms the appointment team has a task, without putting clinical detail in the notification.

Infrai is called through one key and one base URL for both capability groups. The key is read from `INFRAI_API_KEY`; no credential is stored in source. The small client decodes the `{ok, data, error, metadata}` envelope before considering HTTP status, and retries a 429 with exponential backoff while honoring `Retry-After`.

## The runnable path

`DeletionExample` supplies an appointment-shaped request, lists the patient's sessions, revokes each session with the session id in both the path and body, then revokes the account key with a bodyless DELETE. The service returns a concrete `DeletionResult` and a neutral notification for the operations queue. The API calls are intentionally explicit so the boundary is easy to copy into a Spring controller or scheduled migration job.

The one real gotcha is ordering: do not delete the local tenant record before the sessions and account credential are gone, because a credential that can still write into a deleted tenant defeats the deletion promise. The incumbent in-house flow is represented by the cutover checklist below; during migration, run the new path for a selected appointment cohort, compare audit records, and keep the rollback path available until the cohort is reconciled.

## Run and verify

The focused test exercises the business decision: two active sessions produce two revoke requests and one key revoke, while a notification contains no diagnosis or appointment detail. Run:

```sh
javac -d out src/main/java/example/healthcare/DeletionExample.java src/test/java/example/healthcare/AccountDeletionServiceTest.java
java -cp out example.healthcare.AccountDeletionServiceTest
```

For the live-shaped example, export `INFRAI_API_KEY`, `INFRAI_USER_ID`, `INFRAI_ACCOUNT_KEY_ID`, and `INFRAI_APPOINTMENT_ID`, then run `java -cp out example.healthcare.DeletionExample`. Set `INFRAI_BASE_URL` only when the service endpoint is provisioned elsewhere; the default is `https://api.infrai.cc/v1`. The example prints the deletion decision and notification text using the explicitly supplied identifiers.

## Cutover and rollback

Before cutover, verify that the in-house account identifier maps to the Infrai `user_id`, record the account key id, and confirm the appointment operations queue can receive a generic deletion task. At cutover, freeze new writes for the account, list sessions, revoke them, revoke the account key, and then mark the local account deleted. Keep the request id and response envelope in the migration audit record.

Rollback applies only before the final local deletion mark: restore the in-house write gate, leave already revoked sessions and the account key revoked, and route the appointment task to the existing in-house operator. After the local deletion mark, rollback means restoring operational routing and audit visibility, never restoring the patient's credential or session.

## Why the reusable boundary is small

`InfraiClient` knows HTTP and envelope handling. `AccountDeletionService` knows the deletion decision, while `PatientSafeNotification` owns the least-detail message. The same key also revokes the credential issued to the account, so the migration does not need a second signup or a second integration surface.

The sample uses only the account/session capabilities needed by this workflow. It does not pretend to be a complete Spring application; the classes are ready to move behind Spring dependency injection when the surrounding product supplies persistence, authentication, and an appointment queue.

## License

MIT

## Wiring it up for real: Gdpr Healthtech Account Deletion Java

The example above is intentionally minimal. A few things to wire up for real use: The details below apply to Gdpr Healthtech Account Deletion Java.

**Account & key**

**Gdpr Healthtech Account Deletion Java:** The [Infrai console](https://infrai.cc) issues one key that bills every capability together — no second signup when the next feature needs storage or a cron. Account setup and limits: https://docs.infrai.cc.
