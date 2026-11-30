import type { StructureBatchRequest } from '../api/categories'
import type { TreeNode } from '@/shared/api/generated/model'

export type StructureProjection = StructureBatchRequest['projection']

function orderedSiblings(nodes: TreeNode[], parentId: string | null) {
  return nodes
    .filter((node) => node.category.parentId === parentId)
    .sort(
      (left, right) => left.category.displayOrder - right.category.displayOrder,
    )
}

function inProjection(node: TreeNode, projection: StructureProjection) {
  return projection === 'ALL' || node.effectivelyVisible
}

function reindex(nodes: TreeNode[], order: TreeNode[]) {
  const orderById = new Map(
    order.map((node, index) => [node.category.id, index]),
  )

  return nodes.map((node) => {
    const displayOrder = orderById.get(node.category.id)

    return displayOrder === undefined
      ? node
      : { ...node, category: { ...node.category, displayOrder } }
  })
}

export function moveCategoryDraft(
  nodes: TreeNode[],
  categoryId: string,
  parentId: string | null,
  projection: StructureProjection,
) {
  const moving = nodes.find((node) => node.category.id === categoryId)
  if (!moving || moving.category.parentId === parentId) return nodes
  const source = orderedSiblings(
    nodes,
    moving.category.parentId ?? null,
  ).filter((node) => node.category.id !== categoryId)
  const destination = orderedSiblings(nodes, parentId).filter(
    (node) => node.category.id !== categoryId,
  )
  const displayedDestination = destination.filter((node) =>
    inProjection(node, projection),
  )
  const lastVisible = displayedDestination.at(-1)
  const insertionIndex = lastVisible
    ? destination.findIndex(
        (node) => node.category.id === lastVisible.category.id,
      ) + 1
    : destination.length
  destination.splice(insertionIndex, 0, {
    ...moving,
    category: { ...moving.category, parentId },
  })
  const changed = new Map<string, TreeNode>()
  for (const [siblings, parent] of [
    [source, moving.category.parentId ?? null],
    [destination, parentId],
  ] as const) {
    siblings.forEach((node, index) => {
      changed.set(node.category.id, {
        ...node,
        category: { ...node.category, parentId: parent, displayOrder: index },
      })
    })
  }

  return nodes.map((node) => changed.get(node.category.id) ?? node)
}

export function reorderCategoryDraft(
  nodes: TreeNode[],
  parentId: string | null,
  orderedProjectedIds: string[],
  projection: StructureProjection,
) {
  const siblings = orderedSiblings(nodes, parentId)
  const projected = siblings.filter((node) => inProjection(node, projection))
  if (
    projected.length !== orderedProjectedIds.length ||
    new Set(orderedProjectedIds).size !== orderedProjectedIds.length ||
    !projected.every((node) => orderedProjectedIds.includes(node.category.id))
  )
    return nodes
  const replacement = [...siblings]
  let index = 0
  for (let slot = 0; slot < siblings.length; slot++) {
    if (inProjection(siblings[slot]!, projection)) {
      const id = orderedProjectedIds[index++]
      const node = siblings.find((item) => item.category.id === id)
      if (node) replacement[slot] = node
    }
  }

  return reindex(nodes, replacement)
}

export function createStructureBatch(
  baseNodes: TreeNode[],
  draftNodes: TreeNode[],
  structureRevision: number,
  projection: StructureProjection,
  reorderedParents: Set<string | null>,
): StructureBatchRequest {
  const baseById = new Map(baseNodes.map((node) => [node.category.id, node]))
  const moved = draftNodes.filter((node) =>
    baseById.has(node.category.id)
      ? (baseById.get(node.category.id)?.category.parentId ?? null) !==
        (node.category.parentId ?? null)
      : false,
  )
  const moveIds = new Set(moved.map((node) => node.category.id))
  const moves: StructureBatchRequest['moves'] = []
  const destinations = new Set(
    moved.map((node) => node.category.parentId ?? null),
  )

  for (const parentId of destinations) {
    const finalSiblings = orderedSiblings(draftNodes, parentId)
    const groupMoves = finalSiblings.filter((node) =>
      moveIds.has(node.category.id),
    )
    for (const node of [...groupMoves].reverse()) {
      const index = finalSiblings.findIndex(
        (sibling) => sibling.category.id === node.category.id,
      )
      const next = finalSiblings
        .slice(index + 1)
        .find(
          (sibling) =>
            (!moveIds.has(sibling.category.id) &&
              inProjection(sibling, projection)) ||
            moves.some((move) => move.categoryId === sibling.category.id),
        )
      const previous = finalSiblings
        .slice(0, index)
        .reverse()
        .find(
          (sibling) =>
            (!moveIds.has(sibling.category.id) &&
              inProjection(sibling, projection)) ||
            moves.some((move) => move.categoryId === sibling.category.id),
        )
      moves.push({
        categoryId: node.category.id,
        parentId,
        ...(next
          ? { beforeId: next.category.id }
          : previous
            ? { afterId: previous.category.id }
            : {}),
      })
    }
  }

  // The server applies moves one at a time, so choose an order that avoids
  // temporary cycles while preserving same-destination anchor order.
  const parentById = new Map(
    baseNodes.map((node) => [node.category.id, node.category.parentId ?? null]),
  )
  const predecessorByMove: (number | undefined)[] = []
  const previousMoveByParent = new Map<string | null, number>()
  for (let index = 0; index < moves.length; index++) {
    const parentId = moves[index]!.parentId ?? null
    const previousIndex = previousMoveByParent.get(parentId)
    predecessorByMove[index] = previousIndex
    previousMoveByParent.set(parentId, index)
  }
  const orderedMoveIndexes: number[] = []
  const appliedMoveIndexes = new Set<number>()
  while (orderedMoveIndexes.length < moves.length) {
    const nextIndex = moves.findIndex((move, index) => {
      if (appliedMoveIndexes.has(index)) return false
      const predecessor = predecessorByMove[index]
      if (predecessor !== undefined && !appliedMoveIndexes.has(predecessor))
        return false

      let ancestorId = move.parentId ?? null
      while (ancestorId) {
        if (ancestorId === move.categoryId) return false
        ancestorId = parentById.get(ancestorId) ?? null
      }

      return true
    })
    if (nextIndex < 0) break
    orderedMoveIndexes.push(nextIndex)
    appliedMoveIndexes.add(nextIndex)
    const move = moves[nextIndex]!
    parentById.set(move.categoryId, move.parentId ?? null)
  }
  const orderedMoves =
    orderedMoveIndexes.length === moves.length
      ? orderedMoveIndexes.map((index) => moves[index]!)
      : moves

  const orders = [...reorderedParents].map((parentId) => ({
    parentId,
    orderedIds: orderedSiblings(draftNodes, parentId)
      .filter((node) => inProjection(node, projection))
      .map((node) => node.category.id),
  }))
  const expectedIds = new Set<string>()
  for (const move of orderedMoves) {
    expectedIds.add(move.categoryId)
    if (move.parentId) expectedIds.add(move.parentId)
    if (move.beforeId) expectedIds.add(move.beforeId)
    if (move.afterId) expectedIds.add(move.afterId)
  }
  orders.forEach((order) =>
    order.orderedIds.forEach((id) => expectedIds.add(id)),
  )

  return {
    expectedStructureRevision: structureRevision,
    projection,
    expectedVersions: [...expectedIds].flatMap((categoryId) => {
      const category = baseById.get(categoryId)?.category

      return category ? [{ categoryId, version: category.version }] : []
    }),
    moves: orderedMoves,
    orders,
  }
}
