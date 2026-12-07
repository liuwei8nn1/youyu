# C 端商城：Vite 构建后交给 nginx 托管，/api 反向代理到网关
# 构建：docker build -t youyu-mall .（在 youyu-web/youyu-mall 目录执行）

FROM node:22-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .

# 签名客户端标识：演示默认与 mall dev 配置一致；生产改成真实值
ARG VITE_APP_SIGN_APP_ID=web-app
ARG VITE_APP_SIGN_SECRET=web-secret-key
ENV VITE_APP_SIGN_APP_ID=$VITE_APP_SIGN_APP_ID
ENV VITE_APP_SIGN_SECRET=$VITE_APP_SIGN_SECRET

RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
