import {
  createStructureBatch,
  moveCategoryDraft,
  reorderCategoryDraft,
} from './structureDraft'
import type { TreeNode } from '@/shared/api/generated/model'
import { describe, expect, it } from 'vitest'

function node(
  id: string,
  order: number,
  effectivelyVisible: boolean,
): TreeNode {
  return {
    category: {
      id,
      parentId: null,
      name: id,
      slug: id.toLowerCase(),
      description: null,
      imageAssetId: null,
      image: null,
      status: effectivelyVisible ? 'ACTIVE' : 'INACTIVE',
      visibility: effectivelyVisible ? 'PUBLIC' : 'PRIVATE',
      displayOrder: order,
      version: 1,
      structureRevision: 4,
      createdAt: '2026-01-01T00:00:00Z',
      createdBy: '11111111-1111-4111-8111-111111111111',
      updatedAt: '2026-01-01T00:00:00Z',
      updatedBy: '11111111-1111-4111-8111-111111111111',
      effectivelyVisible,
      breadcrumb: [id],
    },
    depth: 1,
    effectivelyVisible,
  }
}

describe('structure draft model', () => {
  it('reorders visible slots while leaving hidden sibling slots in place', () => {
    const initial = [
      node('A', 0, true),
      node('X', 1, false),
      node('B', 2, true),
    ]
    const result = reorderCategoryDraft(
      initial,
      null,
      ['B', 'A'],
      'EFFECTIVELY_VISIBLE',
    )

    expect(
      [...result]
        .sort(
          (left, right) =>
            left.category.displayOrder - right.category.displayOrder,
        )
        .map((item) => item.category.id),
    ).toEqual(['B', 'X', 'A'])
    expect(
      [...result]
        .sort(
          (left, right) =>
            left.category.displayOrder - right.category.displayOrder,
        )
        .map((item) => item.category.displayOrder),
    ).toEqual([0, 1, 2])
  })

  it('creates an atomic request with only changed visible sibling IDs', () => {
    const initial = [
      node('A', 0, true),
      node('X', 1, false),
      node('B', 2, true),
    ]
    const draft = reorderCategoryDraft(
      initial,
      null,
      ['B', 'A'],
      'EFFECTIVELY_VISIBLE',
    )
    const request = createStructureBatch(
      initial,
      draft,
      4,
      'EFFECTIVELY_VISIBLE',
      new Set([null]),
    )

    expect(request).toMatchObject({
      expectedStructureRevision: 4,
      projection: 'EFFECTIVELY_VISIBLE',
      moves: [],
      orders: [{ parentId: null, orderedIds: ['B', 'A'] }],
    })
    expect(request.expectedVersions.map((item) => item.categoryId)).toEqual([
      'B',
      'A',
    ])
  })

  it('leaves the anchor empty when moving into an empty destination group', () => {
    const destination = { ...node('D', 0, true) }
    const moving = { ...node('M', 1, true) }
    const initial = [destination, moving]
    const draft = moveCategoryDraft(initial, 'M', 'D', 'EFFECTIVELY_VISIBLE')

    const request = createStructureBatch(
      initial,
      draft,
      4,
      'EFFECTIVELY_VISIBLE',
      new Set(),
    )
    expect(request.moves).toEqual([{ categoryId: 'M', parentId: 'D' }])
  })

  it('anchors a visible move to a visible sibling and leaves hidden slots out', () => {
    const destination = node('D', 0, true)
    const hidden = node('H', 0, false)
    const visible = node('V', 1, true)
    const moving = node('M', 1, true)
    const initial = [
      destination,
      { ...hidden, category: { ...hidden.category, parentId: 'D' } },
      { ...visible, category: { ...visible.category, parentId: 'D' } },
      moving,
    ]
    const draft = moveCategoryDraft(initial, 'M', 'D', 'EFFECTIVELY_VISIBLE')
    const request = createStructureBatch(
      initial,
      draft,
      4,
      'EFFECTIVELY_VISIBLE',
      new Set(),
    )

    expect(request.moves).toEqual([
      { categoryId: 'M', parentId: 'D', afterId: 'V' },
    ])
    expect(
      request.expectedVersions.map((item) => item.categoryId),
    ).not.toContain('H')
  })

  it('serializes a valid parent and child inversion in dependency order', () => {
    const parent = node('A', 0, true)
    const childNode = node('B', 0, true)
    const child = {
      ...childNode,
      category: {
        ...childNode.category,
        parentId: 'A',
        breadcrumb: ['A', 'B'],
      },
      depth: 2,
    }
    const initial = [parent, child]
    const draft = moveCategoryDraft(
      moveCategoryDraft(initial, 'B', null, 'EFFECTIVELY_VISIBLE'),
      'A',
      'B',
      'EFFECTIVELY_VISIBLE',
    )
    const request = createStructureBatch(
      initial,
      draft,
      4,
      'EFFECTIVELY_VISIBLE',
      new Set(),
    )

    expect(request.moves).toEqual([
      { categoryId: 'B', parentId: null },
      { categoryId: 'A', parentId: 'B' },
    ])
  })
})
