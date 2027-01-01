# 只装运行需要的东西；build/app 是解压后的 Han1meViewer-web.zip，编译在 CI 里完成（见 .github/workflows/web.yml）。
# 在构建机的架构上准备好属于 node 用户的空目录，这样出 arm64 镜像时不用模拟运行。
FROM --platform=$BUILDPLATFORM node:24-bookworm-slim AS data
RUN mkdir /data

FROM node:24-bookworm-slim
WORKDIR /app
COPY build/app .
COPY --from=data --chown=node:node /data /data
ENV HOST=0.0.0.0 PORT=8080 DATA_DIR=/data
USER node
VOLUME /data
EXPOSE 8080
CMD ["node", "server.mjs"]
