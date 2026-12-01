import {
  BoxIcon,
  CartIcon,
  LayoutGridIcon,
  TaskIcon,
  TruckDeliveryIcon,
  UsersIcon,
} from '@/icons/layout'
import type { NavItem } from './types'

export const navItems: NavItem[] = [
  { icon: LayoutGridIcon, name: '工作台', path: '/' },
  { icon: BoxIcon, name: '仓库管理', path: '/warehouses' },
  { icon: UsersIcon, name: '用户管理', path: '/users' },
  { icon: CartIcon, name: '门店管理', path: '/stores' },
  { icon: TruckDeliveryIcon, name: '车辆管理', path: '/vehicles', separatorAfter: true },
  { icon: TaskIcon, name: '配送任务', path: '/tasks' },
  { icon: TruckDeliveryIcon, name: '批次管理', path: '/batches' },
]
