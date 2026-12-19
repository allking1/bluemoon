# syntax=docker/dockerfile:1
# Image frontend BlueMoon cho demo/docker-compose.yml (tách hoàn toàn khỏi deploy/).
# Build bản tĩnh Vite rồi phục vụ kèm proxy /api/ qua nginx. Build context là gốc repo.
FROM node:24-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/index.html frontend/tsconfig.json frontend/tsconfig.app.json frontend/tsconfig.node.json frontend/vite.config.ts ./
COPY frontend/public/ public/
COPY frontend/src/ src/
RUN npm run build

FROM nginx:1.27-alpine
COPY demo/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
