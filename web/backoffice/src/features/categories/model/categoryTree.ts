import type { TreeNode } from '@/shared/api/generated/model'

export type CategoryTreeNode = TreeNode & { children: CategoryTreeNode[] }

export function buildCategoryTree(nodes: TreeNode[]): CategoryTreeNode[] {
  const byId = new Map<string, CategoryTreeNode>()
  const roots: CategoryTreeNode[] = []
  for (const node of nodes)
    byId.set(node.category.id, { ...node, children: [] })
  for (const node of byId.values()) {
    const parentId = node.category.parentId
    const parent = parentId ? byId.get(parentId) : undefined
    if (parent) parent.children.push(node)
    else roots.push(node)
  }
  const order = (items: CategoryTreeNode[]) => {
    items.sort(
      (left, right) => left.category.displayOrder - right.category.displayOrder,
    )
    items.forEach((item) => order(item.children))
  }
  order(roots)

  return roots
}

export function categorySubtreeHeight(nodes: TreeNode[], id: string): number {
  const byParent = new Map<string, TreeNode[]>()
  for (const node of nodes) {
    if (!node.category.parentId) continue
    const group = byParent.get(node.category.parentId) ?? []
    group.push(node)
    byParent.set(node.category.parentId, group)
  }
  const height = (current: string): number =>
    1 +
    Math.max(
      0,
      ...(byParent.get(current) ?? []).map((child) =>
        height(child.category.id),
      ),
    )

  return height(id)
}

export function categoryDepth(nodes: TreeNode[], id: string): number {
  const byId = new Map(nodes.map((node) => [node.category.id, node]))
  const visited = new Set<string>()
  let current = byId.get(id)
  let depth = 0
  while (current) {
    if (visited.has(current.category.id)) return Number.POSITIVE_INFINITY
    visited.add(current.category.id)
    depth++
    const parentId = current.category.parentId
    current = parentId ? byId.get(parentId) : undefined
  }

  return depth
}

export function categoryDescendantIds(
  nodes: TreeNode[],
  id: string,
): Set<string> {
  const children = new Map<string, string[]>()
  for (const node of nodes) {
    if (!node.category.parentId) continue
    const group = children.get(node.category.parentId) ?? []
    group.push(node.category.id)
    children.set(node.category.parentId, group)
  }
  const descendants = new Set<string>()
  const visit = (parent: string) => {
    for (const child of children.get(parent) ?? []) {
      descendants.add(child)
      visit(child)
    }
  }
  visit(id)

  return descendants
}

export function categoryBreadcrumb(nodes: TreeNode[], id: string): string[] {
  const byId = new Map(nodes.map((node) => [node.category.id, node.category]))
  const result: string[] = []
  let current = byId.get(id)
  while (current) {
    result.unshift(current.name)
    current = current.parentId ? byId.get(current.parentId) : undefined
  }

  return result
}
