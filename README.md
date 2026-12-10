# 治超现场管理

项目包含绕行预警和车脸识别两套应用，基于 RuoYi-Vue-Plus 5.6.2、对应的 Plus UI 2.6.2、MyBatis-Plus 和 MySQL 8.4。相同的后端 JAR 可按角色启动，两个 Vue 构建产物分别使用 `/bypass/` 和 `/face/`。数据库、图片存储、JWT 密钥和 Redis 逻辑库按系统隔离。

## 构建与部署

本机需要 JDK 17 或 21、Maven 3.9、Node.js 22 LTS 或更新版本、Docker Compose v2 和 Python 3。简易部署使用同一个 Nginx 提供入口，内置 Keycloak 开发实例供联调。

```bash
./deploy/build.sh
./deploy/setup.sh --demo
./deploy/start.sh both
```

打开本机的 `http://localhost:3000/`。联调账号为 `operator`，随机密码保存在本机 `.env` 的 `DEMO_PASSWORD` 项。业务数据由接口上报，初始化后界面保持空表。

| 部署方式 | 命令 | 业务流程 |
| --- | --- | --- |
| 仅绕行预警 | `./deploy/start.sh bypass` | 检测服务上报预警和原图。号牌存疑进入人工复核 |
| 仅车脸识别 | `./deploy/start.sh face` | 现有业务系统提交图片并轮询结果 |
| 联合部署 | `./deploy/start.sh both` | 绕行系统派发复识任务，车脸系统授权取图并异步回传 |

切换方式保留命名卷和数据库状态。运行中的容器可用 `docker compose --profile bypass --profile face ps` 查看。服务 URL、证据文件留存周期和现场接入规则由部署方配置。

### 统一登录

两端使用同一个 OIDC 提供方，独立注册为 `traffic-bypass` 和 `traffic-face`。管理端使用 RuoYi 的用户、角色、菜单权限和操作日志。OIDC 的 `issuer + subject` 在各自库的 `traffic_oidc_account` 表中绑定本地 `sys_user.user_id`。生产使用受信任的 HTTPS OIDC 服务，配置对应的授权地址、令牌地址、JWKS、精确回调地址和客户端密钥。当前配置按 Keycloak 的 OIDC 路径拼接协议端点，使用其他提供方时应适配 `TrafficOidc` 中的端点配置。部署初始化阶段会读取 `PUBLIC_ORIGIN`，修改现有环境的域名时，同步更新 OIDC 客户端回调、账号绑定 issuer 和认证中心的主机配置。

应用退出清除当前系统会话。统一认证中心会话仍可用于进入另一端。未启用演示账号时，先在两套数据库中建立本地用户、分配角色，再添加账号绑定。若使用 Docker 示例，配置的口令和客户端密钥存放在忽略提交的 `.env` 与 `deploy/local/` 中。

## 联调接口

接口使用 `X-Service-Key` 进行服务认证。时间按 UTC 发送，格式为 `YYYY-MM-DDTHH:mm:ss`。图片为 JPEG 或 PNG 格式，单图上限为 8 MiB。

| 方向 | 接口 / 数据 |
| --- | --- |
| 多模态检测服务 → 绕行系统 | `POST /bypass/api/traffic/integration/detections`。multipart 含 JSON 字段 `event` 和文件字段 `image`。JSON 字段为 `source`、`eventId`、`location`、`occurredAt`、可选 `plate` 和 `confidence` |
| 外部系统 → 独立车脸系统 | `POST /face/api/traffic/integration/tasks`。multipart 含 JSON 字段 `task` 和文件字段 `image`。JSON 字段为 `businessId` 和可选 `originalPlate`。接受后返回任务 `id`，用 `GET /face/api/traffic/integration/tasks/{id}` 查询 |
| 绕行系统 → 车脸识别系统 | 联合部署时调用内部 `POST /traffic/integration/linked-tasks`，传入 `taskId`、`warningId` 和可选 `originalPlate` |
| 车脸识别系统 → 绕行系统 | 使用独立密钥读取内部原图 `GET /traffic/integration/evidence/{warningId}/{taskId}`。识别完毕调用内部 `POST /traffic/integration/results` |
| 车脸识别系统 → 现场算法 | `.env` 设置 `ALGORITHM_URL` 和 `ALGORITHM_KEY`。请求体含 `taskId`、`originalPlate` 和 `imageBase64`。HTTP 2xx 返回 `{"plate":"示例号牌","confidence":0.95}`，无法给出候选时可返回空号牌。算法可用 `taskId` 对重复调用去重 |
| 绕行系统 → 主体检测系统 | `.env` 设置 `PRIMARY_URL` 和 `PRIMARY_KEY`。对每次变更 POST 一份预警快照。接收端按 `id` 与递增的 `revision` 去重和更新，较旧的版本应返回 HTTP 2xx 并忽略 |

默认初识与复识的置信度阈值均为 0.85，可通过 `CONFIDENCE_THRESHOLD` 修改。事件按 `source + eventId` 去重。单独部署车脸端的外部任务按 `businessId` 去重，调用方应使用稳定且唯一的业务编号。人工复核独立保留操作人、原因和确认结果。报送或回传失败按退避策略继续尝试。算法调用或复识派发连续失败后，绕行记录可转人工复核。

现场检测服务负责生成绕行候选事件，车脸算法负责提供候选号牌。当前接入契约覆盖 HTTP 数据和图片流转，联调时按现场协议做适配。
