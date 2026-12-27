---
description: GitHub Secrets 네이밍 규칙과 발급, 교체 절차
---

# Secret Convention

배포에 쓰이는 값은 GitHub Secrets에 두고, CD 워크플로의 deploy 잡이 `infra/secret/application-secret.yml` 틀에
`microsoft/variable-substitution`으로 채워 서버의 `secret/application-{profile}.yml`로 둔다. 컨테이너는 `secret/`을 `/etc/gravit`에
읽기 전용으로 마운트하고(`SPRING_CONFIG_ADDITIONAL_LOCATION=file:/etc/gravit/`), 이 파일이 JAR 안 `application-{profile}.yml`의
`${...}` 자리값을 덮어쓴다. 이미지에는 시크릿이 들어가지 않는다.
이 문서는 그 시크릿을 어떻게 주입하고, 이름을 어떻게 짓고, 어떻게 교체하는지를 정한다.

## 주입 규칙

- build 잡은 Docker Hub 로그인 정보(`DOCKER_HUB_USERNAME`, `DOCKER_HUB_PASSWORD`) 외의 시크릿을 참조하지 않는다.
  이미지는 공개 여부와 상관없이 시크릿이 없는 상태여야 한다
- 시크릿을 추가할 때
  1. `application-{profile}.yml`에 `${...}` 자리를 둔다
  2. `infra/secret/application-secret.yml`에 같은 키를 같은 자리값으로 둔다
  3. cd-dev.yml, cd-prod.yml deploy 잡의 `시크릿 설정 파일 생성` 단계 `env`에 키와 시크릿을 짝지어 넣는다
  4. 시크릿을 등록한 뒤 머지한다
- 틀에 키가 빠지면 그 값은 JAR 안 자리값으로 남아 기동이 실패한다. 반대로 `env`에만 있고 틀에 없으면 주입되지 않는다
- Firebase 서비스 계정 키는 deploy 잡이 `secret/firebase_service_key.json`으로 두고, 앱은 `firebase.config.path`
  (`file:/etc/gravit/firebase_service_key.json`)로 읽는다. 로컬 설정은 `classpath:firebase/firebase_service_key.json`처럼
  `classpath:` 접두사를 붙인다. 접두사가 없으면 클래스패스에서 찾지 않아 기동이 실패한다
- GitHub Secrets 값을 바꾼 뒤에는 재배포해야 서버 파일이 바뀐다. dev는 최근 `테스트 서버 CD` 실행을 Re-run,
  prod는 `프로덕션 서버 CD`를 `workflow_dispatch`로 현재 버전 태그를 넣어 실행한다
- Docker Hub 자격 증명은 둘로 나눈다
  - `DOCKER_HUB_PASSWORD`: CI build 잡의 이미지 push 전용
  - `DOCKER_HUB_PULL_TOKEN`: 읽기 전용(Read-only) Personal access token. 서버 pull과 롤백 태그 확인 전용.
    서버는 공용이므로 배포 디렉터리의 `.docker`에 로그인했다가 pull 후 로그아웃한다

## 네이밍 규칙

- 환경에 따라 **값이 달라야 하는** 시크릿은 `DEV_`, `PROD_` 접두사를 붙인다
- 환경과 무관하게 같은 값을 쓰는 시크릿만 접두사 없이 쓴다
- 접두사 없는 이름을 두 워크플로가 함께 참조하고 있다면, 그것은 "환경 간 공유"라는 뜻이다.
  공유해도 되는 값인지 확인하고, 아니면 접두사를 붙여 분리하라

## 현재 분리 상태

### 환경별로 분리된 값

