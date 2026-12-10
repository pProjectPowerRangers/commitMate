#!/bin/sh
# certbot 컨테이너가 인증서를 갱신해도 Nginx는 다시 읽기 전까지 예전 인증서를 쓴다.
# 6시간마다 설정을 다시 읽게 한다 (reload는 접속을 끊지 않음)
(
  while :; do
    sleep 21600
    nginx -s reload
  done
) &
