# AI 简历智能筛选与招聘管理系统（Resume Screener）

基于 **Spring Boot + Vue 3** 的招聘管理与简历分析平台，围绕岗位管理、简历入库、AI 辅助筛选、面试与录用流程，以及招聘统计、审计和外部系统集成组织功能。

> 本仓库包含前后端源码和部署配置。AI 筛选结果仅用于辅助招聘人员判断，不应作为未经人工复核的自动录用或淘汰决定。

## 功能概览

- **岗位与候选人管理**：岗位信息、招聘需求、简历上传与解析、候选人信息维护。
- **AI 辅助筛选**：简历与岗位的匹配分析、筛选结果查看、模型供应商配置。
- **招聘流程**：面试、Offer、人力需求、组织架构等业务页面。
- **数据运营**：招聘看板、统计分析、审计日志。
- **外部联动**：邮件导入、简道云及集成接口；具体功能和接入条件以现有配置及接口文档为准。

不同功能依赖各自的配置、第三方授权和运行环境；界面存在不代表所有外部集成都已完成生产验收。

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.2.5、Spring Web、Spring Data JPA |
| 身份与权限 | Sa-Token；实际权限边界以服务端实现为准 |
| 数据库与迁移 | PostgreSQL、Flyway；测试环境包含 H2 依赖 |
| 文档处理 | Apache Tika、Apache POI |
| 前端 | Vue 3、TypeScript、Vite、Vue Router、Pinia、Element Plus |
| 部署 | Docker 多阶段构建、Docker Compose、同源托管前端静态资源 |

## 快速部署（Linux）

仓库中的 `docker-compose.yml` 使用 `network_mode: host`，**默认复用宿主机上已有的 PostgreSQL**，不自动创建生产数据库。请先准备 Docker / Compose 和 PostgreSQL，并创建具有所需权限的数据库用户。

```bash
git clone https://github.com/G-Htq/resume-screener.git
cd resume-screener

# 设置数据库连接、密钥和需要的集成配置
cp .env.example .env

# 编辑 .env，至少填写正确的 DB_* 参数；
# 使用 AI 功能时还需配置相应模型密钥
docker compose up -d --build
docker compose ps
docker compose logs -f app
```

默认运行端口由 `SERVER_PORT` 控制（Compose 默认 8080；`.env.example` 示例为 8088）。访问地址为 `http://<服务器地址>:<实际端口>`。对外使用时请配置 HTTPS、限制访问来源、替换默认账户密码，并建立数据库与上传文件备份。

**注意：** 生产 Compose 使用宿主网络模式，不应假设可直接在 Windows / macOS Docker Desktop 上获得相同的宿主 PostgreSQL 连接行为。更详细的数据库初始化、日志及生产部署说明见 [部署指南](部署指南.md) 和 [Ubuntu 自动更新部署教程](Ubuntu自动更新部署教程.md)。

## 本地开发

后端开发环境可先启动独立的 PostgreSQL 容器：

```bash
docker compose -f docker-compose.dev.yml up -d
mvn spring-boot:run
```

前端另开终端：

```bash
cd frontend
npm ci
npm run dev
```

本地开发依赖 JDK 21、Maven、Node.js 和 npm。启动前确认数据库配置与 `src/main/resources/application.properties` 一致，并根据前端代理配置检查 API 地址。开发环境样例数据库账号仅限本机使用，不要带入生产。

## 验证与构建

```bash
# 后端：在仓库根目录执行
mvn test
mvn package

# 前端：在 frontend/ 执行
cd frontend
npm ci
npm run build
```

上述命令是**复现入口**，不代表本次 README 整理已经完成真实构建、测试和部署。部署前还应检查租户隔离、角色权限、邮件/集成调用、错误处理及历史审计报告中的风险是否已修复。

## 项目结构

```text
src/main/              # Spring Boot 服务、配置、数据库迁移
src/test/              # 后端测试
frontend/              # Vue 3 前端源码
deploy/                # 部署与更新脚本
scripts/               # 工具脚本
docs/                  # 架构、集成、评审和方案文档
docker-compose.yml     # 生产/服务器部署（复用宿主 PostgreSQL）
docker-compose.dev.yml # 本地 PostgreSQL 开发容器
Dockerfile             # 前后端多阶段构建
.env.example           # 环境变量示例（不包含真实密钥）
```

## 文档入口与使用边界

- [部署指南](部署指南.md)：服务器部署、数据库准备、备份及运维。
- [集成接口文档](集成接口文档.md)：外部系统调用约定。
- [邮件导入操作说明](邮件导入操作说明.md)：邮件导入和相关配置。
- [简道云配置操作手册](简道云配置操作手册.md)：简道云对接操作。
- [项目全面审查报告](项目全面审查报告.md)：**历史审查记录**；其所列缺陷不自动代表当前仍存在，也不等于当前已全部修复。

**安全与隐私：** 简历包含个人信息。请使用最小权限、隔离租户数据、保护 API Key 与集成 Token，并仅在获得合法授权后处理或向第三方模型发送资料。请勿将真实密钥、生产数据库备份或真实简历上传至公开仓库。

**许可：** 仓库根目录目前没有独立的 `LICENSE` 文件；公开可读不等于已授予开源许可，使用或再分发前请先确认权利及授权范围。
