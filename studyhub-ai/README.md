# StudyHub AI Worker (`studyhub-ai`)

独立的 Python FastAPI AI 服务负责 Qdrant 混合检索、RAG 问答、热榜速读与文档整理。知识库搜索和 AI 问答共用文档分块索引。

## 渐进式混合架构

默认采用 **LangChain LLM + LangGraph 编排**，FastAPI、Qdrant、SQLite 版本记录和 Java SSE 契约保持不变：

- `llm_client.py` 使用 `ChatOpenAI.astream()` / `ainvoke()`，显式关闭 Responses API 与流式 usage，设置 `max_retries=0`，超时由 `STUDYHUB_AI_LLM_TIMEOUT_SECONDS` 控制（默认 30 秒）。只提取文本内容块，忽略 reasoning/tool 内容；继续执行主模型 → 备用模型 → 未配置密钥时的本地降级。
- `prompts.py` 统一管理系统提示词、问答上下文、速读与文档整理模板；`constants.py` 集中模型/服务默认值、SSE 事件名、消息角色、Qdrant 向量名与文档整理字段名。
- `delta/reset/error/citations/done` 是与传输无关的领域事件。`services/sse.py` 独立负责 SSE 编码，legacy 与 graph 共用主备和降级逻辑。
- `chat_graph.py`、`speed_read_graph.py` 使用 `StateGraph` 和 `get_stream_writer` 输出 custom 事件；`rag_search_graph.py` 在线程中调用检索，`organize_graph.py` 在线程中解析文件并保留 JSON/规则校验与失败回退。
- 聊天不会自动检索，仍只使用请求中显式提供的 citations。`rag_store.sync`、revision 顺序与失败补偿逻辑未修改。

依赖为 `langchain-core>=1.8,<1.9`、`langchain-openai>=1.6.3,<2`、`langgraph>=1.2,<1.3`。不使用 `init_chat_model`，因此不引入 `langchain` 主包。

## 启动方式

```bash
docker compose up -d qdrant
cd studyhub-ai
pip install -r requirements.txt
cp .env.example .env
# 在 .env 或部署平台的 Secret Manager 中注入 STUDYHUB_AI_INTERNAL_TOKEN
uvicorn app.main:app --host 127.0.0.1 --port 8001
```

先在已经初始化的 StudyHub MySQL 库依次应用 [V2 索引同步迁移](../studyhub-app/src/main/resources/db/migration/V2__rag_document_sync.sql)、[V3 会话范围迁移](../studyhub-app/src/main/resources/db/migration/V3__expand_ai_chat_scope.sql)和 [V4 文档分类字典](../studyhub-app/src/main/resources/db/migration/V4__seed_document_categories.sql)。V2 将现有公开文档加入待同步队列，Java 启动后会自动处理。V3 扩大会话范围字段，以保存单文档问答的文档 ID。V4 初始化文档分类候选集。首次索引需要下载本地中文嵌入模型。

## 环境变量与内部鉴权

