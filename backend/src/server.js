import Fastify from "fastify";
import pg from "pg";
import { timingSafeEqual } from "node:crypto";

const { Pool } = pg;
const app = Fastify({
  logger: { redact: ["req.headers.authorization"] },
  bodyLimit: 65536,
});
const pool = new Pool({
  connectionString: process.env.DATABASE_URL,
  ssl: process.env.PGSSL === "true" ? { rejectUnauthorized: true } : false,
});
const webhookToken = process.env.AUTOMATION_WEBHOOK_TOKEN ?? "";
const backupKey = process.env.BACKUP_API_KEY ?? "";

function secretMatches(candidate, expected) {
  if (!candidate || !expected) return false;
  const left = Buffer.from(candidate);
  const right = Buffer.from(expected);
  return left.length === right.length && timingSafeEqual(left, right);
}

function requireWebhookToken(request, reply) {
  const authorization = request.headers.authorization ?? "";
  const candidate = authorization.startsWith("Bearer ") ? authorization.slice(7) : "";
  if (!secretMatches(candidate, webhookToken)) {
    reply.code(401).send({ error: "unauthorized" });
    return false;
  }
  return true;
}

function requireBackupKey(request, reply) {
  const authorization = request.headers.authorization ?? "";
  const candidate = authorization.startsWith("Bearer ") ? authorization.slice(7) : "";
  if (!secretMatches(candidate, backupKey)) {
    reply.code(401).send({ error: "unauthorized" });
    return false;
  }
  return true;
}

app.get("/health", async () => ({ status: "ok" }));

app.post("/v1/hooks", async (request, reply) => {
  if (!requireWebhookToken(request, reply)) return;
  const result = await pool.query(
    "INSERT INTO webhook_events (payload) VALUES ($1::jsonb) RETURNING id, created_at",
    [JSON.stringify(request.body ?? {})],
  );
  reply.code(202).send({ id: result.rows[0].id, queuedAt: result.rows[0].created_at });
});

app.get("/v1/hooks/pending", async (request, reply) => {
  if (!requireWebhookToken(request, reply)) return;
  const result = await pool.query(
    "SELECT id, payload FROM webhook_events WHERE acknowledged_at IS NULL ORDER BY created_at LIMIT 100",
  );
  return result.rows;
});

app.post("/v1/hooks/:id/ack", async (request, reply) => {
  if (!requireWebhookToken(request, reply)) return;
  const result = await pool.query(
    "UPDATE webhook_events SET acknowledged_at = now() WHERE id = $1 AND acknowledged_at IS NULL RETURNING id",
    [request.params.id],
  );
  if (result.rowCount === 0) return reply.code(404).send({ error: "event_not_found" });
  return { acknowledged: true };
});

app.put("/v1/backups/:taskId", async (request, reply) => {
  if (!requireBackupKey(request, reply)) return;
  if (!request.body || typeof request.body !== "object" || Array.isArray(request.body)) {
    return reply.code(400).send({ error: "backup_must_be_an_object" });
  }
  await pool.query(
    `INSERT INTO automation_backups (task_id, payload, updated_at)
     VALUES ($1, $2::jsonb, now())
     ON CONFLICT (task_id) DO UPDATE SET payload = EXCLUDED.payload, updated_at = now()`,
    [request.params.taskId, JSON.stringify(request.body)],
  );
  return { saved: true };
});

app.get("/v1/backups", async (request, reply) => {
  if (!requireBackupKey(request, reply)) return;
  const result = await pool.query(
    "SELECT task_id, payload, updated_at FROM automation_backups ORDER BY updated_at DESC LIMIT 500",
  );
  return result.rows;
});

async function start() {
  if (!process.env.DATABASE_URL) throw new Error("DATABASE_URL is required");
  if (!webhookToken) throw new Error("AUTOMATION_WEBHOOK_TOKEN is required");
  if (!backupKey) throw new Error("BACKUP_API_KEY is required");
  await pool.query(`
    CREATE TABLE IF NOT EXISTS webhook_events (
      id bigserial PRIMARY KEY,
      payload jsonb NOT NULL,
      created_at timestamptz NOT NULL DEFAULT now(),
      acknowledged_at timestamptz
    );
    CREATE INDEX IF NOT EXISTS webhook_events_pending_idx
      ON webhook_events (created_at) WHERE acknowledged_at IS NULL;
    CREATE TABLE IF NOT EXISTS automation_backups (
      task_id text PRIMARY KEY,
      payload jsonb NOT NULL,
      updated_at timestamptz NOT NULL DEFAULT now()
    );
  `);
  await app.listen({ host: "0.0.0.0", port: Number(process.env.PORT ?? 3000) });
}

start().catch((error) => {
  app.log.error(error);
  process.exitCode = 1;
});

for (const signal of ["SIGINT", "SIGTERM"]) {
  process.on(signal, async () => {
    await app.close();
    await pool.end();
  });
}
