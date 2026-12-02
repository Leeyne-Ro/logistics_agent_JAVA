# 物流配送管理系统

仓库配送管理项目，后端使用 Java / Spring Boot，前端使用 Vue 3。业务从基础资料维护、任务录入开始，经路线规划和方案采用生成配送批次，配送进度由后台仿真任务推进。

路线由 Google OR-Tools 求解，约束包括车辆载重、容积、门店收货时间窗、服务时长和最晚返仓时间。结果包含车辆路线、停靠顺序和未安排任务。路网可使用本地模拟矩阵或高德驾车路网。

## 业务范围

- 基础资料：仓库、用户、门店、车辆的查询、新增、修改和启停。
- 账号权限：Session 登录、CSRF 校验、个人资料与密码维护，按角色和所属仓库限制访问。
- 配送任务：手动录入、CSV 预览与确认导入、备货确认、取消和删除。
- 路线规划：异步提交和查询作业，查看路线、未安排任务及地图，采用方案后生成配送批次。
- 配送批次：按仓库、业务日期和状态查询，查看路线及司机、车辆、任务快照。
- 进度仿真：按计划时间推进批次、路线和任务的出发、配送及完成状态。

页面支持中英文和主题切换，接口文档通过 OpenAPI / Swagger UI 查看。

当前司机角色用于账号管理和规划时的司机分配，尚无司机专用路线业务入口；配送进度由后台定时仿真推进。

## 技术栈

| 层级       | 技术                                                       |
| ---------- | ---------------------------------------------------------- |
| 后端       | Java 21、Spring Boot 4.1.2、Spring Security、MyBatis 4.0.0 |
| 数据库     | MySQL、Flyway 版本化迁移                                   |
| 规划与导入 | Google OR-Tools 9.15、Apache Commons CSV                   |
| API 文档   | springdoc-openapi 3.2.0                                    |
| 前端       | Vue 3.5、TypeScript 5.7、Vite 6、Vue Router 4              |
| UI         | Tailwind CSS 4、Reka UI，基于 TailAdmin Vue 模板           |
| 测试       | JUnit、Spring Boot Test、MockMvc、Testcontainers MySQL     |

依赖版本见 `backend/pom.xml` 和 `frontend/package.json`，前端安装使用 `package-lock.json` 中的锁定版本。

## 项目结构

```text
.
├── backend/
│   ├── .mvn/                          # Maven Wrapper 配置
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/leeyne/logistics/
│       │   │   ├── config/            # 安全、文档与定时任务配置
│       │   │   ├── controller/        # REST API
│       │   │   ├── dto/               # 请求、响应与分页模型
│       │   │   ├── entity/            # 数据实体
│       │   │   ├── exception/         # 业务错误与统一异常处理
│       │   │   ├── mapper/            # MyBatis 数据访问
│       │   │   ├── security/          # 登录身份与会话校验
│       │   │   └── service/           # 业务、规划求解与地图集成
│       │   └── resources/
│       │       ├── db/migration/      # Flyway SQL 迁移
│       │       └── templates/         # CSV 导入模板
│       └── test/                      # 单元测试与 MySQL 集成测试
└── frontend/
    ├── src/
    │   ├── api/                       # API 请求与会话管理
    │   ├── components/                # UI 和业务组件
    │   ├── composables/               # 主题、侧栏、表单与通知状态
    │   ├── i18n/                      # 国际化
    │   ├── router/                    # 路由与访问守卫
    │   ├── utils/                     # 时间、焦点与导航工具
    │   └── views/                     # 业务页面
    └── vite.config.ts                # 开发代理与构建配置
```

## 本地启动

开发环境使用 JDK 21、Node.js 22、npm 和 MySQL 8.4。Maven 使用仓库内的 Wrapper，首次运行会下载依赖。运行后端集成测试还需要 Docker。

以下终端命令使用 macOS / Linux shell。Windows 可使用 `mvnw.cmd` 替代 `./mvnw`，并按终端语法设置环境变量。

### 1. 创建数据库和数据库账号

使用 MySQL 管理账号建库并创建两个账号。将密码占位符替换为本地密码，启动时使用相同的环境变量值。

