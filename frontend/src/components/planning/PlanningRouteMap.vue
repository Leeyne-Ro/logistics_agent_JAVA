<script lang="ts">
import type { MapCoordinate } from '@/api/planningJobs'

type AmapOverlay = object

interface AmapMap {
  add(overlays: AmapOverlay[]): void
  clearMap(): void
  destroy(): void
  setFitView(
    overlays: AmapOverlay[],
    immediately: boolean,
    padding: number[],
    maxZoom: number,
  ): void
}

interface AmapSdk {
  Map: new (
    container: HTMLElement,
    options: { center: MapCoordinate; zoom: number; viewMode: '2D' },
  ) => AmapMap
  Marker: new (options: {
    position: MapCoordinate
    title: string
    content: HTMLElement
    anchor: 'bottom-center'
    zIndex: number
  }) => AmapOverlay
  Polyline: new (options: {
    path: MapCoordinate[]
    strokeColor: string
    strokeWeight: number
    showDir: boolean
  }) => AmapOverlay
}

type AmapWindow = Window & {
  AMap?: AmapSdk
  _AMapSecurityConfig?: { serviceHost: string } | { securityJsCode: string }
  __logisticsAmapReady?: () => void
}

let sdkRequest: Promise<AmapSdk> | undefined

function loadAmap(key: string, security: NonNullable<AmapWindow['_AMapSecurityConfig']>) {
  const browser = window as AmapWindow
  if (browser.AMap) return Promise.resolve(browser.AMap)
  if (sdkRequest) return sdkRequest

  browser._AMapSecurityConfig = security
  sdkRequest = new Promise<AmapSdk>((resolve, reject) => {
    const script = document.createElement('script')
    const finish = () => {
      window.clearTimeout(timeout)
      delete browser.__logisticsAmapReady
      script.remove()
      script.onerror = null
    }
    const fail = () => {
      finish()
      reject(new Error('AMap SDK failed to initialize'))
    }
    const timeout = window.setTimeout(fail, 12_000)
    browser.__logisticsAmapReady = () => {
      const sdk = browser.AMap
      if (!sdk) {
        fail()
        return
      }
      finish()
      resolve(sdk)
    }
    script.async = true
    script.src = `https://webapi.amap.com/maps?v=2.0&key=${encodeURIComponent(key)}&callback=__logisticsAmapReady`
    script.onerror = fail
    document.head.append(script)
  }).catch((error: unknown) => {
    sdkRequest = undefined
    throw error
  })
  return sdkRequest
}
</script>

<script setup lang="ts">
import { onMounted, ref, shallowRef, watch } from 'vue'
import { ApiError, errorMessage } from '@/api/client'
import OperationNotice, {
  type OperationNoticeMessage,
} from '@/components/common/OperationNotice.vue'
import { getPlanningJobMapData, type PlanningMapRoute } from '@/api/planningJobs'
import { getDispatchBatchMapData } from '@/api/dispatchBatches'
import FeedbackNotice from '@/components/common/FeedbackNotice.vue'
import { locale, t } from '@/i18n'

const props = defineProps<{
  jobId?: number
  batchId?: number
  selectedVehicle: string
  showRoutes: boolean
  taskLabels?: Record<number, string>
}>()
const mapContainer = ref<HTMLDivElement | null>(null)
const mapRoutes = shallowRef<PlanningMapRoute[]>([])
const loadingMap = ref(false)
const loadingRoutes = ref(false)
const mapLoadError = ref('')
const notice = ref<OperationNoticeMessage | null>(null)
const isMapReady = ref(false)
const reloadKey = ref(0)
const routeColors = ['#465fff', '#00845a', '#c65c14', '#9d42ae', '#bc334a', '#177698']

let map: AmapMap | undefined
let amapSdk: AmapSdk | undefined

function markerContent(depot: boolean, number: string, title: string) {
  const content = document.createElement('div')
  content.className = `h-10 w-8 ${depot ? 'text-error-500' : 'text-brand-500'}`
  content.dataset.mapMarker = depot ? 'warehouse' : 'stop'
  content.setAttribute('role', 'img')
  content.setAttribute('aria-label', depot ? t('仓库') : `${number}. ${title}`)

  const namespace = 'http://www.w3.org/2000/svg'
  const svg = document.createElementNS(namespace, 'svg')
  svg.setAttribute('viewBox', '0 0 32 40')
  svg.setAttribute('class', 'size-full overflow-visible')
  svg.setAttribute('aria-hidden', 'true')
  const pin = document.createElementNS(namespace, 'path')
  pin.setAttribute(
    'd',
    'M16 1C8.27 1 2 7.27 2 15c0 10 14 24 14 24s14-14 14-24C30 7.27 23.73 1 16 1Z',
  )
  pin.setAttribute('fill', 'currentColor')
  pin.setAttribute('stroke', 'white')
  pin.setAttribute('stroke-width', '1.5')
  svg.append(pin)

  if (depot) {
    const center = document.createElementNS(namespace, 'circle')
    center.setAttribute('cx', '16')
    center.setAttribute('cy', '15')
    center.setAttribute('r', '4')
    center.setAttribute('fill', 'white')
    svg.append(center)
  } else {
    const text = document.createElementNS(namespace, 'text')
    text.setAttribute('x', '16')
    text.setAttribute('y', '15.5')
    text.setAttribute('text-anchor', 'middle')
    text.setAttribute('dominant-baseline', 'central')
    text.setAttribute('font-size', number.length > 2 ? '10' : '12')
    text.setAttribute('font-weight', '700')
    text.setAttribute('fill', 'white')
    text.textContent = number
    svg.append(text)
  }
  content.append(svg)
  return content
}

