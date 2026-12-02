# 配送管理系统前端

仓库配送业务的管理端，使用 Vue 3、TypeScript、Vite、Tailwind CSS 和 Reka UI，基于 TailAdmin Vue 模板开发。

本地启动需要 Node.js 22 和 npm。后端默认运行在 `http://localhost:8080`；数据库准备、管理员初始化和后端启动步骤见[项目说明](../README.md)。

## 开发

```sh
npm ci
npm run dev
```

开发地址以 Vite 终端输出为准，默认是 `http://localhost:5173`。`/` 为工作台，`/signin` 为登录页。开发服务器将 `/api` 代理到后端，请求前缀为 `/api/v1`。

## 代码目录

```text
src/
├── api/              # 按业务划分接口，统一处理会话、CSRF 和分页
├── assets/           # 全局样式、主题变量
├── components/
│   ├── common/       # 列表、表单弹窗、反馈提示等公共业务组件
│   ├── layout/       # 页面框架、侧栏和顶栏
│   ├── ui/           # 基于 Reka UI 封装的基础组件
│   └── .../          # 任务、规划、仓库等业务组件
├── composables/      # 主题、侧栏、表单校验和通知状态
├── i18n/             # 语言状态和英文词条
├── icons/            # SVG 图标组件
├── router/           # 路由及角色访问守卫
├── utils/            # 时间格式化、焦点和导航等工具
└── views/            # 按业务模块组织的页面
```

页面负责组织查询、筛选和操作流程；接口路径与数据类型放在 `api/`。同一业务的表单、表格和弹窗放在对应的组件目录，跨业务复用的部分放在 `common/`，基础控件放在 `ui/`。全量读取分页数据统一使用 `api/pagination.ts`，保持各接口原有的分页大小和筛选条件。

## 编码约定

- Vue 组件使用 `<script setup lang="ts">`，组件文件采用 PascalCase，组合式函数使用 `use` 前缀。
- 变量按业务用途命名，如 `planningJobs`、`vehicleRows`、`importAction`；布尔判断使用 `is`、`has`、`can` 或 `show` 前缀，异步状态写明正在执行的操作。
- 使用 2 空格缩进、单引号、不写语句分号，按 Prettier 配置换行，默认行宽为 100。
- 注释说明业务约束、兼容原因或异常处理；不重复描述函数名和模板结构。
- 状态、校验、请求和生命周期处理按职责集中放置，避免在页面内重复封装请求逻辑。
- 页面间距和颜色沿用现有主题；方向相关样式使用逻辑属性，并兼顾暗色主题与 RTL。

## 检查与构建

```sh
npm run lint:check     # ESLint 检查，不修改文件
npm run format:check   # 检查格式，不修改文件
npm run type-check     # Vue / TypeScript 类型检查
npm run build          # 类型检查后构建到 dist/
```

`npm run lint` 会自动修复可处理的问题，`npm run format` 会格式化源码及 Vite、ESLint 配置。

生产环境由 Web 服务器托管 `dist/`，将 `/api` 反向代理到后端，并为 history 路由配置页面回退。Vite 的开发代理只在本地开发时生效。

## 地图配置

本地地图配置写入 `.env.local`：

```dotenv
VITE_AMAP_JS_KEY=替换为高德JavaScript_API_Key
VITE_AMAP_SECURITY_JS_CODE=替换为安全密钥
```

修改后重启 Vite。生产构建使用 `VITE_AMAP_SECURITY_SERVICE_HOST` 指向自行部署的高德安全代理服务；该配置优先于本地安全密钥，仓库未提供代理服务。仓库和门店坐标使用 GCJ-02，业务时间按北京时间展示。

## 模板许可

模板许可见 [LICENSE](LICENSE)。
