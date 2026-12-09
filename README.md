# StudyHub Backend

企业级个人学习文档博客与圈子讨论平台的**后端与 AI 服务**。本仓库包含 Java 后端多模块工程、Python FastAPI AI 服务、数据库迁移脚本与架构文档；前端工程不在此仓库中。

## 技术栈

| 层 | 技术 |
|---|---|
| 语言 / 框架 | Java 17 · Spring Boot 3.4 · Maven 多模块 |
| 持久化 | MySQL 8 · MyBatis · Flyway 迁移 |
| 缓存 / 事件 | Redis（认证撤销缓存 + Stream 领域事件） |
| 安全 | Spring Security · JWT 双令牌 · `@PreAuthorize` RBAC |
| 文件存储 | `StorageService` 抽象（当前 `LocalIsolatedStorageService`，预留 MinIO / OSS） |
| AI 服务 | Python FastAPI · LangChain / LangGraph · Qdrant · 本地中文嵌入模型 |
| CI | GitHub Actions（后端 `mvn test` + AI `pytest`） |

## 模块结构

```
studyhub-common    统一响应 Result<T>、ErrorCode、BizException
studyhub-domain    领域实体/枚举、StorageService 与 DomainEventPublisher 抽象
studyhub-infra     MyBatis Mapper/XML、Redis、本地隔离存储、Spring Security
studyhub-app       Spring Boot 启动入口、REST Controller、Flyway 迁移、application.yml
studyhub-ai        Python FastAPI：混合检索、RAG 问答、热榜速读、文档整理
docs/              需求规格、数据库设计、API 契约、架构与安全文档
studyhub_schema.sql 数据库初始化脚本
```

后端依赖方向为 `common ← domain ← infra ← app`。AI 服务通过 `AI_SERVICE_URL` 与 Java 后端通信，调用 `/internal/ai/*` 时由 `X-Internal-Token` 校验。

## 环境要求

- JDK 17+、Maven 3.9+
- MySQL 8.0、Redis 7
- Python 3.12+（仅 AI 服务）
- Docker Compose（可选，用于本地拉起 MySQL / Redis / Qdrant）

## 必需环境变量

**不要将真实密钥提交到仓库。** 后端与 AI 服务启动前至少配置：

```bash
export MYSQL_HOST=localhost
export MYSQL_PORT=3306
export MYSQL_DB=studyhub
export MYSQL_USER=root
export MYSQL_PASSWORD='<strong-database-password>'
export JWT_SECRET='<random-secret-at-least-32-bytes>'
export AI_INTERNAL_TOKEN='<random-internal-token-at-least-32-chars>'
export STUDYHUB_AI_INTERNAL_TOKEN="$AI_INTERNAL_TOKEN"
```

`JWT_SECRET` 无默认值且启动时会校验长度（≥32 字节）并拒绝已知弱默认值；Java 的 `studyhub.ai.internal-token` 必须与 Python 的 `STUDYHUB_AI_INTERNAL_TOKEN` 一致。AI 模型密钥、Qdrant 密钥等通过 `studyhub-ai/.env`（本地，已 Git 忽略）或部署平台 Secret Manager 注入，详见 [AI 服务说明](studyhub-ai/README.md)。

## 本地启动

```bash
# 1. 拉起 MySQL / Redis / Qdrant
docker compose up -d

# 2. 编译并运行后端测试
mvn test

# 3. 启动后端（端口 8080）
mvn -pl studyhub-app -am spring-boot:run

# 4. 启动 AI 服务（可选，端口 8001）
cd studyhub-ai
pip install -r requirements.txt
cp .env.example .env        # 填入必填令牌
uvicorn app.main:app --host 127.0.0.1 --port 8001
```

启用 AI 网关前需先应用数据库迁移：依次执行 `studyhub-app/src/main/resources/db/migration/` 下的 V2、V3、V4 脚本，并设置 `AI_GATEWAY_ENABLED=true`。首次索引会下载本地中文嵌入模型，网络受限时可参考 AI 服务说明配置镜像或离线缓存。

## 主要配置

| 配置 | 默认值 | 说明 |
|---|---|---|
| `studyhub.jwt.secret` | 无（必填） | Access/Refresh 令牌签名密钥 |
| `studyhub.ai.enabled` | `false` | 是否开启后台索引同步与向量召回 |
| `studyhub.ai.base-url` | `http://localhost:8001` | Python AI 服务地址 |
| `studyhub.auth.cookie-secure` | `true` | 本地纯 HTTP 联调时可设为 `false` |
| `studyhub.swagger.enabled` | `false` | 本地需要时开启 |
| `studyhub.redis.fail-open` | `false` | 生产保持 fail-closed，Redis 故障时返回 503 |

认证限流、CORS 允许源、文件上传目录等均可通过 `application.yml` 中的环境变量占位符覆盖。所有响应返回 `X-Request-Id`，用于串联 JSON 日志与 Java→Python 调用链。

## 安全说明

- Refresh Token 通过 HttpOnly Cookie 下发；生产部署需启用 `Secure` Cookie 并在受信任的反向代理后传递真实客户端地址。
- AI 内部端点使用 `X-Internal-Token` 鉴权，应仅在私有网络内暴露；`/health` 仅返回 `{"status":"UP"}`。
- 曾写入工作区的模型密钥与内部令牌必须轮换；轮换令牌时需同步更新 Java 与 Python 两侧并重启。
- 仓库不含任何 `.env`、数据库文件或向量索引数据；本地测试产生的 `storage/smoke/`、`studyhub-ai/data/*.db` 已通过 `.gitignore` 排除。

## 分支与提交

`main` 为生产分支（仅接受 PR），`develop` 为集成分支，功能分支从 `develop` 创建。提交遵循 Conventional Commits（`feat` / `fix` / `refactor` / `test` / `docs` / `chore`）。
