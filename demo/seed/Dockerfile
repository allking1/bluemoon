# syntax=docker/dockerfile:1
FROM node:24-alpine
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev
COPY seed.mjs ./
COPY lib/ ./lib/
USER node
CMD ["node", "seed.mjs"]
