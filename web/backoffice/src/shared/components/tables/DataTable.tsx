import { Button } from '@/shared/components/ui/button'
import {
  type ColumnDef,
  rowPaginationFeature,
  rowSortingFeature,
  tableFeatures,
  useTable,
} from '@tanstack/react-table'
import { ArrowDown, ArrowUp, ArrowUpDown } from 'lucide-react'
import { type ReactNode, useMemo } from 'react'

const features = tableFeatures({ rowSortingFeature, rowPaginationFeature })

export type DataTableColumn<T> = {
  id: string
  header: ReactNode
  cell: (record: T) => ReactNode
  rowHeader?: boolean
  sortable?: boolean
  sortDescFirst?: boolean
}

type DataTableProps<T extends { id: string }> = {
  data: T[]
  columns: DataTableColumn<T>[]
  caption: ReactNode
  busy?: boolean
  sorting: { id: string; desc: boolean }
  onSortChange: (id: string, direction: 'asc' | 'desc') => void
  pagination: {
    pageIndex: number
    pageSize: number
    pageCount: number
    onPageChange: (page: number) => void
    label: string
    summary: ReactNode
    previousLabel: string
    nextLabel: string
  }
}

/** Renders a server-provided page. URL/query state stays with the caller. */
export function DataTable<T extends { id: string }>({
  data,
  columns,
  caption,
  busy = false,
  sorting,
  onSortChange,
  pagination,
}: DataTableProps<T>) {
  const definitions = useMemo<ColumnDef<typeof features, T>[]>(
    () =>
      columns.map((column) => ({
        id: column.id,
        header: () => column.header,
        cell: ({ row }) => column.cell(row.original),
        accessorFn: (record) => record,
        enableSorting: column.sortable ?? false,
        sortDescFirst: column.sortDescFirst ?? false,
      })),
    [columns],
  )
  const table = useTable({
    features,
    columns: definitions,
    data,
    getRowId: (record) => record.id,
    manualSorting: true,
    manualPagination: true,
    autoResetPageIndex: false,
    enableMultiSort: false,
    enableSortingRemoval: false,
    pageCount: pagination.pageCount,
    state: {
      sorting: [sorting],
      pagination: {
        pageIndex: pagination.pageIndex,
        pageSize: pagination.pageSize,
      },
    },
    onSortingChange: (updater) => {
      const next = typeof updater === 'function' ? updater([sorting]) : updater
      if (next[0]) onSortChange(next[0].id, next[0].desc ? 'desc' : 'asc')
    },
    onPaginationChange: (updater) => {
      const current = {
        pageIndex: pagination.pageIndex,
        pageSize: pagination.pageSize,
      }
      const next = typeof updater === 'function' ? updater(current) : updater
      pagination.onPageChange(next.pageIndex)
    },
  })

  return (
    <>
      <div
        className="relative overflow-x-auto border-y border-border"
        aria-busy={busy}
      >
        <table className="w-full min-w-[50rem] border-collapse bg-card text-left text-sm [&_tbody_td]:h-[4.5rem] [&_tbody_th]:h-[4.5rem] [&_tbody_th]:min-w-40 [&_tbody_th]:font-semibold [&_tbody_tr:last-child_td]:border-b-0 [&_tbody_tr:last-child_th]:border-b-0 [&_td]:border-b [&_td]:border-border [&_td]:p-3 [&_td]:px-5 [&_td]:align-middle [&_th]:border-b [&_th]:border-border [&_th]:p-3 [&_th]:px-5 [&_th]:align-middle [&_thead_th]:h-11 [&_thead_th]:bg-muted [&_thead_th]:text-xs [&_thead_th]:font-semibold [&_thead_th]:whitespace-nowrap [&_thead_th]:text-muted-foreground">
          <caption className="sr-only">{caption}</caption>
          <thead>
            {table.getHeaderGroups().map((group) => (
              <tr key={group.id}>
                {group.headers.map((header) => {
                  const direction = header.column.getIsSorted()

                  return (
                    <th
                      key={header.id}
                      scope="col"
                      aria-sort={
                        direction
                          ? direction === 'asc'
                            ? 'ascending'
                            : 'descending'
                          : undefined
                      }
                    >
                      {header.column.getCanSort() ? (
                        <button
                          type="button"
                          onClick={header.column.getToggleSortingHandler()}
                          className="inline-flex items-center gap-1.5 border-0 bg-transparent p-0 text-left font-semibold text-inherit focus-visible:rounded-sm focus-visible:outline-3 focus-visible:outline-offset-3 focus-visible:outline-ring [&_svg]:size-3.5 [&_svg]:shrink-0"
                        >
                          <table.FlexRender header={header} />
                          {direction === 'asc' ? (
                            <ArrowUp aria-hidden="true" />
                          ) : direction === 'desc' ? (
                            <ArrowDown aria-hidden="true" />
                          ) : (
                            <ArrowUpDown aria-hidden="true" />
                          )}
                        </button>
                      ) : (
                        <table.FlexRender header={header} />
                      )}
                    </th>
                  )
                })}
              </tr>
            ))}
          </thead>
          <tbody>
            {table.getRowModel().rows.map((row) => (
              <tr key={row.id}>
                {row.getAllCells().map((cell, index) =>
                  columns[index]?.rowHeader ? (
                    <th key={cell.id} scope="row">
                      <table.FlexRender cell={cell} />
                    </th>
                  ) : (
                    <td key={cell.id}>
                      <table.FlexRender cell={cell} />
                    </td>
                  ),
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <nav
        aria-label={pagination.label}
        className="flex flex-wrap items-center justify-between gap-3 text-sm text-muted-foreground"
      >
        <span>{pagination.summary}</span>
        <div className="flex gap-3">
          <Button
            variant="outline"
            disabled={busy || !table.getCanPreviousPage()}
            onClick={() => table.previousPage()}
          >
            {pagination.previousLabel}
          </Button>
          <Button
            variant="outline"
            disabled={busy || !table.getCanNextPage()}
            onClick={() => table.nextPage()}
          >
            {pagination.nextLabel}
          </Button>
        </div>
      </nav>
    </>
  )
}
