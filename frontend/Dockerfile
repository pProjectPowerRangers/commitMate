# D-8: 프론트 빌드 결과물을 Nginx가 서빙하고, /api는 백엔드(app)로 넘긴다.
# 1단계: 빌드 (CI와 같은 Node 26)
FROM node:26-alpine AS build
WORKDIR /app

# 의존성 파일을 먼저 복사해 캐시를 살린다 (소스만 바뀌면 npm ci를 건너뜀)
COPY package.json package-lock.json ./
RUN npm ci

COPY . .
# 토스 클라이언트 키 (test_ck_, 브라우저용 공개 키). Vite는 빌드할 때 VITE_ 값을 JS에 넣으므로 빌드 단계에서 받는다
# 시크릿 키(test_sk_)는 여기에 넣지 않는다 (백엔드 app만 TOSS_SECRET_KEY로 받음)
ARG VITE_TOSS_CLIENT_KEY=
ENV VITE_TOSS_CLIENT_KEY=$VITE_TOSS_CLIENT_KEY
RUN npm run build

# 2단계: 실행 (Nginx만)
FROM nginx:stable-alpine

# 설정은 시작할 때 인증서가 있는지 보고 고른다 (40-select-conf.sh)
RUN rm -f /etc/nginx/conf.d/default.conf
COPY nginx/app-locations.conf nginx/proxy-app.conf nginx/http-only.conf.template nginx/https.conf.template /etc/nginx/commitmate/
COPY nginx/40-select-conf.sh nginx/50-reload-loop.sh /docker-entrypoint.d/
RUN chmod +x /docker-entrypoint.d/40-select-conf.sh /docker-entrypoint.d/50-reload-loop.sh

COPY --from=build /app/dist /usr/share/nginx/html
