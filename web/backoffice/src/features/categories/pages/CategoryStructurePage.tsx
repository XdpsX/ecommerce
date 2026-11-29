import { invalidateCategories, useCategoryStructure } from '../api/categories'
import { CategoryTreeRows } from '../components/CategoryTreeRows'
import {
  buildCategoryTree,
  categoryBreadcrumb,
  categoryDescendantIds,
  categorySubtreeHeight,
  type CategoryTreeNode,
} from '../model/categoryTree'
import { ApiError } from '@/shared/api/client'
import {
  deleteCategory,
  moveCategory,
  reorderCategorySiblings,
} from '@/shared/api/generated/backoffice'
import type { TreeNode } from '@/shared/api/generated/model'
import { Button, buttonVariants } from '@/shared/components/ui/button'
import { useQueryClient } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'

type OrderConfirmation = {
  parentId: string | null
  ids: string[]
  revision: number
  movedId: string
  delta: number
}
type MoveDraft = { node: TreeNode; revision: number; version: number }
const emptyNodes: TreeNode[] = []
const categoryStateClass =
  'grid justify-items-start gap-3 border-y border-border bg-card px-6 py-8'
const categoryAlertClass =
  'rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3.5 py-3 text-sm text-destructive'
const categorySkeletonClass =
  'h-11 animate-pulse rounded-md bg-muted motion-reduce:animate-none'
const dialogLabelClass =
  'grid min-w-36 flex-[1_1_9rem] gap-1.5 text-[0.8125rem] font-medium text-foreground'
const dialogControlClass =
  'min-h-10 w-full rounded-md border border-input bg-card px-2.5 py-2 text-sm text-foreground focus-visible:border-ring focus-visible:outline-3 focus-visible:outline-ring/30 focus-visible:outline-offset-1'

