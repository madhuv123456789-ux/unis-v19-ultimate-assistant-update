FROM node:22-slim

ENV NODE_ENV=production \
    PORT=8080 \
    BIND_HOST=0.0.0.0

WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --omit=dev && npm cache clean --force

COPY --chown=node:node . .
RUN mkdir -p /app/data && chown node:node /app/data
USER node

EXPOSE 8080
CMD ["node", "server.js"]
