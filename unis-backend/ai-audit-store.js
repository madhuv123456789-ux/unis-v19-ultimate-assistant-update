const fs = require('node:fs');
const path = require('node:path');
const { DatabaseSync } = require('node:sqlite');

const RETENTION_DAYS = 30;
const configuredPath = String(process.env.AI_AUDIT_DB_PATH || 'data/ai_audit.sqlite').trim();
const databasePath = path.isAbsolute(configuredPath)
  ? configuredPath
  : path.resolve(__dirname, configuredPath);
fs.mkdirSync(path.dirname(databasePath), { recursive: true });

const database = new DatabaseSync(databasePath);
database.exec(`
  PRAGMA journal_mode = WAL;
  PRAGMA synchronous = NORMAL;
  PRAGMA busy_timeout = 5000;
  CREATE TABLE IF NOT EXISTS ai_request_audit (
    id TEXT PRIMARY KEY,
    created_at TEXT NOT NULL,
    completed_at TEXT,
    duration_ms INTEGER,
    method TEXT NOT NULL,
    path TEXT NOT NULL,
    request_json TEXT NOT NULL,
    response_status INTEGER,
    response_json TEXT
  );
  CREATE INDEX IF NOT EXISTS ai_request_audit_created_at
    ON ai_request_audit(created_at DESC);
`);

const insertRequestStatement = database.prepare(`
  INSERT INTO ai_request_audit (id, created_at, method, path, request_json)
  VALUES (?, ?, ?, ?, ?)
`);
const updateResponseStatement = database.prepare(`
  UPDATE ai_request_audit
  SET completed_at = ?, duration_ms = ?, response_status = ?, response_json = ?
  WHERE id = ?
`);

function purgeExpiredRequests() {
  return database.prepare(`
    DELETE FROM ai_request_audit
    WHERE julianday(created_at) < julianday('now', ?)
  `).run(`-${RETENTION_DAYS} days`).changes;
}

function startRequest({ id, createdAt, method, requestPath, request }) {
  insertRequestStatement.run(
    id,
    createdAt,
    method,
    requestPath,
    JSON.stringify(request)
  );
}

function completeRequest({ id, completedAt, durationMs, status, response }) {
  const result = updateResponseStatement.run(
    completedAt,
    durationMs,
    status,
    JSON.stringify(response),
    id
  );
  if (result.changes !== 1) {
    throw new Error(`AI audit record ${id} was not updated`);
  }
}

function listRequests({ limit = 50, before = '' } = {}) {
  if (before) {
    return database.prepare(`
      SELECT id, created_at AS createdAt, completed_at AS completedAt,
        duration_ms AS durationMs, method, path, request_json AS request,
        response_status AS responseStatus, response_json AS response
      FROM ai_request_audit
      WHERE created_at < ?
      ORDER BY created_at DESC, id DESC
      LIMIT ?
    `).all(before, limit).map(parseRecord);
  }
  return database.prepare(`
    SELECT id, created_at AS createdAt, completed_at AS completedAt,
      duration_ms AS durationMs, method, path, request_json AS request,
      response_status AS responseStatus, response_json AS response
    FROM ai_request_audit
    ORDER BY created_at DESC, id DESC
    LIMIT ?
  `).all(limit).map(parseRecord);
}

function parseRecord(record) {
  return {
    ...record,
    request: JSON.parse(record.request),
    response: record.response === null ? null : JSON.parse(record.response)
  };
}

function close() {
  database.close();
}

module.exports = {
  RETENTION_DAYS,
  databasePath,
  startRequest,
  completeRequest,
  listRequests,
  purgeExpiredRequests,
  close
};