- `STUDYHUB_AI_INTERNAL_TOKEN`：**必填且无默认值**，长度至少 32 个字符。Java 后端调用 `/internal/ai/*` 时必须通过 `X-Internal-Token` 请求头携带同一值；缺失、过短或使用示例值会导致 Python 服务启动失败。
- `STUDYHUB_AI_OPENAI_API_KEY`：OpenAI 兼容模型密钥。主模型和备用模型都未配置时，流式问答使用本地结构化降级响应。
- `STUDYHUB_AI_OPENAI_BASE_URL`：默认 `https://api.openai.com/v1`
- `STUDYHUB_AI_OPENAI_MODEL`：默认 `gpt-4o-mini`
- `STUDYHUB_AI_FALLBACK_API_KEY` / `STUDYHUB_AI_FALLBACK_BASE_URL` / `STUDYHUB_AI_FALLBACK_MODEL`：备用模型配置。
- `STUDYHUB_AI_QDRANT_URL` 默认为 `http://127.0.0.1:6333`。
- `STUDYHUB_AI_QDRANT_PATH` 可设为本地目录，以单进程方式运行嵌入式 Qdrant，适用于本地开发。
- `STUDYHUB_AI_QDRANT_API_KEY` 用于有访问密钥的 Qdrant 服务。
- `STUDYHUB_AI_QDRANT_COLLECTION` 默认为 `studyhub_documents_bge_small_zh_v1`。
- `STUDYHUB_AI_RAG_DB_PATH` 指定 SQLite 版本记录文件。它与 Qdrant 数据应一同保留。
- `STUDYHUB_AI_EMBEDDING_CACHE_DIR` 保存 FastEmbed 模型缓存。
- `HF_ENDPOINT` 可指向 Hugging Face 镜像（例如 `https://hf-mirror.com`）；网络受限环境也可预先下载模型文件到缓存目录后设置 `HF_HUB_OFFLINE=1`。
- `STUDYHUB_AI_EMBEDDING_MODEL` 默认为 `BAAI/bge-small-zh-v1.5`；`STUDYHUB_AI_EMBEDDING_VECTOR_SIZE` 默认为 `512`，必须与模型输出维度及 Qdrant collection 一致。
- `STUDYHUB_AI_RAG_CHUNK_MAX_CHARS` / `STUDYHUB_AI_RAG_CHUNK_OVERLAP_CHARS` 控制 Markdown 分块，默认 `650` / `80`。
- `STUDYHUB_AI_RAG_RETRIEVAL_WINDOW_MULTIPLIER` / `STUDYHUB_AI_RAG_RETRIEVAL_WINDOW_OFFSET` / `STUDYHUB_AI_RAG_RETRIEVAL_WINDOW_MAX` 控制召回窗口，默认 `3` / `10` / `250`。
- `STUDYHUB_AI_RAG_DENSE_THRESHOLD` 为密集向量分数阈值，默认 `0.48`。
- `STUDYHUB_AI_RAG_SNIPPET_MAX_CHARS` / `STUDYHUB_AI_RAG_UPSERT_BATCH_SIZE` 分别控制摘要片段长度和写入批大小，默认 `240` / `64`。
- `STUDYHUB_AI_LLM_TIMEOUT_SECONDS` 控制模型 HTTP 超时，默认 `30` 秒。
- `STUDYHUB_AI_LLM_HISTORY_LIMIT` / `STUDYHUB_AI_LLM_HISTORY_TEXT_MAX_CHARS` 控制聊天历史条数和单条长度，默认 `8` / `2000`。
- `STUDYHUB_AI_ORGANIZE_PROMPT_MAX_CHARS` 控制文档整理提示词携带的正文字符数，默认 `6000`。
- `STUDYHUB_AI_LLM_BACKEND`：`langchain`（默认）或 `legacy`。`legacy` 恢复原 `httpx` OpenAI 兼容 HTTP 调用。
- `STUDYHUB_AI_ORCHESTRATOR`：`graph`（默认）或 `legacy`。`legacy` 恢复原服务层直调，LLM 后端开关仍独立生效。

修改分块参数只会影响后续同步的文档；已有分块需重新同步后才会按新规则重建。修改嵌入模型或向量维度时，应使用新的 Qdrant collection 并全量重建索引，避免维度或向量空间不一致。

### 回滚

两个开关互相独立，可按故障范围回滚，无需改代码或数据。例如仅回滚编排：

```bash
STUDYHUB_AI_LLM_BACKEND=langchain
STUDYHUB_AI_ORCHESTRATOR=legacy
```

完整恢复迁移前行为：

```bash
STUDYHUB_AI_LLM_BACKEND=legacy
STUDYHUB_AI_ORCHESTRATOR=legacy
```

修改环境变量后需重启 Python 服务。非法开关值会阻止服务启动；内部令牌依旧必填且禁止弱默认值。`.env` 不得写入真实密钥。