function drawRoutes() {
  if (!map || !amapSdk) return
  const amap = amapSdk
  const overlays: AmapOverlay[] = []
  let depotAdded = false

  mapRoutes.value.forEach((route, routeIndex) => {
    if (props.selectedVehicle !== 'all' && props.selectedVehicle !== String(route.vehicleId)) return

    for (const path of route.segments) {
      if (path.length < 2) continue
      overlays.push(
        new amap.Polyline({
          path,
          strokeColor: routeColors[routeIndex % routeColors.length] ?? '#465fff',
          strokeWeight: 5,
          showDir: true,
        }),
      )
    }

    let stopNumber = 0
    for (const stop of route.stops) {
      const depot = stop.taskId === null
      if (depot && depotAdded) continue
      if (depot) depotAdded = true
      const number = depot ? '' : String(++stopNumber)
      const title = depot ? '' : props.taskLabels?.[stop.taskId!] || t('任务')
      overlays.push(
        new amap.Marker({
          position: [stop.longitude, stop.latitude],
          title,
          content: markerContent(depot, number, title),
          anchor: 'bottom-center',
          zIndex: depot ? 200 : 100,
        }),
      )
    }
  })

  map.clearMap()
  if (overlays.length) {
    map.add(overlays)
    map.setFitView(overlays, true, [40, 40, 40, 40], 16)
  }
}

onMounted(() => {
  watch(
    reloadKey,
    async (_value, _previous, onCleanup) => {
      let cancelled = false
      onCleanup(() => {
        cancelled = true
        isMapReady.value = false
        map?.destroy()
        map = undefined
        amapSdk = undefined
      })
      loadingMap.value = true
      mapLoadError.value = ''

      const key = import.meta.env.VITE_AMAP_JS_KEY?.trim()
      const serviceHost = import.meta.env.VITE_AMAP_SECURITY_SERVICE_HOST?.trim()
      const localSecurityCode = import.meta.env.DEV
        ? import.meta.env.VITE_AMAP_SECURITY_JS_CODE?.trim()
        : undefined
      const security = serviceHost
        ? { serviceHost }
        : localSecurityCode
          ? { securityJsCode: localSecurityCode }
          : undefined

      if (!key || !security) {
        mapLoadError.value = t('尚未配置高德地图。')
        loadingMap.value = false
        return
      }

      try {
        const loadedSdk = await loadAmap(key, security)
        if (cancelled || !mapContainer.value) return
        amapSdk = loadedSdk
        map = new loadedSdk.Map(mapContainer.value, {
          center: [119.273854, 26.035858],
          viewMode: '2D',
          zoom: 12,
        })
        isMapReady.value = true
      } catch {
        if (!cancelled) mapLoadError.value = t('无法加载路线地图。')
      } finally {
        if (!cancelled) loadingMap.value = false
      }
    },
    { immediate: true },
  )
})

watch(
  [() => props.jobId, () => props.batchId, () => props.showRoutes, isMapReady],
  async ([jobId, batchId, showRoutes, ready], _previous, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    mapRoutes.value = []
    notice.value = null
    loadingRoutes.value = false
    if (!ready || !showRoutes || (!jobId && !batchId)) {
      map?.clearMap()
      return
    }

    loadingRoutes.value = true
    try {
      const data = batchId
        ? await getDispatchBatchMapData(batchId, controller.signal)
        : await getPlanningJobMapData(jobId!, controller.signal)
      if (controller.signal.aborted) return
      mapRoutes.value = data.routes
      drawRoutes()
    } catch (error) {
      if (!controller.signal.aborted) {
        notice.value = {
          variant: 'destructive',
          message:
            error instanceof ApiError && error.code === 'PLANNING_ROAD_DATA_UNAVAILABLE'
              ? t('暂时无法获取道路数据，请刷新或稍后再试')
              : errorMessage(error, t('暂时无法获取道路数据，请刷新或稍后再试')),
        }
      }
    } finally {
      if (!controller.signal.aborted) loadingRoutes.value = false
    }
  },
  { immediate: true },
)
watch([() => props.selectedVehicle, () => props.taskLabels, locale], drawRoutes)
</script>

<template>
  <p
    v-if="loadingMap || loadingRoutes"
    role="status"
    class="text-sm text-gray-500 dark:text-gray-400"
  >
    {{ loadingMap ? t('正在加载地图…') : t('正在加载道路路线…') }}
  </p>
  <OperationNotice v-model="notice" />
  <FeedbackNotice v-if="mapLoadError" variant="destructive" :message="mapLoadError" />
  <div
    ref="mapContainer"
    class="h-[560px] w-full overflow-hidden rounded-xl sm:h-[600px]"
    :aria-label="t('路线地图')"
    :aria-busy="loadingMap || loadingRoutes"
  />
</template>
