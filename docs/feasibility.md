# 可行性验证报告（Spike）：StudyHub 核心技术难点评估

> **阶段**：前期环节二（可行性验证）  
> **目标**：针对 StudyHub 最具风险的 4 个技术点进行方案对比与可行性确认，避免进入编码阶段后出现架构返工。

---

## 1. 文件上传安全与多格式预览（`.md` / `.pdf` / 图片）

### 1.1 候选方案对比
| 维度 | 方案 A：`StorageService` 接口 + 本地隔离目录 | 方案 B：直接接入 MinIO / S3 对象存储 |
| --- | --- | --- |
| **开发与运维复杂度** | 低（零外部中间件依赖，开箱即用） | 中（需额外维护 MinIO 容器、Bucket 策略与签名 URL） |
| **安全可控性** | 高（通过 Java 控制器校验权限、魔数与响应头） | 高（但需配置防盗链与私有 Bucket 预签名） |
| **云原生演进性** | 通过 `StorageService` 接口抽象，二期可零侵入切换 | 原生支持多节点水平扩展 |

### 1.2 验证结论
- **采用方案 A 作为 MVP 落地**，通过 `studyhub-domain` 中的 `StorageService` 隔离底层存储。
- **关键安全落地策略**：
  1. 服务端解析文件前 8 字节魔数（Magic Number）：PDF 必须匹配 `%PDF-`；PNG 匹配 `89 50 4E 47`；JPEG 匹配 `FF D8 FF`；WEBP 匹配 `RIFF....WEBP`；`.md` 校验 UTF-8 合法文本且拒绝二进制控制字符。
  2. 严格禁止 `.svg`、`.html`、`.js` 等可携带脚本的格式，防止同源存储型 XSS。
  3. 下载/预览接口强制返回 `X-Content-Type-Options: nosniff`；`.pdf` 使用 `Content-Disposition: inline`，其余附件强制 `attachment`。
  4. `DRAFT` 状态文档的附件仅允许作者本人与 `ADMIN` 访问。

---

## 2. Markdown 渲染与 XSS 防护

### 2.1 方案选型
- **前端**：`marked`（高性能 GFM 解析）+ `DOMPurify`（严格 HTML 消毒）+ `highlight.js`（代码高亮）。
- **后端**：在入库或摘要提取阶段对纯文本做长度截断与基础控制字符清洗；不直接信任前端渲染结果，所有用户输入的评论正文与文档标题同样按纯文本或经消毒后展示。
- **验证结论**：`DOMPurify.sanitize(marked.parse(rawMd))` 默认剔除 `<script>`、`<iframe>`、`onerror` 等事件属性及 `javascript:` 伪协议，满足企业级 XSS 防护要求。

---

## 3. MySQL 全文检索（学习文档搜索）

### 3.1 候选方案对比
| 维度 | 方案 A：MySQL `LIKE` + 分类/标签索引 | 方案 B：MySQL `FULLTEXT`（`ngram` 中文分词） | 方案 C：Elasticsearch |
| --- | --- | --- | --- |
| **中文检索能力** | 精确子串匹配，中小数据量下稳定 | 支持中文分词，但配置与相关性调优受限 | 强，但引入重型中间件 |
| **资源占用** | 极低 | 低 | 高（内存占用大） |

### 3.2 验证结论
- **一期采用方案 B（`FULLTEXT INDEX ... WITH PARSER ngram`）+ 分类/标签精确索引组合**：无需引入 ES，即可在 MySQL 8.0 原生支持标题与摘要/正文的中文关键词检索；当单表文档超过十万级时再通过异步事件同步至 ES 或 Python 向量库。

---

## 4. 异步事件驱动对接 Python AI 服务

### 4.1 方案选型
- **Spring `DomainEventPublisher` -> Redis Stream（`stream:studyhub:doc-events`）**，二期可直接无缝替换为 RabbitMQ / Kafka。
- **验证结论**：当前 `docker-compose.yml` 已包含 Redis 7，使用 **Redis Stream + Consumer Group** 即可在零新增消息队列组件的前提下，实现持久化消息投递、消费确认（ACK）与失败重试，非常适合 Python `FastAPI` + `redis-py` 异步消费并构建 RAG 向量索引。
