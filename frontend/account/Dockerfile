FROM node:24-alpine AS build
WORKDIR /web
COPY package.json pnpm-lock.yaml ./
RUN corepack enable && pnpm install --frozen-lockfile
COPY . .
RUN pnpm --dir account build
FROM nginx:1.28-alpine
COPY --from=build /web/account/dist /usr/share/nginx/html
COPY account/nginx.conf /etc/nginx/conf.d/default.conf
HEALTHCHECK --interval=15s CMD wget -q -O /dev/null http://localhost/health || exit 1
