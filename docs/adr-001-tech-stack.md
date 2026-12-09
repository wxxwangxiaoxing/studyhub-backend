# ADR-001：StudyHub 核心技术栈选型决策记录

> **状态**：已确认（Accepted）  
> **日期**：2026-11-27  
> **阶段**：前期环节三（技术选型）

---

## 1. 背景（Context）
我们需要构建一个面向企业级工程标准的个人学习文档博客与圈子讨论平台（StudyHub），核心诉求包括：
- 支持 Markdown 在线创作/预览、`.md`/`.pdf`/图片安全上传、圈子话题与嵌套讨论、RBAC 权限控制；
- 团队技术栈以 **Java 17 + Spring Boot + MyBatis + MySQL + Vue 3** 为主；
- 后期需要接入 **Python AI 模块**（文档向量化索引、RAG 知识库问答、自动摘要）。

---

## 2. 决策（Decision）

1. **后端架构**：采用 **Java 17 + Spring Boot 3.4 + Maven 多模块分层架构**（`studyhub-common` / `studyhub-domain` / `studyhub-infra` / `studyhub-app`）。
2. **数据持久化与迁移**：采用 **MySQL 8.0 + MyBatis（XML 映射）+ Flyway**。
3. **认证与权限**：采用 **Spring Security + JWT（Access Token 内存态 + Refresh Token HttpOnly Cookie）+ Redis 令牌黑名单 + `@PreAuthorize` RBAC**。
4. **前端技术栈**：采用 **Vue 3 + TypeScript + Vite + Pinia + Tailwind CSS**（并借鉴 `AI2CC` 的设计令牌与布局体系）。
5. **AI 扩展解耦**：当前采用 **Spring 领域事件 + MySQL `rag_document_sync` 任务表 + 后台协调器** 解耦 Java 主业务与 Python FastAPI AI 服务；Redis Stream 作为后续可替换演进方向。

---

## 3. 选型理由与备选排除（Rationale）

- **为什么选 Maven 多模块经典分层而非单模块或微服务？**
  - 单模块随业务增长容易出现 Controller 调 Mapper、循环依赖等边界腐化；微服务在当前阶段会带来过高分布式事务与运维成本。Maven 4 模块分层既能通过编译期依赖强制隔离领域层与基础设施层，又保持单体部署的高效性。
- **为什么选 MyBatis + Flyway 而非 JPA/Hibernate？**
  - 本项目涉及多态嵌套评论、全文检索（`ngram`）、复杂条件分页与事务性原子计数更新，MyBatis XML 对 SQL 性能调优和索引命中控制更透明；配合 Flyway 可实现数据库 Schema 的版本化、可回滚演进。
- **为什么选 Spring Security + 双 Token 而非纯 Session？**
  - 前后端分离 + 未来 Python AI 服务/移动端扩展场景下，无状态 JWT 更易横向扩展；通过 Access Token 短有效期（15min）+ Refresh Token + Redis 登出黑名单兼顾安全性与体验。
- **为什么选异步事件驱动对接 Python AI，而非同步 HTTP 调用？**
  - 文档切片、Embedding 向量化与大模型摘要耗时较长（秒级到十秒级），同步调用会阻塞主业务发布接口；当前通过 MySQL 任务表记录版本与重试，由后台协调器异步调用 Python，后续可无缝替换为 Redis Stream / RabbitMQ / Kafka。

---

## 4. 后果与演进路径（Consequences）
- **正向收益**：编译期边界清晰、SQL 完全可控、安全基线扎实、后期接入 Python AI 服务无需重构核心业务表。
- **需要承担的成本**：多模块间 DTO/VO 转换代码略多，需严格遵守 `AGENTS.md` 中的分层约定，避免出现跨层偷懒调用。
