# FlowPilot sync API

This optional Fastify service accepts remote webhook events into a PostgreSQL
queue and stores encrypted-transport JSON backups. Render can provision the web
service and PostgreSQL instance from `render.yaml`; the plan and availability of
free instances depend on the provider's current offering.

## Deploy and configure

1. Deploy this folder using Render's Blueprint flow and keep the generated
   `AUTOMATION_WEBHOOK_TOKEN` and `BACKUP_API_KEY` private.
2. Set the Android Webhook trigger's API base URL to the deployed HTTPS origin
   and its token to `AUTOMATION_WEBHOOK_TOKEN`.
3. Send events with `POST /v1/hooks` and a JSON request body, using
   `Authorization: Bearer {AUTOMATION_WEBHOOK_TOKEN}`. The app
   polls the queue at a 15-minute WorkManager interval and acknowledges an event
   after a successful local flow execution.
4. Backups can be stored with `PUT /v1/backups/{taskId}` and restored/listed
   with `GET /v1/backups`, using `Authorization: Bearer {BACKUP_API_KEY}`.

The poller fetches `GET /v1/hooks/pending` and acknowledges with
`POST /v1/hooks/{eventId}/ack`, using the same bearer token. Backups are
transferred over TLS and stored as JSON; they are not app-level encrypted.

The service requires `DATABASE_URL`, `AUTOMATION_WEBHOOK_TOKEN`, and
`BACKUP_API_KEY`; it creates its tables on startup. Keep the service behind
HTTPS, rotate generated secrets if exposed, and do not place backup keys in a
public repository. Set `PGSSL=true` for database providers that require TLS;
certificate verification stays enabled.
