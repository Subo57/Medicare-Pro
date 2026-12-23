FROM node:20-alpine
WORKDIR /app
RUN addgroup -S app && adduser -S app -G app
COPY --chown=app:app package.json server.js ./
COPY --chown=app:app public ./public
RUN mkdir -p /app/data && chown -R app:app /app/data
USER app
ENV NODE_ENV=production
ENV PORT=8080
ENV DATA_FILE=/app/data/medicare-db.json
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:'+(process.env.PORT||8080)+'/healthz').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"
CMD ["node", "server.js"]
