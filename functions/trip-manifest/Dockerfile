FROM ghcr.io/openfaas/classic-watchdog:0.3.6 AS watchdog
FROM node:24-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /home/app
COPY --from=watchdog /fwatchdog /usr/bin/fwatchdog
COPY handler.mjs .
ENV fprocess="node /home/app/handler.mjs" \
    content_type="application/json" \
    read_timeout="20s" \
    write_timeout="20s" \
    exec_timeout="15s" \
    cgi_headers="true"
USER app
EXPOSE 8080
HEALTHCHECK --interval=15s CMD wget -q -O /dev/null http://localhost:8080/_/health || exit 1
CMD ["fwatchdog"]
