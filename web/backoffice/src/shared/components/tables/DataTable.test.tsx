import { DataTable, type DataTableColumn } from './DataTable'
import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { afterEach, expect, it, vi } from 'vitest'

const rows = [
  { id: 'z', name: 'Zulu' },
  { id: 'a', name: 'Alpha' },
]
const columns: DataTableColumn<(typeof rows)[number]>[] = [
  {
    id: 'name',
    header: 'Name',
    sortable: true,
    rowHeader: true,
    cell: (row) => row.name,
  },
  {
    id: 'actions',
    header: 'Actions',
    cell: (row) => <button>Edit {row.name}</button>,
  },
]
afterEach(cleanup)

it('controls server sorting and pagination without sorting or slicing the received rows', async () => {
  const user = userEvent.setup()
  const changeSort = vi.fn()
  const changePage = vi.fn()
  function ServerPage() {
    const [sorting, setSorting] = useState({ id: 'createdAt', desc: true })
    const [pageIndex, setPageIndex] = useState(1)

    return (
      <DataTable
        data={rows}
        columns={columns}
        caption="Server records"
        sorting={sorting}
        onSortChange={(id, direction) => {
          changeSort(id, direction)
          setSorting({ id, desc: direction === 'desc' })
        }}
        pagination={{
          pageIndex,
          pageSize: 1,
          pageCount: 3,
          onPageChange: (page) => {
            changePage(page)
            setPageIndex(page)
          },
          label: 'Pages',
          summary: `Page ${pageIndex + 1}`,
          previousLabel: 'Previous',
          nextLabel: 'Next',
        }}
      />
    )
  }
  render(<ServerPage />)
  const table = screen.getByRole('table', { name: 'Server records' })
  const rowNames = () =>
    within(table)
      .getAllByRole('rowheader')
      .map((cell) => cell.textContent)
  expect(rowNames()).toEqual(['Zulu', 'Alpha'])
  await user.click(screen.getByRole('button', { name: 'Name' }))
  expect(changeSort).toHaveBeenLastCalledWith('name', 'asc')
  expect(screen.getByRole('columnheader', { name: 'Name' })).toHaveAttribute(
    'aria-sort',
    'ascending',
  )
  await user.click(screen.getByRole('button', { name: 'Name' }))
  expect(changeSort).toHaveBeenLastCalledWith('name', 'desc')
  expect(rowNames()).toEqual(['Zulu', 'Alpha'])
  await user.click(screen.getByRole('button', { name: 'Next' }))
  expect(changePage).toHaveBeenLastCalledWith(2)
  expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled()
  await user.click(screen.getByRole('button', { name: 'Previous' }))
  expect(changePage).toHaveBeenLastCalledWith(1)
  expect(rowNames()).toEqual(['Zulu', 'Alpha'])
})

it('disables pagination while fetching and renders updated row data and actions', () => {
  const props = {
    columns,
    caption: 'Records',
    sorting: { id: 'name', desc: false },
    onSortChange: vi.fn(),
    pagination: {
      pageIndex: 0,
      pageSize: 20,
      pageCount: 2,
      onPageChange: vi.fn(),
      label: 'Pages',
      summary: 'Page 1',
      previousLabel: 'Previous',
      nextLabel: 'Next',
    },
  }
  const { rerender } = render(<DataTable {...props} data={rows} busy />)
  expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled()
  rerender(<DataTable {...props} data={[{ id: 'z', name: 'Updated' }]} />)
  expect(screen.getByRole('rowheader', { name: 'Updated' })).toBeVisible()
  expect(screen.getByRole('button', { name: 'Edit Updated' })).toBeVisible()
  expect(screen.queryByText('Zulu')).not.toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Next' })).toBeEnabled()
})

it('keeps screen-reader-only table content anchored to its horizontal scroll region', () => {
  render(
    <DataTable
      data={rows}
      columns={columns}
      caption="Server records"
      sorting={{ id: 'name', desc: false }}
      onSortChange={vi.fn()}
      pagination={{
        pageIndex: 0,
        pageSize: 20,
        pageCount: 1,
        onPageChange: vi.fn(),
        label: 'Pages',
        summary: 'Page 1',
        previousLabel: 'Previous',
        nextLabel: 'Next',
      }}
    />,
  )

  const table = screen.getByRole('table', { name: 'Server records' })
  const scrollRegion = table.parentElement

  expect(scrollRegion).toHaveClass('relative', 'overflow-x-auto')
  expect(scrollRegion).toContainElement(table.querySelector('caption'))
})
