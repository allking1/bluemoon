# syntax=docker/dockerfile:1
# Image frontend BlueMoon cho deploy/docker-compose.yml: build bản tĩnh rồi phục vụ bằng nginx.
# Không proxy /api: nginx công khai (service proxy) lo việc đó. Build context là gốc repo.
FROM node:24-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/index.html frontend/tsconfig.json frontend/tsconfig.app.json frontend/tsconfig.node.json frontend/vite.config.ts ./
COPY frontend/public/ public/
COPY frontend/src/ src/
RUN npm run build

FROM nginx:1.27-alpine
COPY deploy/nginx/frontend.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
