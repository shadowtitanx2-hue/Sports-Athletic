# Stage 1: Build stage
FROM node:22-alpine AS builder

WORKDIR /app

# Copy package manifests and lockfile for reproducible dependency installation
COPY package.json package-lock.json ./

# Install all dependencies (including devDependencies for tsc)
RUN npm ci

# Copy source code and configuration
COPY tsconfig.json ./
COPY src/ ./src/

# Compile TypeScript to JavaScript in dist/
RUN npm run build

# Stage 2: Production runtime stage
FROM node:22-alpine AS runner

WORKDIR /app

ENV NODE_ENV=production
ENV PORT=8080

# Create app directory and set ownership to non-root user (node user exists in alpine)
RUN chown -R node:node /app

USER node

# Copy package manifests and install production dependencies only
COPY --chown=node:node package.json package-lock.json ./
RUN npm ci --omit=dev && npm cache clean --force

# Copy compiled production code from builder stage
COPY --chown=node:node --from=builder /app/dist ./dist

# Copy SQL migrations so manual one-off migration runs work from inside the container
COPY --chown=node:node --from=builder /app/src/db/migrations ./dist/db/migrations

# Expose port (Render overrides PORT at runtime, e.g. 10000)
EXPOSE 8080

# Health check
HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
  CMD wget --no-verbose --tries=1 http://localhost:${PORT:-8080}/api/v1/health || exit 1

# Start server using exec form so SIGTERM/SIGINT are handled properly by Node.js PID 1
CMD ["node", "dist/server.js"]