export function CategoryStructurePage() {
  const { t, i18n } = useTranslation('categories')
  const queryClient = useQueryClient()
  const structure = useCategoryStructure()
  const nodes = structure.data?.categories ?? emptyNodes
  const tree = useMemo(() => buildCategoryTree(nodes), [nodes])
  const [collapsed, setCollapsed] = useState<Set<string>>(() => new Set())
  const expanded = useMemo(
    () =>
      new Set(
        nodes
          .map((node) => node.category.id)
          .filter((id) => !collapsed.has(id)),
      ),
    [collapsed, nodes],
  )
  const [moving, setMoving] = useState<MoveDraft>()
  const [parentSearch, setParentSearch] = useState('')
  const [selectedParent, setSelectedParent] = useState<string | null>(null)
  const [orderConfirmation, setOrderConfirmation] =
    useState<OrderConfirmation>()
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const moveDialog = useRef<HTMLDialogElement>(null)
  const orderDialog = useRef<HTMLDialogElement>(null)

  useEffect(() => {
    if (moving) moveDialog.current?.showModal()
  }, [moving])
  useEffect(() => {
    if (orderConfirmation) orderDialog.current?.showModal()
  }, [orderConfirmation])

  const refresh = () => invalidateCategories(queryClient)
  const toggle = (id: string) =>
    setCollapsed((current) => {
      const next = new Set(current)
      if (next.has(id)) next.delete(id)
      else next.add(id)

      return next
    })
  const errorText = (caught: unknown) =>
    caught instanceof ApiError && caught.status === 403
      ? t('errors.forbidden')
      : caught instanceof ApiError && caught.code === 'CATEGORY_DEPTH_EXCEEDED'
        ? t('errors.depthExceeded')
        : caught instanceof ApiError &&
            caught.code === 'CATEGORY_STRUCTURE_CONFLICT'
          ? t('errors.structureConflict')
          : t('errors.request')

  const startMove = (node: TreeNode) => {
    if (!structure.data) return
    setMoving({
      node,
      revision: structure.data.structureRevision,
      version: node.category.version,
    })
    setSelectedParent(node.category.parentId ?? null)
    setParentSearch('')
    setError('')
  }

  const movingNode = moving
    ? (nodes.find((node) => node.category.id === moving.node.category.id) ??
      moving.node)
    : undefined
  const moveIsStale = Boolean(
    moving &&
    structure.data &&
    (moving.revision !== structure.data.structureRevision ||
      moving.version !== movingNode?.category.version),
  )
  const allowedParents =
    movingNode && structure.data
      ? nodes.filter((candidate) => {
          if (candidate.category.id === movingNode.category.id) return false
          if (
            categoryDescendantIds(nodes, movingNode.category.id).has(
              candidate.category.id,
            )
          )
            return false

          return (
            candidate.depth +
              categorySubtreeHeight(nodes, movingNode.category.id) <=
            structure.data.maxDepth
          )
        })
      : []
  const filteredParents = allowedParents.filter((candidate) =>
    candidate.category.name
      .toLocaleLowerCase(i18n.language)
      .includes(parentSearch.toLocaleLowerCase(i18n.language)),
  )

  const confirmMove = async () => {
    if (!moving || !structure.data) return
    if (moveIsStale) {
      setError(t('errors.structureConflict'))

      return
    }
    if (
      !allowedParents.some(
        (candidate) => candidate.category.id === selectedParent,
      ) &&
      selectedParent !== null
    ) {
      setError(t('errors.depthExceeded'))

      return
    }
    setPending(true)
    setError('')
    try {
      await moveCategory(moving.node.category.id, {
        parentId: selectedParent,
        expectedVersion: moving.version,
        expectedStructureRevision: moving.revision,
      })
      setMoving(undefined)
      await refresh()
    } catch (caught) {
      setError(errorText(caught))
      await structure.refetch()
    } finally {
      setPending(false)
    }
  }

  const proposeOrder = (
    node: TreeNode,
    siblings: CategoryTreeNode[],
    delta: number,
  ) => {
    const index = siblings.findIndex(
      (item) => item.category.id === node.category.id,
    )
    const target = index + delta
    if (target < 0 || target >= siblings.length) return
    const ids = siblings.map((item) => item.category.id)
    const currentId = ids[index]
    const targetId = ids[target]
    if (!currentId || !targetId) return
    ids[index] = targetId
    ids[target] = currentId
    setOrderConfirmation({
      parentId: node.category.parentId ?? null,
      ids,
      revision: structure.data?.structureRevision ?? -1,
      movedId: node.category.id,
      delta,
    })
    setError('')
  }

  const confirmOrder = async () => {
    if (!orderConfirmation || !structure.data) return
    if (orderConfirmation.revision !== structure.data.structureRevision) {
      setError(t('errors.structureConflict'))

      return
    }
    setPending(true)
    setError('')
    try {
      await reorderCategorySiblings({
        parentId: orderConfirmation.parentId,
        orderedIds: orderConfirmation.ids,
        expectedStructureRevision: orderConfirmation.revision,
      })
      setOrderConfirmation(undefined)
      await refresh()
    } catch (caught) {
      setError(errorText(caught))
      await structure.refetch()
    } finally {
      setPending(false)
    }
  }

  const currentSiblings = (parentId: string | null) =>
    nodes
      .filter((node) => node.category.parentId === parentId)
      .sort(
        (left, right) =>
          left.category.displayOrder - right.category.displayOrder,
      )

  const rebuildOrderAgainstLatest = () => {
    if (!orderConfirmation || !structure.data) return
    const ids = currentSiblings(orderConfirmation.parentId).map(
      (node) => node.category.id,
    )
    const index = ids.indexOf(orderConfirmation.movedId)
    const target = index + orderConfirmation.delta
    if (index < 0 || target < 0 || target >= ids.length) {
      setError(t('errors.reorderNoLongerPossible'))

      return
    }
    const current = ids[index]
    const adjacent = ids[target]
    if (!current || !adjacent) return
    ids[index] = adjacent
    ids[target] = current
    setOrderConfirmation({
      ...orderConfirmation,
      ids,
      revision: structure.data.structureRevision,
    })
    setError('')
  }

  const rebaseMoveAgainstLatest = () => {
    if (!moving || !structure.data || !movingNode) return
    const selectedIsStillValid =
      selectedParent === null ||
      allowedParents.some(
        (candidate) => candidate.category.id === selectedParent,
      )
    if (!selectedIsStillValid)
      setSelectedParent(movingNode.category.parentId ?? null)
    setMoving({
      node: movingNode,
      revision: structure.data.structureRevision,
      version: movingNode.category.version,
    })
    setError('')
  }

  const confirmDelete = async (node: TreeNode) => {
    if (
      !window.confirm(t('delete.confirm', { name: node.category.name })) ||
      !structure.data
    )
      return
    setPending(true)
    setError('')
    try {
      await deleteCategory(node.category.id, {
        expectedVersion: node.category.version,
        expectedStructureRevision: structure.data.structureRevision,
      })
      await refresh()
    } catch (caught) {
      setError(errorText(caught))
      await structure.refetch()
    } finally {
      setPending(false)
    }
  }

  if (structure.isPending)
    return (
      <section className="grid min-w-0 gap-6">
        <div className="grid gap-2.5" aria-label={t('list.loading')}>
          <span className={categorySkeletonClass} />
          <span className={`${categorySkeletonClass} w-[88%]`} />
          <span className={`${categorySkeletonClass} w-[72%]`} />
        </div>
      </section>
    )
  if (
    structure.isError &&
    structure.error instanceof ApiError &&
    structure.error.status === 403
  ) {
    return (
      <section className={categoryStateClass} role="status">
        <h1 className="m-0 text-2xl font-semibold tracking-[-0.025em]">
          {t('errors.readForbiddenTitle')}
        </h1>
        <p className="mt-1.5 text-muted-foreground">{t('errors.forbidden')}</p>
      </section>
    )
  }
  if (structure.isError || !structure.data)
    return (
      <section className={categoryStateClass} role="alert">
        <h1 className="m-0 text-2xl font-semibold tracking-[-0.025em]">
          {t('errors.loadFailed')}
        </h1>
        <Button variant="secondary" onClick={() => void structure.refetch()}>
          {t('actions.retry')}
        </Button>
      </section>
    )

  return (
    <section
      className="grid min-w-0 gap-6"
      aria-labelledby="category-structure-title"
    >
      <header className="flex items-start justify-between gap-3 max-[48rem]:flex-col">
        <div>
          <h1
            id="category-structure-title"
            className="m-0 text-2xl font-semibold tracking-[-0.025em]"
          >
            {t('structure.title')}
          </h1>
          <p className="mt-1.5 text-muted-foreground">
            {t('structure.description', { maxDepth: structure.data.maxDepth })}
          </p>
        </div>
        <Link
          className={buttonVariants({ variant: 'secondary' })}
          to="/categories"
        >
          {t('actions.viewList')}
        </Link>
      </header>
      <div className="flex min-h-10 items-center justify-between gap-3">
        <p className="mt-1.5 text-muted-foreground">
          {t('structure.revision', {
            revision: structure.data.structureRevision,
          })}
        </p>
        <Button
          variant="secondary"
          disabled={structure.isFetching}
          onClick={() => void structure.refetch()}
        >
          {t('actions.refresh')}
        </Button>
      </div>
      {error && (
        <p className={categoryAlertClass} role="alert">
          {error}
        </p>
      )}
      {nodes.length === 0 ? (
        <div className={categoryStateClass}>
          <h2 className="m-0 text-2xl font-semibold tracking-[-0.025em]">
            {t('structure.emptyTitle')}
          </h2>
          <p className="mt-1.5 text-muted-foreground">
            {t('structure.emptyDescription')}
          </p>
          <Link className={buttonVariants()} to="/categories">
            {t('actions.create')}
          </Link>
        </div>
      ) : (
        <div
          className="overflow-x-auto border-y border-border bg-card [&>ul]:pl-0"
          aria-label={t('structure.treeLabel')}
        >
          <CategoryTreeRows
            nodes={tree}
            expanded={expanded}
            onToggle={toggle}
            onMove={startMove}
            onOrder={proposeOrder}
            onDelete={(node) => void confirmDelete(node)}
            pending={pending}
            t={t}
            locale={i18n.language}
          />
        </div>
      )}

      {moving && (
        <dialog
          ref={moveDialog}
          className="fixed inset-0 grid h-dvh max-h-none w-screen max-w-none place-items-center overflow-auto border-0 bg-transparent p-0 text-foreground backdrop:bg-[rgb(24_34_31_/_42%)]"
          aria-labelledby="move-category-title"
          onCancel={() => setMoving(undefined)}
        >
          <div className="m-4 grid w-[min(calc(100vw-2rem),34rem)] gap-4 rounded-xl border border-border bg-card p-6 shadow-[0_1rem_2.5rem_rgb(24_34_31_/_18%)]">
            <h2 id="move-category-title">
              {t('move.title', {
                name: movingNode?.category.name ?? moving.node.category.name,
              })}
            </h2>
            <p>
              {t('move.currentParent', {
                parent: movingNode?.category.parentId
                  ? categoryBreadcrumb(
                      nodes,
                      movingNode.category.parentId,
                    ).join(' / ')
                  : t('values.root'),
              })}
            </p>
            <p>{t('move.appendNotice')}</p>
            {moveIsStale && (
              <div role="status" className={categoryAlertClass}>
                <p>{t('move.staleProposal')}</p>
                <Button
                  variant="secondary"
                  disabled={pending}
                  onClick={rebaseMoveAgainstLatest}
                >
                  {t('actions.reviewLatestMove')}
                </Button>
              </div>
            )}
            {error && (
              <p role="alert" className={categoryAlertClass}>
                {error}
              </p>
            )}
            <label className={dialogLabelClass}>
              <span>{t('move.searchParent')}</span>
              <input
                className={dialogControlClass}
                aria-label={t('move.searchParent')}
                value={parentSearch}
                onChange={(event) => setParentSearch(event.currentTarget.value)}
              />
            </label>
            <label className={dialogLabelClass}>
              <span>{t('move.destination')}</span>
              <select
                className={dialogControlClass}
                aria-label={t('move.destination')}
                value={selectedParent ?? ''}
                onChange={(event) =>
                  setSelectedParent(event.currentTarget.value || null)
                }
                size={Math.min(7, filteredParents.length + 1)}
              >
                <option value="">{t('values.root')}</option>
                {filteredParents.map((candidate) => (
                  <option
                    key={candidate.category.id}
                    value={candidate.category.id}
                  >{`${'  '.repeat(candidate.depth)}${candidate.category.name}`}</option>
                ))}
              </select>
            </label>
            <footer className="relative flex items-center justify-end gap-3 border-t border-border bg-card px-6 pt-3.5 pb-[max(0.875rem,env(safe-area-inset-bottom))]">
              <Button
                variant="secondary"
                disabled={pending}
                onClick={() => setMoving(undefined)}
              >
                {t('actions.cancel')}
              </Button>
              <Button
                disabled={
                  pending ||
                  moveIsStale ||
                  selectedParent === movingNode?.category.parentId
                }
                onClick={() => void confirmMove()}
              >
                {pending ? t('actions.saving') : t('actions.move')}
              </Button>
            </footer>
          </div>
        </dialog>
      )}

      {orderConfirmation && (
        <dialog
          ref={orderDialog}
          className="fixed inset-0 grid h-dvh max-h-none w-screen max-w-none place-items-center overflow-auto border-0 bg-transparent p-0 text-foreground backdrop:bg-[rgb(24_34_31_/_42%)]"
          aria-labelledby="order-confirm-title"
          onCancel={() => setOrderConfirmation(undefined)}
        >
          <div className="m-4 grid w-[min(calc(100vw-2rem),34rem)] gap-4 rounded-xl border border-border bg-card p-6 shadow-[0_1rem_2.5rem_rgb(24_34_31_/_18%)]">
            <h2 id="order-confirm-title">{t('reorder.title')}</h2>
            <p>{t('reorder.description')}</p>
            <p>{t('reorder.currentOrder')}</p>
            <ol>
              {currentSiblings(orderConfirmation.parentId).map((node) => (
                <li key={node.category.id}>{node.category.name}</li>
              ))}
            </ol>
            <p>{t('reorder.proposedOrder')}</p>
            {orderConfirmation.revision !==
              structure.data.structureRevision && (
              <div role="status" className={categoryAlertClass}>
                <p>{t('reorder.staleProposal')}</p>
                <Button
                  variant="secondary"
                  disabled={pending}
                  onClick={rebuildOrderAgainstLatest}
                >
                  {t('actions.rebuildOrder')}
                </Button>
              </div>
            )}
            {error && (
              <p role="alert" className={categoryAlertClass}>
                {error}
              </p>
            )}
            <ol>
              {orderConfirmation.ids.map((id) => (
                <li key={id}>
                  {nodes.find((node) => node.category.id === id)?.category
                    .name ?? id}
                </li>
              ))}
            </ol>
            <footer className="relative flex items-center justify-end gap-3 border-t border-border bg-card px-6 pt-3.5 pb-[max(0.875rem,env(safe-area-inset-bottom))]">
              <Button
                variant="secondary"
                disabled={pending}
                onClick={() => setOrderConfirmation(undefined)}
              >
                {t('actions.cancel')}
              </Button>
              <Button
                disabled={
                  pending ||
                  orderConfirmation.revision !==
                    structure.data.structureRevision
                }
                onClick={() => void confirmOrder()}
              >
                {pending ? t('actions.saving') : t('actions.confirmReorder')}
              </Button>
            </footer>
          </div>
        </dialog>
      )}
    </section>
  )
}
