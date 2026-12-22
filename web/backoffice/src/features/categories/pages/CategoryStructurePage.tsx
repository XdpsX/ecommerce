import {
  categoryKeys,
  invalidateCategories,
  saveCategoryStructure,
  useCategoryStructure,
} from '../api/categories'
import { CategoryDeleteDialog } from '../components/CategoryDeleteDialog'
import {
  type CategoryDropAnchor,
  CategoryTreeRows,
} from '../components/CategoryTreeRows'
import {
  buildCategoryTree,
  categoryBreadcrumb,
  categoryDepth,
  categoryDescendantIds,
  categorySubtreeHeight,
} from '../model/categoryTree'
import {
  createStructureBatch,
  moveCategoryDraft,
  reorderCategoryDraft,
  type StructureProjection,
} from '../model/structureDraft'
import { ApiError } from '@/shared/api/client'
import { deleteCategory } from '@/shared/api/generated/backoffice'
import type { Structure, TreeNode } from '@/shared/api/generated/model'
import { SelectField } from '@/shared/components/forms/SelectField'
import { Button, buttonVariants } from '@/shared/components/ui/button'
import {
  isUnloadApproved,
  registerNavigationGuard,
} from '@/shared/lib/navigationGuard'
import { useQueryClient } from '@tanstack/react-query'
import { useBlocker } from '@tanstack/react-router'
import { Link } from '@tanstack/react-router'
import { useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { toast } from 'sonner'

const emptyNodes: TreeNode[] = []
const categoryStateClass =
  'grid justify-items-start gap-3 border-y border-border bg-card px-6 py-8'
const categoryAlertClass =
  'rounded-md bg-[color-mix(in_srgb,var(--destructive)_8%,var(--card))] px-3.5 py-3 text-sm text-destructive'
const categorySkeletonClass =
  'h-11 animate-pulse rounded-md bg-muted motion-reduce:animate-none'

export function CategoryStructurePage() {
  const { t, i18n } = useTranslation('categories')
  const queryClient = useQueryClient()
  const structure = useCategoryStructure()
  const savedNodes = structure.data?.categories ?? emptyNodes
  const [projection, setProjection] = useState<StructureProjection>('ALL')
  const [editing, setEditing] = useState(false)
  const [editSnapshot, setEditSnapshot] = useState<
    { nodes: TreeNode[]; revision: number } | undefined
  >()
  const [draftNodes, setDraftNodes] = useState<TreeNode[]>(emptyNodes)
  const [reorderedParents, setReorderedParents] = useState<Set<string | null>>(
    () => new Set(),
  )
  const [collapsed, setCollapsed] = useState<Set<string>>(() => new Set())
  const [moving, setMoving] = useState<TreeNode>()
  const [selectedParent, setSelectedParent] = useState<string | null>(null)
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<TreeNode>()
  const [deleteError, setDeleteError] = useState('')
  const [discardPrompt, setDiscardPrompt] = useState(false)
  const discardResolver = useRef<((discard: boolean) => void) | undefined>(
    undefined,
  )
  const moveDialog = useRef<HTMLDialogElement>(null)
  const discardDialog = useRef<HTMLDialogElement>(null)
  const dirty =
    editing &&
    Boolean(editSnapshot) &&
    JSON.stringify(draftNodes) !== JSON.stringify(editSnapshot?.nodes)

  const requestDiscard = () =>
    new Promise<boolean>((resolve) => {
      discardResolver.current = resolve
      setDiscardPrompt(true)
    })

  useBlocker({
    shouldBlockFn: async () => dirty && !(await requestDiscard()),
    enableBeforeUnload: false,
    disabled: !dirty,
  })

  useEffect(() => {
    if (!dirty) return

    return registerNavigationGuard(requestDiscard)
  }, [dirty])

  useEffect(() => {
    if (!dirty) return
    const warnBeforeUnload = (event: BeforeUnloadEvent) => {
      if (isUnloadApproved()) return
      event.preventDefault()
      Reflect.set(event, 'returnValue', '')
    }
    window.addEventListener('beforeunload', warnBeforeUnload)

    return () => window.removeEventListener('beforeunload', warnBeforeUnload)
  }, [dirty])

  useEffect(() => {
    if (moving) moveDialog.current?.showModal()
  }, [moving])
  useEffect(() => {
    if (discardPrompt) discardDialog.current?.showModal()
  }, [discardPrompt])

  const activeNodes = editing ? draftNodes : savedNodes
  const visibleNodes = useMemo(
    () =>
      projection === 'ALL'
        ? activeNodes
        : activeNodes.filter((node) => node.effectivelyVisible),
    [activeNodes, projection],
  )
  const tree = useMemo(() => buildCategoryTree(visibleNodes), [visibleNodes])
  const expanded = useMemo(
    () =>
      new Set(
        visibleNodes
          .map((node) => node.category.id)
          .filter((id) => !collapsed.has(id)),
      ),
    [collapsed, visibleNodes],
  )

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
            (caught.code === 'CATEGORY_STRUCTURE_CONFLICT' ||
              caught.code === 'CATEGORY_VERSION_CONFLICT')
          ? t('errors.structureConflict')
          : t('errors.request')

  const beginEdit = () => {
    const nodes = savedNodes.map((node) => ({
      ...node,
      category: { ...node.category },
    }))
    setEditSnapshot({ nodes, revision: structure.data?.structureRevision ?? 0 })
    setDraftNodes(
      nodes.map((node) => ({ ...node, category: { ...node.category } })),
    )
    setReorderedParents(new Set())
    setError('')
    setEditing(true)
  }
  const cancelEdit = () => {
    setEditing(false)
    setEditSnapshot(undefined)
    setDraftNodes(emptyNodes)
    setReorderedParents(new Set())
    setMoving(undefined)
    setError('')
  }
  const resolveDiscard = (discard: boolean) => {
    discardDialog.current?.close()
    discardResolver.current?.(discard)
    discardResolver.current = undefined
    setDiscardPrompt(false)
    if (discard) cancelEdit()
  }

  const parentChoices = useMemo(() => {
    if (!moving || !structure.data) return []
    const descendants = categoryDescendantIds(draftNodes, moving.category.id)
    const depthOf = (categoryId: string) =>
      categoryDepth(draftNodes, categoryId)

    return draftNodes
      .filter((candidate) => {
        if (candidate.category.id === moving.category.id) return false
        if (descendants.has(candidate.category.id)) return false
        if (
          projection === 'EFFECTIVELY_VISIBLE' &&
          !candidate.effectivelyVisible
        )
          return false

        return (
          depthOf(candidate.category.id) +
            categorySubtreeHeight(draftNodes, moving.category.id) <=
          structure.data.maxDepth
        )
      })
      .map((candidate) => ({
        ...candidate,
        depth: depthOf(candidate.category.id),
      }))
      .sort(
        (left, right) =>
          depthOf(left.category.id) - depthOf(right.category.id) ||
          left.category.name.localeCompare(right.category.name, i18n.language),
      )
  }, [draftNodes, i18n.language, moving, projection, structure.data])

  const beginMove = (node: TreeNode) => {
    setMoving(node)
    setSelectedParent(node.category.parentId ?? null)
    setError('')
  }
  const applyMove = () => {
    if (!moving) return
    const valid =
      selectedParent === null ||
      parentChoices.some(
        (candidate) => candidate.category.id === selectedParent,
      )
    if (!valid) {
      setError(t('errors.depthExceeded'))

      return
    }
    applyDraftMove(moving.category.id, selectedParent)
    setMoving(undefined)
  }

  const applyDraftMove = (
    categoryId: string,
    parentId: string | null,
    anchor?: CategoryDropAnchor,
  ) => {
    const source = draftNodes.find((node) => node.category.id === categoryId)
    if (!source || !structure.data) return
    const descendants = categoryDescendantIds(draftNodes, categoryId)
    const destination = parentId
      ? draftNodes.find((node) => node.category.id === parentId)
      : undefined
    const destinationDepth = parentId ? categoryDepth(draftNodes, parentId) : 0
    if (
      (parentId &&
        (!destination ||
          parentId === categoryId ||
          descendants.has(parentId))) ||
      (projection === 'EFFECTIVELY_VISIBLE' &&
        (!source.effectivelyVisible ||
          (destination && !destination.effectivelyVisible))) ||
      destinationDepth + categorySubtreeHeight(draftNodes, categoryId) >
        structure.data.maxDepth
    ) {
      setError(t('errors.depthExceeded'))

      return
    }
    setDraftNodes((current) => {
      const moved = moveCategoryDraft(current, categoryId, parentId, projection)
      if (!anchor) return moved
      const ids = moved
        .filter(
          (node) =>
            (node.category.parentId ?? null) === parentId &&
            (projection === 'ALL' || node.effectivelyVisible),
        )
        .sort(
          (left, right) =>
            left.category.displayOrder - right.category.displayOrder,
        )
        .map((node) => node.category.id)
        .filter((id) => id !== categoryId)
      const targetIndex = ids.indexOf(anchor.targetId)
      if (targetIndex < 0) return current
      ids.splice(
        targetIndex + (anchor.position === 'after' ? 1 : 0),
        0,
        categoryId,
      )

      return reorderCategoryDraft(moved, parentId, ids, projection)
    })
    if (anchor) setReorderedParents((current) => new Set(current).add(parentId))
    if (parentId)
      setCollapsed((current) => {
        const next = new Set(current)
        next.delete(parentId)

        return next
      })
    setError('')
  }

  const changeOrder = (node: TreeNode, siblings: TreeNode[], delta: number) => {
    const ids = siblings.map((item) => item.category.id)
    const index = ids.indexOf(node.category.id)
    const target = index + delta
    if (index < 0 || target < 0 || target >= ids.length) return
    ;[ids[index], ids[target]] = [ids[target]!, ids[index]!]
    const parentId = node.category.parentId ?? null
    setDraftNodes((current) =>
      reorderCategoryDraft(current, parentId, ids, projection),
    )
    setReorderedParents((current) => new Set(current).add(parentId))
  }

  const saveDraft = async () => {
    if (!editSnapshot) return
    setPending(true)
    setError('')
    try {
      const payload = createStructureBatch(
        editSnapshot.nodes,
        draftNodes,
        editSnapshot.revision,
        projection,
        reorderedParents,
      )
      const result = await saveCategoryStructure(payload)
      queryClient.setQueryData<Structure>(categoryKeys.structure, result)
      setEditing(false)
      setEditSnapshot(undefined)
      setDraftNodes(emptyNodes)
      setReorderedParents(new Set())
      toast.success(t('feedback.structureSaved'))
      await refresh()
    } catch (caught) {
      setError(errorText(caught))
      await structure.refetch()
    } finally {
      setPending(false)
    }
  }

  const confirmDelete = async () => {
    if (!deleteTarget || !structure.data) return
    const node = deleteTarget
    setPending(true)
    setDeleteError('')
    try {
      await deleteCategory(node.category.id, {
        expectedVersion: node.category.version,
        expectedStructureRevision: structure.data.structureRevision,
      })
      setDeleteTarget(undefined)
      toast.success(t('feedback.deleted', { name: node.category.name }))
      await refresh()
    } catch (caught) {
      setDeleteError(errorText(caught))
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
  )
    return (
      <section className={categoryStateClass} role="status">
        <h1 className="m-0 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em] max-[47.5rem]:text-[1.5625rem]">
          {t('errors.readForbiddenTitle')}
        </h1>
        <p className="mt-1.5 text-muted-foreground">{t('errors.forbidden')}</p>
      </section>
    )
  if (structure.isError || !structure.data)
    return (
      <section className={categoryStateClass} role="alert">
        <h1 className="m-0 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em] max-[47.5rem]:text-[1.5625rem]">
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
            className="m-0 text-[1.75rem] leading-[1.25] font-[650] tracking-[-0.025em] max-[47.5rem]:text-[1.5625rem]"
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
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="mt-1.5 text-muted-foreground">
          {t('structure.revision', {
            revision: editing
              ? (editSnapshot?.revision ?? structure.data.structureRevision)
              : structure.data.structureRevision,
          })}
        </p>
        <div className="flex flex-wrap items-center gap-2">
          {!editing && (
            <label className="flex items-center gap-2 text-sm">
              <span>{t('structure.viewMode')}</span>
              <SelectField
                className="w-auto min-w-40"
                value={projection}
                onValueChange={(value) =>
                  setProjection(value as StructureProjection)
                }
                options={[
                  { value: 'ALL', label: t('structure.all') },
                  {
                    value: 'EFFECTIVELY_VISIBLE',
                    label: t('structure.effectivelyVisible'),
                  },
                ]}
              />
            </label>
          )}
          {editing ? (
            <>
              <Button
                variant="secondary"
                disabled={pending}
                onClick={cancelEdit}
              >
                {t('actions.cancel')}
              </Button>
              <Button
                disabled={pending || !dirty}
                onClick={() => void saveDraft()}
              >
                {pending ? t('actions.saving') : t('structure.saveChanges')}
              </Button>
            </>
          ) : (
            <>
              <Button
                variant="secondary"
                disabled={structure.isFetching}
                onClick={() => void structure.refetch()}
              >
                {t('actions.refresh')}
              </Button>
              <Button onClick={beginEdit}>
                {t('structure.editStructure')}
              </Button>
            </>
          )}
        </div>
      </div>
      {error && (
        <p className={categoryAlertClass} role="alert">
          {error}
        </p>
      )}
      {visibleNodes.length === 0 ? (
        <div className={categoryStateClass}>
          <h2 className="m-0 text-2xl font-semibold tracking-tight">
            {t('structure.emptyTitle')}
          </h2>
          <p className="mt-1.5 text-muted-foreground">
            {t('structure.emptyDescription')}
          </p>
          {!editing && (
            <Link className={buttonVariants()} to="/categories">
              {t('actions.create')}
            </Link>
          )}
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
            onMove={beginMove}
            onOrder={changeOrder}
            onDelete={(node) => {
              setDeleteError('')
              setDeleteTarget(node)
            }}
            editing={editing}
            projection={projection}
            onDropMove={applyDraftMove}
            pending={pending}
            t={t}
            locale={i18n.language}
          />
        </div>
      )}

      {moving && (
        <dialog
          ref={moveDialog}
          className="fixed inset-0 h-dvh max-h-none w-screen max-w-none place-items-center overflow-auto border-0 bg-transparent p-0 text-foreground backdrop:bg-[var(--modal-backdrop)] open:grid"
          aria-labelledby="move-category-title"
          onCancel={() => setMoving(undefined)}
        >
          <div className="m-4 grid w-[min(calc(100vw-2rem),34rem)] gap-4 rounded-xl border border-border bg-card p-6 shadow-[var(--shadow-overlay)]">
            <h2 id="move-category-title">
              {t('move.title', { name: moving.category.name })}
            </h2>
            <label className="grid gap-1.5 text-sm font-medium">
              {t('move.destination')}
              <SelectField
                value={selectedParent ?? ''}
                portalContainer={moveDialog}
                onValueChange={(value) => setSelectedParent(value || null)}
                options={[
                  { value: '', label: t('values.root') },
                  ...parentChoices.map((candidate) => ({
                    value: candidate.category.id,
                    label: categoryBreadcrumb(
                      draftNodes,
                      candidate.category.id,
                    ).join(' / '),
                  })),
                ]}
              />
            </label>
            <footer className="flex justify-end gap-3 border-t border-border pt-3.5">
              <Button variant="secondary" onClick={() => setMoving(undefined)}>
                {t('actions.cancel')}
              </Button>
              <Button
                disabled={
                  pending || selectedParent === moving.category.parentId
                }
                onClick={applyMove}
              >
                {t('actions.move')}
              </Button>
            </footer>
          </div>
        </dialog>
      )}

      <dialog
        ref={discardDialog}
        className="fixed inset-0 h-dvh max-h-none w-screen max-w-none place-items-center overflow-auto border-0 bg-transparent p-0 text-foreground backdrop:bg-[var(--modal-backdrop)] open:grid"
        aria-labelledby="discard-structure-title"
        onCancel={(event) => {
          event.preventDefault()
          resolveDiscard(false)
        }}
      >
        <div className="m-4 grid w-[min(calc(100vw-2rem),32rem)] gap-4 rounded-xl border border-border bg-card p-6 shadow-[var(--shadow-overlay)]">
          <h2 id="discard-structure-title">{t('structure.discardTitle')}</h2>
          <p>{t('structure.discardDescription')}</p>
          <footer className="flex justify-end gap-3 border-t border-border pt-3.5">
            <Button variant="secondary" onClick={() => resolveDiscard(false)}>
              {t('form.keepEditing')}
            </Button>
            <Button variant="destructive" onClick={() => resolveDiscard(true)}>
              {t('structure.discardChanges')}
            </Button>
          </footer>
        </div>
      </dialog>

      <CategoryDeleteDialog
        open={Boolean(deleteTarget)}
        categoryName={deleteTarget?.category.name ?? ''}
        pending={pending}
        errorMessage={deleteError}
        onCancel={() => {
          if (pending) return
          setDeleteError('')
          setDeleteTarget(undefined)
        }}
        onConfirm={() => void confirmDelete()}
      />
    </section>
  )
}
