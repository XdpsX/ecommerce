import { validateBrandSearch } from '@/features/brands/model/brandSearch'
import { validateCategorySearch } from '@/features/categories/model/categorySearch'
import { useWorkspaceCapabilities } from '@/features/shops/components/useWorkspaceCapabilities'
import { WorkspaceSwitcher } from '@/features/shops/components/WorkspaceSwitcher'
import { cn } from '@/shared/utils'
import { Link, useRouterState } from '@tanstack/react-router'
import {
  Boxes,
  ChevronDown,
  ClipboardList,
  LayoutDashboard,
  List,
  ListTree,
  PackageSearch,
  SlidersHorizontal,
  Store,
  Tag,
  Tags,
  Undo2,
} from 'lucide-react'
import type { MouseEvent } from 'react'
import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type PrimaryNavigationProps = {
  className?: string
  onNavigate: () => void
  collapsed?: boolean
}

const navLinkClass =
  'inline-flex min-h-11 w-full items-center gap-3 rounded-md px-3 text-left text-[0.8125rem] font-medium text-muted-foreground hover:bg-hover hover:text-foreground'
const activeNavLinkClass = `${navLinkClass} bg-secondary text-secondary-foreground`

export function PrimaryNavigation({
  className,
  onNavigate,
  collapsed = false,
}: PrimaryNavigationProps) {
  const { t } = useTranslation('common')
  const { t: shopT } = useTranslation('shops')
  const capabilities = useWorkspaceCapabilities()
  const location = useRouterState({ select: (state) => state.location })
  const { href: currentHref, pathname: path } = location
  const categoryRoute =
    path === '/categories' || path.startsWith('/categories/')
  const [expanded, setExpanded] = useState(categoryRoute && !collapsed)
  const pendingFromHref = useRef<string | undefined>(undefined)
  const listId = useId()
  const selectedShopId = path.match(/^\/shops\/([^/]+)\//)?.[1]

  useEffect(() => {
    if (
      pendingFromHref.current !== undefined &&
      pendingFromHref.current !== currentHref
    ) {
      pendingFromHref.current = undefined
      onNavigate()
    }
  }, [currentHref, onNavigate])

  function trackNavigation(event: MouseEvent<HTMLAnchorElement>) {
    const target = new URL(event.currentTarget.href)
    const sameSearch =
      target.pathname === '/categories'
        ? JSON.stringify(
            validateCategorySearch(Object.fromEntries(target.searchParams)),
          ) === JSON.stringify(location.search)
        : target.pathname === '/brands'
          ? JSON.stringify(
              validateBrandSearch(Object.fromEntries(target.searchParams)),
            ) === JSON.stringify(location.search)
          : target.search === location.searchStr
    if (
      target.pathname === location.pathname &&
      sameSearch &&
      target.hash === location.hash
    ) {
      pendingFromHref.current = undefined
      onNavigate()

      return
    }
    pendingFromHref.current = currentHref
  }

  return (
    <nav
      aria-label={t('navigation.label')}
      className={cn('ml-0 grid h-auto items-stretch gap-6', className)}
    >
      {capabilities.data &&
        (capabilities.data.platform || capabilities.data.shopRead) && (
          <WorkspaceSwitcher collapsed={collapsed} />
        )}
      {capabilities.data?.platform && (
        <Link
          activeOptions={{ exact: true }}
          activeProps={{ className: activeNavLinkClass }}
          className={navLinkClass}
          onClick={trackNavigation}
          aria-label={t('navigation.dashboard')}
          title={collapsed ? t('navigation.dashboard') : undefined}
          to="/"
        >
          <LayoutDashboard
            className="size-[1.125rem] shrink-0 stroke-[1.8]"
            aria-hidden="true"
          />
          <span className={collapsed ? 'hidden' : undefined}>
            {t('navigation.dashboard')}
          </span>
        </Link>
      )}
      {capabilities.data?.shopRegistryRead && (
        <Link
          activeOptions={{ exact: false }}
          activeProps={{ className: activeNavLinkClass }}
          className={navLinkClass}
          onClick={trackNavigation}
          aria-label={shopT('list.title')}
          title={collapsed ? shopT('list.title') : undefined}
          to="/platform/shops"
          search={{
            page: 0,
            size: 20,
            sortBy: 'createdAt',
            sortDirection: 'desc',
          }}
        >
          <Store
            className="size-[1.125rem] shrink-0 stroke-[1.8]"
            aria-hidden="true"
          />
          <span className={collapsed ? 'hidden' : undefined}>
            {shopT('list.title')}
          </span>
        </Link>
      )}
      {capabilities.data?.variantOptionRead && (
        <Link
          activeOptions={{ exact: false }}
          activeProps={{ className: activeNavLinkClass }}
          className={navLinkClass}
          onClick={trackNavigation}
          aria-label={t('navigation.variantOptions')}
          title={collapsed ? t('navigation.variantOptions') : undefined}
          to="/variant-options"
          search={{ page: 0, size: 20, sortBy: 'name', sortDirection: 'asc' }}
        >
          <SlidersHorizontal
            className="size-[1.125rem] shrink-0 stroke-[1.8]"
            aria-hidden="true"
          />
          <span className={collapsed ? 'hidden' : undefined}>
            {t('navigation.variantOptions')}
          </span>
        </Link>
      )}
      {capabilities.data?.categoryRead && (
        <div
          className={cn('grid content-start gap-0.5', collapsed && 'relative')}
        >
          <button
            type="button"
            className={cn(
              navLinkClass,
              'justify-start aria-expanded:bg-muted aria-expanded:text-foreground',
              categoryRoute &&
                'bg-[color-mix(in_srgb,var(--primary)_7%,var(--card))] text-primary',
              collapsed && 'justify-center px-2',
            )}
            aria-expanded={expanded}
            aria-controls={listId}
            aria-label={t('navigation.categories')}
            title={collapsed ? t('navigation.categories') : undefined}
            onClick={() => setExpanded((value) => !value)}
          >
            <Tags
              className="size-[1.125rem] shrink-0 stroke-[1.8]"
              aria-hidden="true"
            />
            <span className={cn('flex-1', collapsed && 'hidden')}>
              {t('navigation.categories')}
            </span>
            <ChevronDown
              className={cn(
                'size-4 text-muted-foreground transition-transform duration-150 motion-reduce:transition-none',
                collapsed && 'hidden',
                expanded && 'rotate-180',
              )}
              aria-hidden="true"
            />
          </button>
          <ul
            id={listId}
            className={cn(
              'mt-0.5 ml-5 grid list-none gap-0.5 border-l border-border py-0 pl-2.5',
              collapsed &&
                'absolute top-0 left-[calc(100%+0.75rem)] z-30 mt-0 ml-0 w-56 rounded-md border bg-card p-2 shadow-[var(--shadow-overlay)]',
            )}
            hidden={!expanded}
          >
            <li>
              <Link
                activeOptions={{ exact: true }}
                activeProps={{ className: activeNavLinkClass }}
                className={`${navLinkClass} min-h-10 gap-2.5 px-2.5 text-[0.8rem]`}
                onClick={trackNavigation}
                aria-label={t('navigation.categoryList')}
                to="/categories"
              >
                <List
                  className="size-[1.125rem] shrink-0 stroke-[1.8]"
                  aria-hidden="true"
                />
                <span>{t('navigation.categoryList')}</span>
              </Link>
            </li>
            {capabilities.data.categoryWrite && (
              <li>
                <Link
                  activeOptions={{ exact: true }}
                  activeProps={{ className: activeNavLinkClass }}
                  className={`${navLinkClass} min-h-10 gap-2.5 px-2.5 text-[0.8rem]`}
                  onClick={trackNavigation}
                  aria-label={t('navigation.categoryStructure')}
                  to="/categories/structure"
                >
                  <ListTree
                    className="size-[1.125rem] shrink-0 stroke-[1.8]"
                    aria-hidden="true"
                  />
                  <span>{t('navigation.categoryStructure')}</span>
                </Link>
              </li>
            )}
          </ul>
        </div>
      )}
      {capabilities.data?.brandRead && (
        <Link
          activeOptions={{ exact: true }}
          activeProps={{ className: activeNavLinkClass }}
          className={navLinkClass}
          onClick={trackNavigation}
          aria-label={t('navigation.brands')}
          title={collapsed ? t('navigation.brands') : undefined}
          to="/brands"
          search={{
            page: 0,
            size: 20,
            sortBy: 'createdAt',
            sortDirection: 'desc',
          }}
        >
          <Tag
            className="size-[1.125rem] shrink-0 stroke-[1.8]"
            aria-hidden="true"
          />
          <span className={collapsed ? 'hidden' : undefined}>
            {t('navigation.brands')}
          </span>
        </Link>
      )}
      {capabilities.data &&
        selectedShopId &&
        (capabilities.data.productRead ||
          (capabilities.data.productWrite &&
            capabilities.data.catalogLookupRead)) && (
          <Link
            activeOptions={{ exact: false }}
            activeProps={{ className: activeNavLinkClass }}
            className={navLinkClass}
            onClick={trackNavigation}
            aria-label={t('navigation.products')}
            title={collapsed ? t('navigation.products') : undefined}
            to={
              capabilities.data.productRead
                ? '/shops/$shopId/products'
                : '/shops/$shopId/products/new'
            }
            params={{ shopId: selectedShopId }}
            search={{
              page: 0,
              size: 20,
              sortBy: 'createdAt',
              sortDirection: 'desc',
            }}
          >
            <PackageSearch
              className="size-[1.125rem] shrink-0 stroke-[1.8]"
              aria-hidden="true"
            />
            <span className={collapsed ? 'hidden' : undefined}>
              {t('navigation.products')}
            </span>
          </Link>
        )}
      {selectedShopId &&
        (capabilities.data?.inventoryRead ||
          capabilities.data?.inventoryWrite) && (
          <Link
            activeOptions={{ exact: false }}
            activeProps={{ className: activeNavLinkClass }}
            className={navLinkClass}
            onClick={trackNavigation}
            aria-label={t('navigation.inventory')}
            title={collapsed ? t('navigation.inventory') : undefined}
            to="/shops/$shopId/inventory"
            params={{ shopId: selectedShopId }}
            search={{
              page: 0,
              size: 20,
              sortBy: 'skuCode',
              sortDirection: 'asc',
            }}
          >
            <Boxes
              className="size-[1.125rem] shrink-0 stroke-[1.8]"
              aria-hidden="true"
            />
            <span className={collapsed ? 'hidden' : undefined}>
              {t('navigation.inventory')}
            </span>
          </Link>
        )}
      {selectedShopId &&
        (capabilities.data?.orderRead || capabilities.data?.orderWrite) && (
          <Link
            activeOptions={{ exact: false, includeSearch: false }}
            activeProps={{ className: activeNavLinkClass }}
            className={navLinkClass}
            onClick={trackNavigation}
            aria-label={t('navigation.orders')}
            title={collapsed ? t('navigation.orders') : undefined}
            to="/shops/$shopId/orders"
            params={{ shopId: selectedShopId }}
            search={{
              page: 0,
              size: 20,
              sort: 'createdAt',
              direction: 'desc',
            }}
          >
            <ClipboardList
              className="size-[1.125rem] shrink-0 stroke-[1.8]"
              aria-hidden="true"
            />
            <span className={collapsed ? 'hidden' : undefined}>
              {t('navigation.orders')}
            </span>
          </Link>
        )}
      {selectedShopId &&
        (capabilities.data?.afterSalesRead ||
          capabilities.data?.afterSalesWrite) && (
          <Link
            activeOptions={{ exact: false, includeSearch: false }}
            activeProps={{ className: activeNavLinkClass }}
            className={navLinkClass}
            onClick={trackNavigation}
            aria-label={t('navigation.afterSales')}
            title={collapsed ? t('navigation.afterSales') : undefined}
            to="/shops/$shopId/after-sales"
            params={{ shopId: selectedShopId }}
            search={{
              page: 0,
              size: 20,
              sort: 'createdAt',
              direction: 'desc',
            }}
          >
            <Undo2
              className="size-[1.125rem] shrink-0 stroke-[1.8]"
              aria-hidden="true"
            />
            <span className={collapsed ? 'hidden' : undefined}>
              {t('navigation.afterSales')}
            </span>
          </Link>
        )}
    </nav>
  )
}
