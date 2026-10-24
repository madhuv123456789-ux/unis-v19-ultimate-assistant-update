const http = require('http');
const { app, attachRealtimeChat, validateConfiguration } = require('../unis-backend/server');

const PORT = Number(process.env.PORT || 8080);
const BIND_HOST = String(process.env.BIND_HOST || '127.0.0.1').trim();

if (require.main === module) {
  try {
    validateConfiguration();
  } catch (error) {
    console.error('UNIS API server configuration error:', error.message);
    process.exit(1);
  }

  const server = http.createServer(app);
  attachRealtimeChat(server);
  server.listen(PORT, BIND_HOST, () => {
    console.log(`UNIS API server listening on ${BIND_HOST}:${PORT}`);
  });

  const shutdown = signal => {
    console.log(`Received ${signal}; closing UNIS API server`);
    server.close(() => process.exit(0));
  };
  process.once('SIGINT', () => shutdown('SIGINT'));
  process.once('SIGTERM', () => shutdown('SIGTERM'));
}

module.exports = { app, attachRealtimeChat };