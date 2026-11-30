import type { CategoryTreeNode } from '../model/categoryTree'
import type { StructureProjection } from '../model/structureDraft'
import type { TreeNode } from '@/shared/api/generated/model'
import { Button } from '@/shared/components/ui/button'
import type { TFunction } from 'i18next'
import { ChevronDown, ChevronRight, Equal } from 'lucide-react'
import { type RefObject, useRef, useState } from 'react'

export type CategoryDropPlacement = 'before' | 'inside' | 'after'

export type CategoryDropAnchor = {
  targetId: string
  position: 'before' | 'after'
}

function dropPlacement(
  row: HTMLElement,
  clientY: number,
): CategoryDropPlacement {
  const bounds = row.getBoundingClientRect()
  if (bounds.height === 0) return 'inside'
  const offset = (clientY - bounds.top) / bounds.height

  return offset < 0.25 ? 'before' : offset > 0.75 ? 'after' : 'inside'
}

type CategoryTreeRowsProps = {
  nodes: CategoryTreeNode[]
  expanded: Set<string>
  onToggle: (id: string) => void
  onMove: (node: TreeNode) => void
  onOrder: (node: TreeNode, siblings: TreeNode[], delta: number) => void
  onDelete: (node: TreeNode) => void
  editing: boolean
  projection: StructureProjection
  onDropMove: (
    categoryId: string,
    parentId: string | null,
    anchor?: CategoryDropAnchor,
  ) => void
  pending: boolean
  t: TFunction<'categories'>
  locale: string
}

type DropTarget = {
  id: string
  name: string
  position: CategoryDropPlacement
  indent: number
}

function resolveDrop(
  row: HTMLElement,
  clientX: number,
  clientY: number,
  node: CategoryTreeNode,
  level: number,
  ancestors: CategoryTreeNode[],
  rootPointerX: number | undefined,
) {
  const position = dropPlacement(row, clientY)
  if (position === 'inside')
    return {
      id: node.category.id,
      name: node.category.name,
      position,
      parentId: node.category.id,
      indent: 0,
    }
  const label = row
    .querySelector('[data-category-label]')
    ?.getBoundingClientRect()
  const handle = row
    .querySelector('[data-category-drag-handle]')
    ?.getBoundingClientRect()
  const origin =
    rootPointerX ??
    (handle && handle.width > 0
      ? handle.left + handle.width / 2 - level * 24
      : undefined)
  const desiredLevel =
    origin !== undefined
      ? Math.max(0, Math.min(level, Math.round((clientX - origin) / 24)))
      : level
  const target =
    desiredLevel === level ? node : (ancestors[desiredLevel] ?? node)
  const indent = label
    ? Math.max(
        0,
        label.left -
          row.getBoundingClientRect().left -
          (level - desiredLevel) * 24,
      )
    : 0

  return {
    id: target.category.id,
    name: target.category.name,
    position: target === node ? position : ('after' as const),
    parentId: target.category.parentId ?? null,
    indent,
  }
}

function dropIndicator(
  nodes: CategoryTreeNode[],
  expanded: Set<string>,
  target: DropTarget | undefined,
  draggedId: string | undefined,
): DropTarget | undefined {
  if (!target || target.position !== 'after') return target
  const find = (items: CategoryTreeNode[]): CategoryTreeNode | undefined => {
    for (const node of items) {
      if (node.category.id === target.id) return node
      const child = find(node.children)
      if (child) return child
    }
  }
  const destination = find(nodes)
  if (!destination) return undefined
  let last: CategoryTreeNode | undefined
  const visit = (node: CategoryTreeNode) => {
    // The dragged branch will leave this position when dropped. Its current
    // rows must not push the insertion marker below the remaining siblings.
    if (node.category.id === draggedId) return
    last = node
    if (expanded.has(node.category.id)) node.children.forEach(visit)
  }
  visit(destination)

  return last ? { ...target, id: last.category.id } : undefined
}

export function CategoryTreeRows(props: CategoryTreeRowsProps) {
  const [dropTarget, setDropTarget] = useState<DropTarget>()
  const [draggedId, setDraggedId] = useState<string>()
  const dragOrigin = useRef<number | undefined>(undefined)
  const indicator = dropIndicator(
    props.nodes,
    props.expanded,
    dropTarget,
    draggedId,
  )

  return (
    <>
      {props.editing && (
        <div
          role="status"
          aria-live="polite"
          className="flex h-8 items-center px-3 text-sm font-medium text-primary"
        >
          <span className="truncate">
            {dropTarget
              ? props.t(`structure.drop${dropTarget.position}`, {
                  name: dropTarget.name,
                })
              : ''}
          </span>
        </div>
      )}
      <CategoryTreeBranch
        {...props}
        level={0}
        ancestors={[]}
        dropTarget={dropTarget}
        setDropTarget={setDropTarget}
        dragOrigin={dragOrigin}
        indicator={indicator}
        setDraggedId={setDraggedId}
      />
    </>
  )
}

