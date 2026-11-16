import { locale, t } from '@/i18n'

const shanghaiTime = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
})

export function formatReceiveTime(value: string) {
  return shanghaiTime.format(new Date(value))
}

export function formatTaskDateTime(value: string) {
  return new Intl.DateTimeFormat(locale.value, {
    timeZone: 'Asia/Shanghai',
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value))
}

export function formatServiceDuration(seconds: number) {
  const minutes = Math.floor(seconds / 60)
  const remainder = seconds % 60
  return remainder === 0 ? t`${minutes} 分钟` : t`${minutes} 分 ${remainder} 秒`
}
