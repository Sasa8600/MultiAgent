FROM node:26-alpine
WORKDIR /app
COPY server.js .
USER node
EXPOSE 8089
HEALTHCHECK CMD wget -qO- http://localhost:8089/health || exit 1
CMD ["node", "server.js"]