| 시크릿 | dev | prod |
|---|---|---|
| JWT 서명 키 | `DEV_JWT_SECRET` | `PROD_JWT_SECRET` |
| Redis 비밀번호 (앱과 compose가 함께 쓴다) | `DEV_REDIS_PASSWORD` | `PROD_REDIS_PASSWORD` |
| DB 접속 URL | `POSTGRESQL_DEV_URL` | `POSTGRESQL_URL` |
| 면접 음성 버킷 | `DEV_S3_INTERVIEW_AUDIO_BUCKET` | `PROD_S3_INTERVIEW_AUDIO_BUCKET` |
| S3 액세스 키 | `DEV_S3_ACCESS_KEY` | `PROD_S3_ACCESS_KEY` |
| S3 시크릿 키 | `DEV_S3_SECRET_KEY` | `PROD_S3_SECRET_KEY` |
| Apple refresh_token 암호화 키 | `DEV_APPLE_TOKEN_ENCRYPTION_KEY` | `PROD_APPLE_TOKEN_ENCRYPTION_KEY` |
| 디스코드 애플리케이션 공개키 | `DEV_DISCORD_PUBLIC_KEY` | `PROD_DISCORD_PUBLIC_KEY` |
| 디스코드 지표 리포트 웹훅 URL | `DEV_DISCORD_REPORT_WEBHOOK_URL` | `PROD_DISCORD_REPORT_WEBHOOK_URL` |
| 디스코드 봇 토큰 (커맨드 등록 전용) | `DEV_DISCORD_BOT_TOKEN` | `PROD_DISCORD_BOT_TOKEN` |
| 디스코드 애플리케이션 id (커맨드 등록 전용) | `DEV_DISCORD_APPLICATION_ID` | `PROD_DISCORD_APPLICATION_ID` |
| 디스코드 서버(길드) id (커맨드 등록 전용) | `DEV_DISCORD_GUILD_ID` | `PROD_DISCORD_GUILD_ID` |
| Firebase 서비스 계정 키 | `DEV_FIREBASE_SERVICE_ACCOUNT` | `FIREBASE_SERVICE_ACCOUNT` |

