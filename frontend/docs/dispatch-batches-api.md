# 配送批次前端接口与联调记录

2026-12-01。批次独立保存，前端不使用早期的 `plans` / `plan_id`，也不通过规划记录读取正式批次地图。

## 已对齐的接口

- `POST /api/v1/planning-jobs/{jobId}/adopt`：无 body，HTTP 200 返回 `{ batchId, batchNo, status, adoptedAt }`。采用成功后自动调用删除接口移除原规划记录，再进入批次详情；采用失败不发起删除。原记录已被其他请求删除时按清理完成处理；移除失败仍进入已生成批次，以右上角 3 秒警告提示采用成功、记录未移除。采用后的导航使用 replace，避免浏览器返回已删除的结果页。
- `DELETE /api/v1/planning-jobs/{jobId}`：无 body、无版本参数，成功 HTTP 204。结果页在“确认采用”旁显示“删除规划”；确认弹窗显示作业 ID。提交时禁止重复操作与关闭弹窗。成功返回规划记录并显示 3 秒成功通知，失败保留结果页并显示本地化接口错误。
- `GET /api/v1/dispatch-batches`：参数 `page`（从 1 开始）、`size`（前端 15），可选 `warehouseId` / `businessDate`（YYYY-MM-DD）/ `status`。分页返回 `{ records, page, size, total, totalPages }`。
- `GET /api/v1/dispatch-batches/{batchId}`：返回批次资料、解码后的 `warehouseSnapshot` 和 `routes`。
- `GET /api/v1/dispatch-batches/{batchId}/map-data`：返回正式路线地图快照，形状复用规划地图。
- `GET /api/v1/planning-jobs/{jobId}/map-data`：直接复用已补齐的限速、重试和地图快照能力；页面显示道路数据加载状态，不自动循环重试。

所有接口继续使用 `sessionRequest`、CSRF、Accept-Language 和 ProblemDetail。权限沿用系统管理员、仓库管理员、调度员；司机本人路线入口仍属后续模块。

批次项为：`id, batchNo, warehouseId, warehouseName, businessDate, plannedDepartureAt, routeCount, taskCount, status, adoptedByName, adoptedAt`。

详情核心结构：

```ts
warehouseSnapshot: { name: string; address: string; longitude: number; latitude: number }
routes: {
  id: number
  status: 'assigned' | 'delivering' | 'completed'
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
    taskSnapshot: DeliveryTask // 后端当前 TaskResponse 快照
    arrivalAt: string
    serviceStartAt: string
    departureAt: string
  }[]
}[]
```

正式路线的车牌、司机、门店及任务业务编号均从快照取得。前端在 `src/api/dispatchBatches.ts` 的 `batchRouteForDisplay` 中统一转换展示类型，正式路线状态保留在接口类型中，详情界面不显示状态标签。时间按带偏移的 ISO 8601 解析，统一以北京时间展示。

## 仍需补齐的字段

`GET /api/v1/planning-jobs/{jobId}/result` 仍未返回 `adoptedBatchId: number | null`。前端已经根据该字段恢复“已采用 / 查看配送批次”，但当前后端不能支持刷新后的状态恢复。不能通过自动调用采用接口、匹配路线或本地存储猜测采用关系。批次读取接口已具备，不再列为接口缺口。

## 页面行为

- 同一地图卡片内左侧地图、右侧 17rem 路线清单；显示公里数，过长内容单行省略并提供悬停全文。路线详情从右侧滑出。
- 地图高度宽屏 600px、窄屏 560px。仓库红色且没有文字标签，任务蓝色，停靠顺序数字位于地标内部。规划结果与批次详情复用相同地图组件。
- 移除车辆下拉筛选。点击路线列表项可选择并高亮对应路线，地图只显示该车；列表保留全部可选路线，灰色“Select All”全宽按钮恢复所有路线（高度 48px、字号 16px）。详情按钮缩小并独立打开抽屉；切换语言时保留批次详情的单车选择。
- 批次筛选和分页保存在 URL；详情、规划结果、浏览器返回及刷新均保留列表上下文。分页越界后修正回有效页。
- 通知统一在右上角显示 3 秒；表格无数据时保留表头并显示“暂无数据”。未安排任务为零时隐藏整个区域。

## 本轮验证

- `npm run build`（含类型检查）和全量 ESLint、前端 `git diff --check` 通过。
- 真实开发环境：使用现有账号正常登录，批次列表及筛选返回成功；第 17 条规划的真实道路地图正常显示 1 个仓库和 24 个停靠任务。单车筛选后正确保留 13 个任务及仓库；路线详情业务编号和时间列正常；控制台没有 Vue/Reka 警告。
- 真实地图地标验证：1 个红色仓库地标无可见文字；24 个蓝色任务地标数字位于 SVG 内部，外置文字标签数量为零。
- 此前联调时开发库没有配送批次，因此批次详情和分页使用独立临时测试接口补验：快照字段、正式路线状态、分页、返回上下文、语言切换保留车辆、窄屏布局均通过。未将测试数据内置到正式页面。
- 删除规划使用临时测试接口验证取消、提交禁用、防重复提交、HTTP 204 后返回记录、失败反馈；没有删除真实规划记录或实际确认采用。
- 未安装依赖，未提交或推送 Git。

## 本轮修改文件

- 接口类型与请求：`src/api/dispatchBatches.ts`、`src/api/planningJobs.ts`。
- 路线与地图：`src/components/planning/PlanningRoutes.vue`、`PlanningRouteMap.vue`。
- 页面：`src/views/Planning/BatchManagement.vue`、`BatchDetailPage.vue`、`PlanningResultPage.vue`。
- 导航、通知及双语：新增 `src/utils/batchNavigation.ts`，调整 `src/composables/useNotices.ts`、`src/i18n/en.ts`。
- 本接口与联调记录。

追加回归：真实规划页点击第二条路线后保留 13 个任务地标，列表两项都保留；键盘 Enter 切换第一条路线后显示 11 个任务地标；Select All 恢复 24 个任务。车辆下拉已移除，详情按钮高度 28px；Select All 为灰色、48px 高、16px 字号。删除成功跨页通知实测约 3.08 秒后消失，英文取消按钮已补齐。

## 采用成功后自动移除规划记录

已按用户确认，将前端采用操作改为 `adoptAndRemovePlanningJob`：POST 采用成功后再 DELETE 原规划，删除完成后使用 replace 进入已生成批次。采用失败不删除；删除返回 PLANNING_JOB_NOT_FOUND 视为已移除；其他删除失败仍进入批次并显示 3 秒警告，不能误报采用失败。请求取消后停止后续操作。

验证：使用实际 API 模块配合临时 fetch 验证成功、采用失败、删除失败、已被删除、其他 404、采用后取消、删除时取消共 7 个分支。浏览器独立测试接口验证成功采用后规划记录消失、批次详情可读，以及删除失败仍跳转批次并提示、采用失败保留当前结果页。未对真实规划执行采用或删除操作。
