import {
  buildCategoryTree,
  categoryDescendantIds,
  categorySubtreeHeight,
} from './categoryTree'
import type { Category, TreeNode } from '@/shared/api/generated/model'
import { describe, expect, it } from 'vitest'

function node(
  id: string,
  parentId: string | null,
  displayOrder: number,
  depth: number,
): TreeNode {
  const category: Category = {
    id,
    parentId,
    name: id,
    slug: id,
    description: null,
    imageAssetId: null,
    image: null,
    status: 'ACTIVE',
    visibility: 'PUBLIC',
    displayOrder,
    version: 0,
    structureRevision: 0,
    createdAt: '2026-01-01T00:00:00Z',
    createdBy: id,
    updatedAt: '2026-01-01T00:00:00Z',
    updatedBy: id,
    effectivelyVisible: true,
    breadcrumb: [id],
  }

  return { category, depth, effectivelyVisible: true }
}

describe('category hierarchy helpers', () => {
  it('builds ordered nested rows and calculates moved subtree depth', () => {
    const source = [
      node('child', 'root', 1, 2),
      node('root', null, 0, 1),
      node('grandchild', 'child', 0, 3),
    ]
    const tree = buildCategoryTree(source)

    expect(tree.map((item) => item.category.id)).toEqual(['root'])
    expect(tree[0]?.children.map((item) => item.category.id)).toEqual(['child'])
    expect(categorySubtreeHeight(source, 'child')).toBe(2)
    expect(categoryDescendantIds(source, 'root')).toEqual(
      new Set(['child', 'grandchild']),
    )
  })
})
