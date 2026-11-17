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
    label: { content: string; direction: 'top' }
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
import { errorMessage } from '@/api/client'
import { getPlanningJobMapData, type PlanningMapRoute } from '@/api/planningJobs'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { locale, t } from '@/i18n'

const props = defineProps<{
  jobId: number
  selectedVehicle: string
  showRoutes: boolean
}>()
const container = ref<HTMLDivElement | null>(null)
const mapRoutes = shallowRef<PlanningMapRoute[]>([])
const loading = ref(false)
const loadError = ref('')
const routeError = ref('')
const mapReady = ref(false)
const refresh = ref(0)
const routeColors = ['#465fff', '#00845a', '#c65c14', '#9d42ae', '#bc334a', '#177698']

let map: AmapMap | undefined
let sdk: AmapSdk | undefined

function drawRoutes() {
  if (!map || !sdk) return
  const amap = sdk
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
      const label = depot ? t('仓库') : String(++stopNumber)
      overlays.push(
        new amap.Marker({
          position: [stop.longitude, stop.latitude],
          title: depot ? label : t`任务 #${stop.taskId}`,
          label: { content: label, direction: 'top' },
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
    refresh,
    async (_value, _previous, onCleanup) => {
      let cancelled = false
      onCleanup(() => {
        cancelled = true
        mapReady.value = false
        map?.destroy()
        map = undefined
        sdk = undefined
      })
      loading.value = true
      loadError.value = ''
      routeError.value = ''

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
        loadError.value = t('尚未配置高德地图。')
        loading.value = false
        return
      }

      try {
        const loadedSdk = await loadAmap(key, security)
        if (cancelled || !container.value) return
        sdk = loadedSdk
        map = new loadedSdk.Map(container.value, {
          center: [119.273854, 26.035858],
          viewMode: '2D',
          zoom: 12,
        })
        mapReady.value = true
      } catch {
        if (!cancelled) loadError.value = t('无法加载路线地图。')
      } finally {
        if (!cancelled) loading.value = false
      }
    },
    { immediate: true },
  )
})

watch(
  [() => props.jobId, () => props.showRoutes, mapReady],
  async ([id, showRoutes, ready], _previous, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    mapRoutes.value = []
    routeError.value = ''
    map?.clearMap()
    if (!ready || !showRoutes) return

    try {
      const data = await getPlanningJobMapData(id, controller.signal)
      if (controller.signal.aborted) return
      mapRoutes.value = data.routes
      drawRoutes()
    } catch (error) {
      if (!controller.signal.aborted) {
        routeError.value = errorMessage(error, t('无法加载路线地图。'))
      }
    }
  },
  { immediate: true },
)
watch([() => props.selectedVehicle, locale], drawRoutes)
</script>

<template>
  <p v-if="loading" role="status" class="text-sm text-gray-500 dark:text-gray-400">
    {{ t('正在加载地图…') }}
  </p>
  <Alert v-if="loadError || routeError" variant="destructive">
    <AlertDescription>{{ loadError || routeError }}</AlertDescription>
    <Button class="mt-2 w-fit" variant="outline" size="sm" @click="refresh++">
      {{ t('重试') }}
    </Button>
  </Alert>
  <div
    ref="container"
    class="h-[480px] w-full overflow-hidden rounded-xl"
    :aria-label="t('路线地图')"
    :aria-busy="loading"
  />
</template>
