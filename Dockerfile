FROM node:22-slim
WORKDIR /app
COPY backend/package.json backend/package-lock.json* ./
RUN npm ci --omit=dev
COPY backend/wasm ./wasm
COPY backend/assets ./assets
COPY backend/fonts ./fonts
COPY backend/src ./src
ENV NODE_ENV=production
ENV PORT=8080
USER node
EXPOSE 8080
CMD ["node", "src/server.mjs"]