```sql
CREATE DATABASE logistics_java
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

CREATE USER 'logistics_app'@'localhost'
    IDENTIFIED BY '替换为应用数据库密码';
CREATE USER 'logistics_migrator'@'localhost'
    IDENTIFIED BY '替换为迁移数据库密码';

GRANT SELECT, INSERT, UPDATE, DELETE
    ON logistics_java.* TO 'logistics_app'@'localhost';
GRANT ALL PRIVILEGES
    ON logistics_java.* TO 'logistics_migrator'@'localhost';
```

默认 JDBC 地址为 `jdbc:mysql://127.0.0.1:3306/logistics_java?connectionTimeZone=UTC`。远程数据库或容器部署需相应调整数据库账号的连接来源和 JDBC 地址。数据库中的调度时间使用 UTC，MySQL 服务端也应使用 UTC，例如启动 MySQL 时添加 `--default-time-zone=+00:00`；页面按北京时间展示业务时间。

后端启动时由 Flyway 执行迁移脚本。应用账号用于业务读写，迁移账号用于表结构变更。

### 2. 启动后端

在项目根目录打开终端：

```sh
cd backend
export DB_PASSWORD='替换为应用数据库密码'
export FLYWAY_DB_PASSWORD='替换为迁移数据库密码'

./mvnw spring-boot:run \
  -Dspring-boot.run.profiles=dev \
  -Dspring-boot.run.arguments="--app.planning.fixed-worker.enabled=true"
```

后端默认监听 `8080`，API 前缀为 `/api/v1`。`dev` 配置允许匿名访问 API 文档；业务接口仍需登录。

规划作业处理器默认关闭，需要通过 `app.planning.fixed-worker.enabled=true` 开启，否则作业会停留在 `queued` 状态。本地默认使用模拟矩阵：任意两个不同地点之间均为 1,000 米、600 秒。

### 3. 初始化首个系统管理员

迁移脚本只创建表，不创建用户。首次启动完成迁移后，手动插入首个系统管理员。

在另一个终端进入 `backend`，使用项目相同的密码编码器生成哈希：

```sh
./mvnw -q dependency:build-classpath -Dmdep.outputFile=target/bootstrap-classpath.txt
jshell --class-path "$(cat target/bootstrap-classpath.txt)"
```

在 JShell 中执行，将字符串替换为自行设置的登录密码：

```java
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
System.out.println(PasswordEncoderFactories.createDelegatingPasswordEncoder().encode("替换为管理员登录密码"));
/exit
```

使用有写入权限的 MySQL 账号执行以下 SQL。填入上一步生成的完整哈希，保留 `{bcrypt}` 前缀，并将手机号替换为实际值：

```sql
USE logistics_java;

INSERT INTO users (username, name, phone, password_hash, role, warehouse_id, enabled)
VALUES ('admin', '系统管理员', '13800000000',
        '替换为包含{bcrypt}前缀的完整哈希', 'system_admin', NULL, 1);
```

随后使用 `admin` 和自行设置的密码登录。通过用户管理页面新增或重置的账号，当前初始密码均为 `123456`，登录后可在个人页面修改。

### 4. 启动前端

在项目根目录另开终端：

```sh
cd frontend
npm ci
npm run dev
```

