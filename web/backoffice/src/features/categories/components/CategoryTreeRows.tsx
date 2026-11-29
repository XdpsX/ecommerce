import type { CategoryTreeNode } from '../model/categoryTree'
import type { TreeNode } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import type { TFunction } from 'i18next'
import { ChevronDown, ChevronRight, Circle } from 'lucide-react'

export function CategoryTreeRows({
  nodes,
  expanded,
  onToggle,
  onMove,
  onOrder,
  onDelete,
  pending,
  t,
  locale,
}: {
  nodes: CategoryTreeNode[]
  expanded: Set<string>
  onToggle: (id: string) => void
  onMove: (node: TreeNode) => void
  onOrder: (node: TreeNode, siblings: CategoryTreeNode[], delta: number) => void
  onDelete: (node: TreeNode) => void
  pending: boolean
  t: TFunction<'categories'>
  locale: string
}) {
  return (
    <ul className="m-0 list-none pl-5">
      {nodes.map((node, index) => {
        const isExpanded = expanded.has(node.category.id)

        return (
          <li key={node.category.id}>
            <div className="grid min-w-[60rem] grid-cols-[2rem_minmax(12rem,1fr)_auto_auto_auto_7rem_minmax(19rem,auto)] items-center gap-3 border-b border-border px-3 py-2 text-[0.8125rem]">
              <button
                type="button"
                className="grid size-8 place-items-center rounded-md border-0 bg-transparent text-foreground hover:enabled:bg-muted disabled:text-border [&_svg]:size-4"
                aria-expanded={isExpanded}
                aria-label={
                  isExpanded ? t('actions.collapse') : t('actions.expand')
                }
                disabled={node.children.length === 0}
                onClick={() => onToggle(node.category.id)}
              >
                {node.children.length > 0 ? (
                  isExpanded ? (
                    <ChevronDown aria-hidden="true" />
                  ) : (
                    <ChevronRight aria-hidden="true" />
                  )
                ) : (
                  <Circle aria-hidden="true" />
                )}
              </button>
              <div className="grid min-w-0 gap-0.5">
                <strong className="overflow-hidden text-ellipsis whitespace-nowrap">
                  {node.category.name}
                </strong>
                <span className="overflow-hidden text-xs font-normal text-ellipsis whitespace-nowrap text-muted-foreground">
                  {node.category.slug}
                </span>
              </div>
              <span
                className={`inline-flex rounded-md bg-muted px-2 py-1 text-xs whitespace-nowrap text-muted-foreground ${node.category.status === 'ACTIVE' ? 'text-primary' : ''}`}
              >
                {t(`values.${node.category.status}`)}
              </span>
              <span>{t(`values.${node.category.visibility}`)}</span>
              <span
                className={
                  node.effectivelyVisible
                    ? 'text-primary'
                    : 'text-muted-foreground'
                }
              >
                {node.effectivelyVisible
                  ? t('values.visible')
                  : t('values.hidden')}
              </span>
              <time dateTime={node.category.updatedAt}>
                {new Intl.DateTimeFormat(locale, {
                  dateStyle: 'medium',
                }).format(new Date(node.category.updatedAt))}
              </time>
              <div className="flex flex-wrap items-center justify-start gap-3">
                <Button
                  variant="outline"
                  disabled={pending}
                  aria-label={t('actions.moveCategory', {
                    name: node.category.name,
                  })}
                  onClick={() => onMove(node)}
                >
                  {t('actions.move')}
                </Button>
                <Button
                  variant="outline"
                  disabled={pending || index === 0}
                  aria-label={t('actions.moveUp', { name: node.category.name })}
                  onClick={() => onOrder(node, nodes, -1)}
                >
                  {t('actions.moveUpShort')}
                </Button>
                <Button
                  variant="outline"
                  disabled={pending || index === nodes.length - 1}
                  aria-label={t('actions.moveDown', {
                    name: node.category.name,
                  })}
                  onClick={() => onOrder(node, nodes, 1)}
                >
                  {t('actions.moveDownShort')}
                </Button>
                <Button
                  variant="destructive"
                  disabled={pending}
                  aria-label={t('actions.deleteCategory', {
                    name: node.category.name,
                  })}
                  onClick={() => onDelete(node)}
                >
                  {t('actions.delete')}
                </Button>
              </div>
            </div>
            {isExpanded && node.children.length > 0 && (
              <CategoryTreeRows
                nodes={node.children}
                expanded={expanded}
                onToggle={onToggle}
                onMove={onMove}
                onOrder={onOrder}
                onDelete={onDelete}
                pending={pending}
                t={t}
                locale={locale}
              />
            )}
          </li>
        )
      })}
    </ul>
  )
}