Firebase는 공용 계정 프로젝트로 옮기는 중이라 dev만 새 프로젝트를 쓴다. prod는 안드로이드 새 버전 배포 후 새 키를 `PROD_FIREBASE_SERVICE_ACCOUNT`로 등록해 전환한다(#681).
먼저 바꾸면 업데이트하지 않은 안드로이드 사용자의 푸시가 끊긴다.

### 아직 분리되지 않은 값

아래는 dev와 prod가 같은 시크릿을 참조한다. 분리는 #467에서 다룬다.

- OAuth 클라이언트: `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET`, `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET`, `KAKAO_NATIVE_APP_KEY`
  - `GOOGLE_CLIENT_ID`, `KAKAO_NATIVE_APP_KEY`는 앱 id_token 검증 설정 `oauth.android.*`와 `oauth.ios.*`에 함께 주입한다. 두 앱이 같은 값(Google은 웹 client ID, Kakao는 앱 키)으로 검증되기 때문이다.
    iOS 값이 달라지면 iOS용 시크릿을 새로 만들고 CD 워크플로의 `oauth.ios.*` 주입 줄만 바꾼다. `oauth.ios.*`가 비어 있으면 서버가 기동을 거부한다
- 어드민 화이트리스트: `ADMIN_BOOTSTRAP_EMAILS`
- DB 계정: `POSTGRESQL_USERNAME`, `POSTGRESQL_PASSWORD`
- 메일: `STMP_PASSWORD`

### 의도적으로 공유하는 값

- LLM 게이트웨이 키: `LITELLM_MASTER_KEY`. dev와 prod가 같은 서버의 LiteLLM 게이트웨이(`llm-net` 네트워크 상 `litellm-gw`)를 함께 쓰므로 값이 하나다.
  `spring.ai.openai.api-key`에 주입되며, 비어 있으면 Spring AI 스타터가 기동 자체를 거부하니 워크플로 머지 전에 반드시 등록하라.
- Apple 로그인: `APPLE_TEAM_ID`, `APPLE_CLIENT_ID`, `APPLE_IOS_BUNDLE_ID`, `APPLE_KEY_ID`, `APPLE_PRIVATE_KEY`. Apple Developer 계정 하나에서 발급한 값이고,
  웹 Services ID 하나에 dev, prod 도메인을 모두 등록했으므로 값이 하나다. `APPLE_PRIVATE_KEY`는 .p8에서 BEGIN/END 줄과 줄바꿈을 제거한 한 줄 본문이다.
  .p8은 한 번만 내려받을 수 있으니 원본을 별도로 보관하라.
  `APPLE_IOS_BUNDLE_ID`는 iOS 앱의 App ID(Bundle ID)다. dev와 prod가 같은 앱 빌드를 쓰므로 값이 하나이며, dev 전용 Bundle ID가 생기면 그때 `DEV_`, `PROD_`로 분리한다.
  비어 있으면 `AppleClientSecretGenerator`가 기동을 거부하니 워크플로 머지 전에 반드시 등록하라.

`DEV_GOOGLE_REDIRECT_URI`, `GOOGLE_REDIRECT_URI` 등 redirect-uri 계열 6종은 워크플로가 주입하지만
런타임에서 참조하지 않는다. 실제 redirect_uri는 요청의 `dest` 파라미터로 결정된다. 이 역시 #467 범위다.

## 디스코드 지표 리포트 설정 절차

dev와 prod는 디스코드 애플리케이션을 따로 만든다. 애플리케이션 하나에 Interactions Endpoint URL을 하나만 둘 수 있기 때문이다.

1. Discord Developer Portal에서 환경별 애플리케이션을 만들고, General Information의 Public Key를 `{DEV|PROD}_DISCORD_PUBLIC_KEY`로 등록한다
2. 리포트 채널에 웹훅을 만들어 URL을 `{DEV|PROD}_DISCORD_REPORT_WEBHOOK_URL`로 등록한다
3. 봇을 `applications.commands` 범위로 팀 디스코드 서버에 초대한다. Bot 탭의 토큰을 `{DEV|PROD}_DISCORD_BOT_TOKEN`, 애플리케이션 id와 서버 id를 `{DEV|PROD}_DISCORD_APPLICATION_ID`, `{DEV|PROD}_DISCORD_GUILD_ID`로 등록한다
4. `/현황`을 허용할 채널 id와 역할 id를 `application-{profile}.yml`의 `discord.allowed-channel-ids`, `discord.allowed-role-ids`에 적는다. 비밀 값이 아니라 yml에 그대로 둔다
5. 배포 후 애플리케이션의 Interactions Endpoint URL에 `https://{도메인}/api/v1/discord/interactions`를 저장한다. 디스코드가 PING과 잘못된 서명을 보내 응답을 검증하므로 배포가 먼저다
6. `디스코드 슬래시 커맨드 등록` 워크플로를 `workflow_dispatch`로 한 번 실행한다. 이후에는 `infra/discord/commands.json`이 바뀐 채 dev, main에 머지되면 자동으로 다시 등록된다

7. 정기 리포트 AI 요약은 LiteLLM의 `ops-analyst` 별칭을 부른다. 별칭과 모델 키는 비공개 저장소 `Team-Gravit/gravit-llm-gateway`가 관리한다
   - 별칭은 그 저장소의 `litellm_config.yaml` `model_list`에 있다. main에 머지되면 배포 워크플로가 앱센터 서버에 설정을 반영하고 LiteLLM을 다시 만든다
   - Groq 키(`GROQ_API_KEY`)는 그 저장소의 GitHub Secrets에 둔다. 배포 때 서버 LiteLLM `.env`에 써 넣는다. 이 저장소의 GitHub Secrets와 서버 설정에는 넣지 않는다. 서버는 기존 `LITELLM_MASTER_KEY`로 별칭만 부른다
   - 별칭이 없거나 Groq 호출이 실패해도 리포트는 AI 요약 없이 나간다

- 봇 토큰, 애플리케이션 id, 서버 id는 커맨드 등록 워크플로만 쓴다. CD 워크플로와 서버 설정에는 넣지 않는다
- `discord.interaction-enabled`가 켜져 있는데 공개키가 비어 있거나 형식이 틀리면 서버가 기동을 거부한다. 공개키를 먼저 등록하고 머지하라
- 웹훅 URL에는 토큰이 들어 있다. 유출되면 디스코드에서 웹훅을 지우고 새로 만들어 시크릿을 교체한다

## JWT 시크릿 교체 절차

1. 새 값을 생성한다. HS256 대칭키이므로 최소 32바이트 이상의 무작위 문자열을 쓴다
   ```bash
   openssl rand -base64 48
   ```
2. GitHub 저장소 Settings > Secrets and variables > Actions 에서 새 이름으로 등록한다
3. CD 워크플로의 `jwt.secret` 참조를 새 이름으로 바꾼다
4. 배포한다. dev는 `dev` 브랜치 push, prod는 Release 발행이 트리거다
5. 배포된 서버가 정상 동작하는 것을 확인한 뒤 구 시크릿을 삭제한다

> **경고**: JWT 서명 키를 교체하면 그 환경에서 이미 발급된 액세스 토큰과 리프레시 토큰이 전부 무효가 된다.
> Redis에 저장된 리프레시 토큰도 구 키로 서명되어 있어 재발급에 쓸 수 없다.
> prod에서 교체하면 **전체 사용자가 로그아웃**되므로, 교체가 꼭 필요한 상황인지 먼저 판단하라.

> 워크플로 머지와 시크릿 등록의 순서가 어긋나면 `jwt.secret`이 빈 값으로 주입된다.
> 등록을 먼저 하고 워크플로를 머지하라.
