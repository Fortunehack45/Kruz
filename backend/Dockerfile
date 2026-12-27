FROM node:22-slim
WORKDIR /app
COPY package.json package-lock.json* ./
RUN npm ci --omit=dev
COPY wasm ./wasm
COPY assets ./assets
COPY fonts ./fonts
COPY src ./src
ENV NODE_ENV=production
ENV PORT=8080
USER node
EXPOSE 8080
CMD ["node", "src/server.mjs"]
