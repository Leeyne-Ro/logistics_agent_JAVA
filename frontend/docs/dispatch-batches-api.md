# 配送批次前端接口交接

2026-12-01。本次实现以 `frontend/src/api/dispatchBatches.ts` 为集中契约；不使用早期的 `plans` / `plan_id`，批次不依赖规划记录存在。

## 已有接口

`POST /api/v1/planning-jobs/{jobId}/adopt`，无请求 body，首次和重复采用均返回 HTTP 200：

```ts
{ batchId: number; batchNo: string; status: string; adoptedAt: string }
```

## 待补接口

- `GET /api/v1/planning-jobs/{jobId}/result`：现有结果增加 `adoptedBatchId: number | null`。前端根据服务端字段恢复“已采用”和批次入口，不将组件内存或 localStorage 当作采用依据。
- `GET /api/v1/dispatch-batches`：参数 `page`（从 1 开始）、`size`（前端 15）、可选 `warehouseId` / `businessDate`（YYYY-MM-DD）/ `status`。返回 `{ records, page, total, totalPages }`。记录字段：`id, batchNo, warehouseId, warehouseName, businessDate, plannedDepartureAt, routeCount, taskCount, status, adoptedByName, adoptedAt`。状态 `pending_departure | delivering | completed`。
- `GET /api/v1/dispatch-batches/{batchId}`：返回上面的批次字段及 `warehouseSnapshot`、`routes`。快照返回解码后的 JSON 对象，不返回 JSON 字符串；字段结构见下。
- `GET /api/v1/dispatch-batches/{batchId}/map-data`：复用规划地图返回的 `{ source, routes: [{ vehicleId, stops: [{ taskId: number | null, longitude, latitude }], segments: [ [ [longitude, latitude], ... ], ... ] }] }`。仅从正式路线快照读道路折线，不重新依赖规划记录或实时资源。

详情的 `warehouseName` / `warehouseSnapshot.name`、车牌、司机姓名、任务业务编号和门店名称应从已采用快照取值。采用人显示姓名。时间必须使用 ISO 8601 且带 `Z` 或时区偏移，前端按北京时间显示，避免数据库 UTC 无偏移字符串被浏览器按本地时间解释。

```ts
warehouseSnapshot: { name: string; address: string; longitude: number; latitude: number }
routes: {
  id: number
  vehicleId: number
  driverId: number
  plannedReturnAt: string
  distanceM: number
  totalWeightKg: number
  totalVolumeM3: number
  resourceSnapshot: {
    vehicle: { plateNumber: string }
    driver: { name: string }
  }
  stops: {
    taskId: number
    sequenceNo: number
    taskSnapshot: DeliveryTask // 当前 TaskResponse 快照，含 displayCode / storeNameSnapshot 等
    arrivalAt: string
    serviceStartAt: string
    departureAt: string
  }[]
}[]
```

资源及任务快照格式对应当前 `PlanningJobService` 写入的 `resourceSnapshot` 和 `TaskResponse.from(task)`。前端只在 API 层 `batchRouteForDisplay` 转成共用的路线展示类型，不调用车辆、司机或任务实时查询补标签。

所有接口使用现有 session、CSRF、Accept-Language 与 ProblemDetail 约定。后端需补齐仓库数据范围授权；前端沿用当前批次模块的系统管理员、仓库管理员、调度员路由权限。司机本人路线入口仍属后续模块。

道路请求错误码 `PLANNING_ROAD_DATA_UNAVAILABLE` 在前端映射为“暂时无法获取道路数据，请刷新或稍后再试”，右上角 OperationNotice 显示 3 秒，不解析后端旧中文文案，不自动循环请求。

缺少上述接口时，列表和详情通过右上角 3 秒通知反馈错误；列表保留表头，在内容区显示“暂无数据”。地图底图独立初始化。正式页面未内置模拟数据。

## 本次修改文件

- 页面：`src/views/Planning/PlanningResultPage.vue`、`BatchManagement.vue`、新增 `BatchDetailPage.vue`。
- 共用路线与地图：新增 `src/components/planning/PlanningRoutes.vue`，调整 `PlanningRouteMap.vue`。同一地图卡片内左右排列，宽屏右侧 17rem，路线行显示公里数，详情使用右侧抽屉；地图宽屏 600px、窄屏 560px。未安排任务为零时隐藏整个区域。
- API：`src/api/planningJobs.ts`，新增 `src/api/dispatchBatches.ts`。
- 路由与双语：`src/router/index.ts`、`src/i18n/en.ts`。
- 公共组件：`src/components/common/PageBreadcrumb.vue` 增加标题操作插槽；`RecordDialog.vue` 的展示说明改为可选，修复既有门店、车辆调用的类型错误，缺少说明时使用隐藏的名称描述。

## 验证记录

- `npm run build` 通过，包括 `vue-tsc --build` 类型检查及 Vite 生产构建。
- `./node_modules/.bin/eslint .` 通过（未使用全局自动修复）。`git diff --check -- frontend` 通过。
- 浏览器使用独立临时接口验证：采用确认统计、防重复提交状态、成功跳转、失败保留结果、服务端采用状态在刷新后恢复；失败及全未安排禁用采用；单车同步筛选地图和清单；路线抽屉业务任务编号、时间列对齐；批次快照展示、分页、日期筛选及空状态；中英文、深色主题、窄屏横向滚动和门店名省略；道路错误通知自动消失并保留高德底图。
- 最后回归确认：1440px 页面中地图与列表宽度为 756px / 272px；390px 页面无整体横向溢出，地图高度 560px；无未安排任务时没有该区域；新建验证标签中没有 Vue/Reka 警告。
- 模拟接口仅运行在临时独立进程，已停止，未写入正式页面或后端。真实采用和批次读取联调未完成，仍需上面的后端接口。未安装依赖，未执行 Git 提交或推送。
