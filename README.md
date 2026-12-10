# 治超现场管理

项目包含绕行预警和车脸识别两套应用，基于 RuoYi-Vue-Plus 5.6.2、对应的 Plus UI 2.6.2、MyBatis-Plus 和 MySQL 8.4。相同的后端 JAR 可按角色启动，两个 Vue 构建产物分别使用 `/bypass/` 和 `/face/`。数据库、图片存储、JWT 密钥和 Redis 逻辑库按系统隔离。

## IDEA 本地联调

准备 JDK 21、Maven 3.9、Node.js 22 LTS 或更新版本、Python 3，以及本机的 MySQL 8.4、Redis 和 Keycloak 26.4.7。MySQL、Redis、Keycloak 均可直接安装运行。Windows 可在 WSL 中启动 Redis，确保 Windows 能访问它的本地端口。

1. 启动 MySQL，默认使用 `127.0.0.1:3306`。从仓库根目录运行初始化脚本，按提示输入 MySQL 管理员密码。MySQL 客户端需能创建库和账号。使用非默认端口时附加 `--mysql-port` 或 `--redis-port`。如果已有启用密码的 Redis，可附加 `--redis-auth` 并输入现有密码。脚本创建 `traffic_idea_bypass`、`traffic_idea_face` 两套测试库及专用账号，只在首次配置时运行。

   ```bash
   python deploy/setup-idea.py
   ```

   使用生成的配置启动开发 Redis，默认监听 `127.0.0.1:6379`。使用已有 Redis 时跳过这条命令。

   ```bash
   redis-server deploy/local/idea/redis.conf
   ```

2. 把生成的 `deploy/local/idea/traffic-realm.json` 复制到本机 Keycloak 的 `data/import/` 目录。建议使用单独解压的 Keycloak 开发目录。然后从 Keycloak 根目录运行以下命令。Windows 使用 `bin\kc.bat`，macOS/Linux 使用 `bin/kc.sh`。

   ```bash
   bin/kc.sh start-dev --http-host=127.0.0.1 --http-port=8185 --http-relative-path=/sso --import-realm
   ```

3. 在 IDEA 打开仓库根目录，把 `backend/pom.xml` 添加为 Maven 项目，选择 JDK 21。运行或调试 `Traffic bypass (IDEA)` 和 `Traffic face (IDEA)`。如果 IDEA 没加载共享配置，可创建两个 Application 配置，主类填 `org.dromara.DromaraApplication`，模块选 `ruoyi-admin`，工作目录选仓库根目录。在运行配置的 Before Launch 添加 Maven 任务，在 `backend` 模块执行 `-pl ruoyi-admin -am compile`，以便 Maven 处理若依配置文件里的占位符。程序参数分别使用以下两行。

   ```text
   --spring.profiles.active=traffic --spring.config.additional-location=file:./deploy/local/idea/bypass.yaml
   --spring.profiles.active=traffic --spring.config.additional-location=file:./deploy/local/idea/face.yaml
   ```

4. 在 `frontend/` 执行一次 `npm ci`，再分别在两个终端执行 `npm run dev:bypass` 和 `npm run dev:face`。

   | 应用 | 浏览器入口 | 后端端口 |
   | --- | --- | --- |
   | 绕行预警 | `http://127.0.0.1:5173/bypass/` | `8311` |
   | 车脸识别 | `http://127.0.0.1:5174/face/` | `8312` |

用 `deploy/local/idea/operator.txt` 中的账号密码登录。两个浏览器入口均使用 `127.0.0.1`，以匹配 Keycloak 回调地址。登录后可通过现有接口上报数据，服务联调密钥在各自的本地 YAML 中。配置文件和联调密码位于 Git 忽略的 `deploy/local/idea/`。需要调用现场算法时，在 `face.yaml` 配置 `TRAFFIC_ALGORITHM_URL` 和 `TRAFFIC_ALGORITHM_KEY`。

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