`.env` 仅用于本机开发且已被 Git 忽略，仓库中的 `.env` 与 `.env.example` 不保存真实密钥。生产环境应通过部署平台或 Secret Manager 注入 `STUDYHUB_AI_INTERNAL_TOKEN`、模型密钥和 Qdrant 密钥。曾写入工作区的模型密钥必须立即轮换；轮换内部令牌时需同步更新 Java 后端与 Python 服务，并重启相关实例。`/health` 公开但仅返回 `{"status":"UP"}`，不再暴露索引统计。

Java 的 `AI_SERVICE_URL` 指向 Python 服务，`AI_GATEWAY_ENABLED=true` 开启后台同步及向量召回。保持 Java 与 Python 端同时升级，并通过本机或私有网络访问 `/internal/ai/*`。

Java 所有 HTTP/SSE 调用都会透传 `X-Request-Id`。Python ASGI 中间件读取合法值或生成 UUID，写入 ContextVar 和日志字段 `requestId`，并在响应头返回；非法值不会进入日志。JSON 日志不输出 prompt、正文或令牌，敏感键值会脱敏并限制长度。

## 文档整理与分类字典

`/internal/ai/organize-document` 接收 `allowedCategories` 与 `defaultCategory`。Java 从 `doc_category` 字典读取候选分类和默认项，Python 不再内置业务分类列表：

- 提示词动态使用 `allowedCategories`；
- 规则降级按 `app/category_rules.json` 匹配，未命中时使用 `defaultCategory`；
- 模型返回不在候选集中的分类时回退到规则结果；
- 修改分类时只需更新字典与规则文件，无需改 Python 业务代码。

## 外部热榜抓取

`/internal/ai/hot-news/collect` 根据 Java 传入的数据源配置抓取外部技术热榜：

- `GITHUB`：GitHub Trending HTML；
- `HN`：Hacker News Firebase JSON API；
- `CN`：V2EX RSS。

抓取使用异步并发、12 秒超时、1 MiB 响应限制和公网 URL/DNS 校验；显式代理环境允许本地代理 peer，但目标 URL 和每次重定向仍必须解析为公网地址。候选按规范化 URL 和标题去重，应用管理员屏蔽词后返回；可选调用主备 LLM 生成中文标题、摘要和标签，失败时保留规则结果。Java 负责按 `(source_key, url_hash)` 幂等落库、保留人工置顶/屏蔽状态、更新源状态并记录异步任务日志。

## AI 摘要与 Token 统计

`/internal/ai/summarize` 支持 `DOCUMENT` 与 `CIRCLE` 两种目标，复用 LangGraph 摘要图。文档发布后由 Java 异步任务生成 AI 摘要；圈子总结由成员手动触发，聚合话题与未删除评论。摘要按来源版本幂等，旧版本结果不会覆盖新内容，手工摘要也不会被自动摘要覆盖。

LLM 用量统一为 `{model,promptTokens,completionTokens,totalTokens,source,latencyMs}`：`PROVIDER` 表示真实 metadata，`ESTIMATED` 表示提供商未返回 usage 时的字符估算，`LOCAL` 表示本地降级且 Token 为 0，`UNAVAILABLE` 表示无法取得用量。流式请求在 `done` 前发送一次 `event: usage`，主模型失败 reset 时丢弃该次用量。

## 索引生命周期

文档发布、正文更新、改回草稿、审核下架或删除后，Java 会记录一个递增版本。Python 先只读判断版本，再按文档串行执行“删除旧分块 → 写入新分块 → 短事务记录版本”；新分块写入或版本记录失败时会补偿删除新 revision，避免新旧版本长期并存。失败任务会延迟重试，已下架版本会保留版本记录。

搜索结合中文密集向量和包含中文相邻字组、技术标识符的稀疏向量，由 Qdrant 融合排名。Java 在查询时核对 MySQL 的公开状态与版本，过滤未同步或已下架的结果。Qdrant 不可用时，知识库继续提供文本、标签和附件名匹配。

流式问答只有在模型完整结束并收到 `[DONE]` 后才发送 `event: done`。主模型中途失败且已输出内容时，服务端先发送 `event: reset` 让客户端清空半截回答，再尝试备用模型；所有已配置模型均失败时发送 `event: error`，不再发送 `done`。
