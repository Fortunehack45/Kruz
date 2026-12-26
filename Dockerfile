FROM node:22-alpine
WORKDIR /app
COPY backend/package.json ./
COPY backend/wasm ./wasm
COPY backend/src ./src
ENV NODE_ENV=production
ENV PORT=8080
USER node
EXPOSE 8080
CMD ["node", "src/server.mjs"]