打开终端显示的开发地址，默认是 [http://localhost:5173](http://localhost:5173)，登录页为 `/signin`。Vite 会将 `/api` 请求代理到 `http://localhost:8080`。

| 入口         | 本地地址                                                                                                 |
| ------------ | -------------------------------------------------------------------------------------------------------- |
| 前端         | [http://localhost:5173](http://localhost:5173)                                                           |
| API 根路径   | `http://localhost:8080/api/v1`                                                                           |
| Swagger UI   | [http://localhost:8080/api/v1/swagger-ui/index.html](http://localhost:8080/api/v1/swagger-ui/index.html) |
| OpenAPI JSON | [http://localhost:8080/api/v1/v3/api-docs](http://localhost:8080/api/v1/v3/api-docs)                     |

## 运行配置

后端配置在 `backend/src/main/resources/application.yaml`，开发配置在同目录的 `application-dev.yaml`。密码从环境变量读取；根目录和前端目录的 `.env` 不会被后端自动加载。

| 环境变量 / 启动参数                        | 默认值                       | 用途                              |
| ------------------------------------------ | ---------------------------- | --------------------------------- |
| `DB_PASSWORD`                              | 必填                         | 应用数据库密码                    |
| `FLYWAY_DB_PASSWORD`                       | 必填                         | Flyway 迁移数据库密码             |
| `SPRING_DATASOURCE_URL`                    | 本地 `logistics_java` 数据库 | 覆盖 JDBC 地址                    |
| `SPRING_DATASOURCE_USERNAME`               | `logistics_app`              | 应用数据库账号                    |
| `SPRING_FLYWAY_USER`                       | `logistics_migrator`         | 数据库迁移账号                    |
| `--app.planning.fixed-worker.enabled=true` | `false`                      | 启用规划作业处理器                |
| `AMAP_ENABLED`                             | `false`                      | 使用高德驾车路网替代模拟矩阵      |
| `AMAP_WEB_SERVICE_KEY`                     | 空                           | 后端高德 Web 服务 Key             |
| `SIMULATION_ENABLED`                       | `true`                       | 启用配送进度仿真，默认每 5 秒轮询 |

### 高德路网与地图

后端使用高德 Web 服务 Key 获取路网，前端使用 JavaScript API Key 展示地图，两处分别配置。

后端启动前设置以下变量，规划时使用高德距离和行驶时间。获取路线地图数据时还会调用高德驾车路径规划接口：

```sh
export AMAP_ENABLED=true
export AMAP_WEB_SERVICE_KEY='替换为高德Web服务Key'
```

前端本地开发可在 `frontend/.env.local` 中配置 JavaScript API Key 和安全密钥：

```dotenv
VITE_AMAP_JS_KEY=替换为高德JavaScript_API_Key
VITE_AMAP_SECURITY_JS_CODE=替换为安全密钥
```

修改后重启 Vite。前端仅在开发模式下使用 `VITE_AMAP_SECURITY_JS_CODE`；生产构建需要配置 `VITE_AMAP_SECURITY_SERVICE_HOST`，并自行提供对应的高德安全代理服务。该变量优先于开发安全密钥，当前仓库未提供该代理服务。

地图未配置时，页面会提示“尚未配置高德地图”。关闭 `AMAP_ENABLED` 可继续使用模拟路网进行规划，但模拟距离和时间不代表实际道路情况。仓库与门店坐标使用 GCJ-02。

## 操作流程

1. 系统管理员创建仓库，为仓库创建并启用至少一名仓库管理员，再启用仓库。
2. 创建该仓库的调度员、司机、车辆和门店，补全容量、坐标、收货时间窗与服务时长等资料。
3. 手动创建或通过 CSV 导入配送任务，完成备货后将任务置为 `ready`。
4. 选择同一仓库、同一业务日期的就绪任务，指定车辆、司机、出发时间和最晚返仓时间，提交规划。
5. 查看求解结果和未安排任务，确认采用后生成配送批次。前端会在采用成功后尝试移除原规划记录，正式批次保留独立快照。
6. 在批次管理中查看配送详情。开启仿真后，后台按计划时间推进配送状态。

| 角色                         | 业务访问范围                                     |
| ---------------------------- | ------------------------------------------------ |
| `system_admin` 系统管理员    | 管理全部仓库及跨仓库业务                         |
| `warehouse_admin` 仓库管理员 | 管理所属仓库的用户、门店、车辆、任务、规划和批次 |
| `dispatcher` 调度员          | 所属仓库的任务、规划与批次                       |
| `driver` 司机                | 当前提供个人资料及密码维护，尚无专用路线入口     |

### CSV 任务导入

可从任务页面下载模板，或参考 [仓库内的 CSV 模板](backend/src/main/resources/templates/delivery-task-import.csv)。文件使用 UTF-8 编码，表头和顺序须保持一致：

```csv
externalTaskNo,storeCode,businessDate,weightKg,volumeM3,receiveWindowStart,receiveWindowEnd,serviceDurationSeconds,remark
```

`storeCode` 使用系统中的门店展示编码，`businessDate` 格式为 `YYYY-MM-DD`，收货时间格式为 `HH:mm:ss`。收货时间窗的起止值均留空时使用门店默认值；服务时长留空时使用门店默认时长，单位为秒。先预览检查错误，再确认导入。

## API 约定

业务接口前缀为 `/api/v1`，请求字段见 Swagger UI。

| 接口分组       | 路径                                                                                                                 |
| -------------- | -------------------------------------------------------------------------------------------------------------------- |
| 身份与会话     | `/auth/csrf`、`/auth/login`、`/auth/logout`、`/auth/me`、`/auth/password`                                            |
| 基础资料       | `/warehouses`、`/users`、`/stores`、`/vehicles`                                                                      |
| 配送任务与导入 | `/tasks`、`/tasks/import/template`、`/tasks/import/preview`、`/tasks/import/confirm`                                 |
| 规划作业       | `/planning-jobs`、`/planning-jobs/{jobId}/result`、`/planning-jobs/{jobId}/map-data`、`/planning-jobs/{jobId}/adopt` |
| 配送批次       | `/dispatch-batches`、`/dispatch-batches/{batchId}`、`/dispatch-batches/{batchId}/map-data`                           |

认证使用 `JSESSIONID` Cookie。调用写接口前（包括登录）先通过 `GET /auth/csrf` 获取令牌，并使用返回的 `headerName` 和 `token` 设置请求头，同时保留会话 Cookie；登录成功后重新获取 CSRF 令牌。前端请求模块已封装这一流程。

分页从 `page=1` 开始；涉及乐观锁的更新需携带当前 `version`。错误响应使用 ProblemDetail，包含 `errorCode` 和 `detail`；接口可通过 `Accept-Language` 选择提示语言。

## 测试与构建

在 `backend` 目录执行：

```sh
# 完整测试：需要 Docker，自动启动隔离的 MySQL 8.4.11 容器
./mvnw test

# 仅运行单元测试，不启动 MySQL 集成测试
./mvnw -Dtest='*Test,!*IntegrationTest' test

# 执行测试并生成可执行 JAR
./mvnw clean package
```

集成测试使用独立的 `test` 配置和临时容器，不需要开发库密码。测试覆盖身份权限、基础资料、任务导入、规划求解、方案采用、地图快照及配送仿真等流程。

在 `frontend` 目录执行：

```sh
npm run type-check   # TypeScript 类型检查
npm run build        # 类型检查并构建，输出到 dist/
npm run lint:check   # 代码检查，不修改文件
npm run format:check # 格式检查，不修改文件
```

后端产物为 `backend/target/backend-0.0.1-SNAPSHOT.jar`。设置数据库环境变量后，可从项目根目录启动：

```sh
java -jar backend/target/backend-0.0.1-SNAPSHOT.jar \
  --app.planning.fixed-worker.enabled=true
```

前端生产部署需由 Web 服务器托管 `frontend/dist/`，将 `/api` 反向代理到后端，并为 Vue Router 的 history 路由配置页面回退。Vite 的开发代理不包含在生产构建中。

## 常见问题

- **数据库连接失败**：检查 MySQL 是否启动、库和账号是否已创建，以及两个数据库密码环境变量是否正确。
- **首次无法登录**：迁移脚本仅创建表，不会创建用户；按上述步骤初始化首个管理员，并保留密码哈希的编码前缀。
- **规划一直排队**：检查是否开启 `app.planning.fixed-worker.enabled`。
- **规划出现 `PLANNING_ROAD_DATA_UNAVAILABLE`**：检查后端高德 Key、接口权限、网络和额度；本地流程验证可关闭 `AMAP_ENABLED`。
- **接口返回 403**：检查账号的角色和仓库范围，以及写请求是否携带当前会话的 CSRF 令牌。
- **Docker 相关测试失败**：完整测试依赖 Testcontainers；启动 Docker 后重试，或仅运行单元测试。

## 模板来源

前端基于 TailAdmin Vue 模板，相关模板许可见 [frontend/LICENSE](frontend/LICENSE)。
