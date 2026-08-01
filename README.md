# AI 出题服务（独立部署）

根据文章（粘贴文本或 PDF）调用智谱 GLM 生成考试题目。可单独运行，不依赖考试系统数据库。

## 技术栈

- Java 17 + Spring Boot 4
- Apache PDFBox（PDF 抽文本）
- 智谱 OpenAI 兼容 API（默认 `glm-4-flash`）

## 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/ai/health` | 健康检查 / 是否配置密钥 |
| GET | `/api/ai/articles` | 文章库列表（可 `?keyword=`） |
| GET | `/api/ai/articles/{id}` | 文章详情（含全文） |
| POST | `/api/ai/articles` | 粘贴文本入库 |
| POST | `/api/ai/articles/pdf` | PDF 抽取文本后入库（≤10MB） |
| PUT | `/api/ai/articles/{id}` | 更新标题/正文/备注 |
| DELETE | `/api/ai/articles/{id}` | 删除文章 |
| POST | `/api/ai/articles/{id}/generate` | 从文章库创建**异步**出题任务 |
| POST | `/api/ai/tasks` | 创建异步出题任务（文章库 ID 或临时正文） |
| POST | `/api/ai/tasks/pdf` | 临时 PDF 创建异步任务 |
| GET | `/api/ai/tasks` | 最近任务列表 |
| GET | `/api/ai/tasks/{id}` | 任务详情（进度、日志、结果） |
| POST | `/api/ai/generate` | 同步出题（短文/兼容） |
| POST | `/api/ai/generate/pdf` | 同步 PDF 出题（兼容） |

### 异步全覆盖出题

长文会切段后**逐段多次调用**智谱 API；开启 `fullCoverage` 时尽量「每段至少 1 题」（题量可能高于请求的最少题量，上限见 `ai.max-questions-per-task`）。任务过程日志与最终题目保存在 H2，前端轮询任务状态即可。

每次 API 响应中的 `usage`（`prompt_tokens` / `completion_tokens` / `total_tokens`）会累加写入任务字段，并在日志与任务列表中展示。Mock 模式 Token 记为 0。

文章数据默认保存在 **固定绝对目录**（与启动工作目录无关）：

- 本地默认：`%USERPROFILE%\.demo-exam-ai\data\ai-articles`（Linux/macOS：`~/.demo-exam-ai/data`）
- 可用环境变量 `AI_DATA_DIR` 覆盖（Docker Compose 使用 `/app/data` 并挂卷）

若检测到项目下旧的 `./data/ai-articles.mv.db` 而新目录还没有库，启动时会自动复制迁移。

可选鉴权：配置 `AI_SERVICE_TOKEN` 后，请求需带 Header `X-AI-Token`。

未配置 `ZHIPU_API_KEY` 时自动进入 **Mock** 模式，便于本地演示。

### 长文 / 大 PDF 策略

单次把十几万字塞进模型既受上下文限制，也无法用少量题目“考遍”全书。本服务会：

1. 将正文按约 5000 字分段（可配置）
2. **均匀抽样**文首 / 文中 / 文末若干段（最多 20 段/次，可配置）
3. 按段长度比例分配题量并分别出题，再合并去重

因此题目可**覆盖全书结构**，但若只出 5～20 题，不可能细抠每一段细节；要更密覆盖请提高题量。硬上限默认 50 万字，超出截断。

### 生成请求示例

```json
POST /api/ai/generate
{
  "article": "文章正文……",
  "count": 5,
  "types": ["SINGLE", "MULTI", "JUDGE"],
  "defaultScore": 10,
  "tag": "AI生成"
}
```

返回题目字段与考试系统题库一致：`type / content / options / answer / score / tag`。

## 本地运行

```bash
# 可选：配置智谱密钥
set ZHIPU_API_KEY=你的密钥

mvn spring-boot:run
```

服务：`http://localhost:8081`  
健康检查：`http://localhost:8081/api/ai/health`

## 环境变量

| 变量 | 说明 | 默认 |
|---|---|---|
| `ZHIPU_API_KEY` | 智谱 API Key | 空（Mock） |
| `AI_BASE_URL` | OpenAI 兼容 Base URL | `https://open.bigmodel.cn/api/paas/v4` |
| `AI_MODEL` | 模型名 | `glm-4-flash` |
| `AI_SERVICE_TOKEN` | 可选服务令牌 | 空（不校验） |

## Docker

```bash
docker build -t exam-ai-service .
docker run -p 8081:8081 -e ZHIPU_API_KEY=xxx exam-ai-service
```

也可由考试系统旁的 `docker-compose` 一并拉起（服务名 `ai-service`）。

## 测试

```bash
mvn test
```

## 与考试系统联调

1. 启动本服务（8081）与考试后端（8080）
2. 前端 Vite 已代理 `/ai-api` → `http://localhost:8081`
3. 管理员/教师打开「AI 出题」：生成 → 预览编辑 → 批量入库题库
