# 只装运行需要的东西；build/app 是解压后的 Han1meViewer-web.zip，编译在 CI 里完成（见 .github/workflows/web.yml）。
FROM node:24-bookworm-slim
WORKDIR /app
COPY build/app .
ENV HOST=0.0.0.0 PORT=8080
USER node
EXPOSE 8080
CMD ["node", "server.mjs"]
