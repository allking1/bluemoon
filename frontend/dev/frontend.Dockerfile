# syntax=docker/dockerfile:1
# CHỈ DÙNG CHO DEV/DEMO: build bản tĩnh BlueMoon Web và phục vụ qua Nginx,
# chuyển tiếp /api sang container backend trong mạng nội bộ Docker Compose.
# Không phải cấu hình triển khai production (triển khai thuộc BM-020). Build context là frontend/.
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY index.html tsconfig.json tsconfig.app.json tsconfig.node.json vite.config.ts ./
COPY dev/mock/ dev/mock/
COPY public/ public/
COPY src/ src/
RUN npm run build

FROM nginx:1.27-alpine
COPY dev/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