function CategoryTreeBranch({
  nodes,
  expanded,
  onToggle,
  onMove,
  onOrder,
  onDelete,
  editing,
  projection,
  onDropMove,
  pending,
  t,
  locale,
  level,
  ancestors,
  dropTarget,
  setDropTarget,
  dragOrigin,
  indicator,
  setDraggedId,
}: CategoryTreeRowsProps & {
  level: number
  ancestors: CategoryTreeNode[]
  dropTarget: DropTarget | undefined
  setDropTarget: (target: DropTarget | undefined) => void
  dragOrigin: RefObject<number | undefined>
  indicator: DropTarget | undefined
  setDraggedId: (id: string | undefined) => void
}) {
  const visibleSiblings = nodes.filter(
    (node) => projection === 'ALL' || node.effectivelyVisible,
  )

  return (
    <ul
      className="m-0 list-none p-0"
      onDragLeave={
        level === 0
          ? (event) => {
              if (
                !(event.relatedTarget instanceof Node) ||
                !event.currentTarget.contains(event.relatedTarget)
              )
                setDropTarget(undefined)
            }
          : undefined
      }
    >
      {nodes.map((node, index) => {
        const isExpanded = expanded.has(node.category.id)

        return (
          <li key={node.category.id} className="relative">
            <div
              draggable={editing && !pending}
              onDragStart={(event) => {
                if (!editing || pending) return
                if (
                  !(event.target instanceof Element) ||
                  !event.target.closest('[data-category-drag-handle]')
                ) {
                  event.preventDefault()

                  return
                }
                event.stopPropagation()
                dragOrigin.current = event.clientX - level * 24
                setDraggedId(node.category.id)
                event.dataTransfer.setData('text/category-id', node.category.id)
                event.dataTransfer.effectAllowed = 'move'
                const row = event.currentTarget
                const bounds = row.getBoundingClientRect()
                event.dataTransfer.setDragImage(
                  row,
                  Math.max(
                    0,
                    Math.min(bounds.width, event.clientX - bounds.left),
                  ),
                  Math.max(
                    0,
                    Math.min(bounds.height, event.clientY - bounds.top),
                  ),
                )
              }}
              onDragEnd={() => {
                setDropTarget(undefined)
                setDraggedId(undefined)
                dragOrigin.current = undefined
              }}
              onDragOver={(event) => {
                if (
                  !editing ||
                  pending ||
                  !event.dataTransfer.types.includes('text/category-id')
                )
                  return
                event.preventDefault()
                event.stopPropagation()
                event.dataTransfer.dropEffect = 'move'
                setDropTarget(
                  resolveDrop(
                    event.currentTarget,
                    event.clientX,
                    event.clientY,
                    node,
                    level,
                    ancestors,
                    dragOrigin.current,
                  ),
                )
              }}
              onDrop={(event) => {
                if (!editing || pending) return
                event.preventDefault()
                event.stopPropagation()
                setDropTarget(undefined)
                const draggedId = event.dataTransfer.getData('text/category-id')
                setDraggedId(undefined)
                if (!draggedId) return
                const intent = resolveDrop(
                  event.currentTarget,
                  event.clientX,
                  event.clientY,
                  node,
                  level,
                  ancestors,
                  dragOrigin.current,
                )
                dragOrigin.current = undefined
                if (intent.id === draggedId) return
                if (intent.position === 'inside') {
                  onDropMove(draggedId, intent.parentId)
                } else {
                  onDropMove(draggedId, intent.parentId, {
                    targetId: intent.id,
                    position: intent.position,
                  })
                }
              }}
              data-drop-position={
                dropTarget?.id === node.category.id
                  ? dropTarget.position
                  : undefined
              }
              className="relative grid min-w-[64rem] grid-cols-[minmax(20rem,1fr)_6rem_5rem_6rem_7rem_19rem] items-center gap-3 border-b border-border px-3 py-2 text-[0.8125rem] hover:bg-muted/40 data-[drop-position=inside]:bg-accent data-[drop-position=inside]:outline-2 data-[drop-position=inside]:-outline-offset-2 data-[drop-position=inside]:outline-primary"
            >
              {dropTarget?.id === node.category.id &&
                dropTarget.position === 'before' && (
                  <span
                    aria-hidden="true"
                    className="pointer-events-none absolute top-0 right-0 z-10 h-0.5 bg-primary"
                    style={{ left: dropTarget.indent }}
                  />
                )}
              {indicator?.id === node.category.id &&
                indicator.position === 'after' && (
                  <span
                    aria-hidden="true"
                    data-category-drop-indicator="after"
                    className="pointer-events-none absolute right-0 bottom-0 z-10 h-0.5 bg-primary"
                    style={{ left: indicator.indent }}
                  />
                )}
              <div
                className="relative flex min-w-0 items-center gap-3"
                style={{ paddingLeft: level * 24 }}
              >
                {level > 0 && (
                  <>
                    <span
                      aria-hidden="true"
                      className="absolute inset-y-0 border-l border-border"
                      style={{ left: 16 + (level - 1) * 24 }}
                    />
                    <span
                      aria-hidden="true"
                      className="absolute top-1/2 w-3 border-t border-border"
                      style={{ left: 16 + (level - 1) * 24 }}
                    />
                  </>
                )}
                {node.children.length > 0 ? (
                  <button
                    type="button"
                    className="grid size-8 shrink-0 place-items-center rounded-md border-0 bg-transparent text-foreground hover:enabled:bg-muted disabled:text-border [&_svg]:size-4"
                    aria-expanded={isExpanded}
                    aria-label={
                      isExpanded ? t('actions.collapse') : t('actions.expand')
                    }
                    onClick={() => onToggle(node.category.id)}
                  >
                    {isExpanded ? (
                      <ChevronDown aria-hidden="true" />
                    ) : (
                      <ChevronRight aria-hidden="true" />
                    )}
                  </button>
                ) : (
                  <span className="size-8 shrink-0" aria-hidden="true" />
                )}
                {editing && (
                  <button
                    type="button"
                    draggable={!pending}
                    data-category-drag-handle=""
                    disabled={pending}
                    aria-label={t('actions.dragCategory', {
                      name: node.category.name,
                    })}
                    aria-keyshortcuts="ArrowUp ArrowDown"
                    className="grid size-8 shrink-0 cursor-grab place-items-center rounded-md text-muted-foreground hover:bg-muted hover:text-foreground active:cursor-grabbing disabled:cursor-not-allowed disabled:opacity-50"
                    onKeyDown={(event) => {
                      if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown')
                        return
                      event.preventDefault()
                      onOrder(
                        node,
                        visibleSiblings,
                        event.key === 'ArrowUp' ? -1 : 1,
                      )
                    }}
                  >
                    <Equal className="size-4" aria-hidden="true" />
                  </button>
                )}
                <div className="relative grid min-w-0 gap-0.5">
                  <strong
                    data-category-label=""
                    title={node.category.name}
                    className="overflow-hidden text-ellipsis whitespace-nowrap"
                  >
                    {node.category.name}
                  </strong>
                  <span className="overflow-hidden text-xs font-normal text-ellipsis whitespace-nowrap text-muted-foreground">
                    {node.category.slug}
                  </span>
                </div>
              </div>
              <span
                className={`inline-flex justify-self-start rounded-md bg-muted px-2 py-1 text-xs whitespace-nowrap text-muted-foreground ${node.category.status === 'ACTIVE' ? 'text-primary' : ''}`}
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
                {editing && (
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
                )}
                {editing && (
                  <Button
                    variant="outline"
                    disabled={pending || index === 0}
                    aria-label={t('actions.moveUp', {
                      name: node.category.name,
                    })}
                    onClick={() => onOrder(node, visibleSiblings, -1)}
                  >
                    {t('actions.moveUpShort')}
                  </Button>
                )}
                {editing && (
                  <Button
                    variant="outline"
                    disabled={pending || index === visibleSiblings.length - 1}
                    aria-label={t('actions.moveDown', {
                      name: node.category.name,
                    })}
                    onClick={() => onOrder(node, visibleSiblings, 1)}
                  >
                    {t('actions.moveDownShort')}
                  </Button>
                )}
                {!editing && (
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
                )}
              </div>
            </div>
            {isExpanded && node.children.length > 0 && (
              <CategoryTreeBranch
                nodes={node.children}
                expanded={expanded}
                onToggle={onToggle}
                onMove={onMove}
                onOrder={onOrder}
                onDelete={onDelete}
                editing={editing}
                projection={projection}
                onDropMove={onDropMove}
                pending={pending}
                t={t}
                locale={locale}
                level={level + 1}
                ancestors={[...ancestors, node]}
                dropTarget={dropTarget}
                setDropTarget={setDropTarget}
                dragOrigin={dragOrigin}
                indicator={indicator}
                setDraggedId={setDraggedId}
              />
            )}
          </li>
        )
      })}
    </ul>
  )
}
