import type { ReactNode } from 'react'
import { ChevronDown, ChevronLeft, ChevronRight, ChevronUp, Search } from 'lucide-react'
import { Button } from './Primitives'

export interface Column<Row> {
  id: string
  label: string
  cell: (row: Row) => ReactNode
  sort?: 'ascending' | 'descending' | 'none'
  onSort?: () => void
}

export function DataTable<Row extends { id: string }>({ rows, columns, label }: {
  rows: Row[]; columns: Column<Row>[]; label: string
}) {
  return <div className="table-wrap">
    <table className="data-table" aria-label={label} role="table">
      <thead role="rowgroup"><tr role="row">{columns.map((column) => {
        const SortIcon = column.sort === 'ascending' ? ChevronUp : ChevronDown
        return <th key={column.id} scope="col" role="columnheader" aria-sort={column.sort}>
          {column.onSort ? <button type="button" className="sort-head" onClick={column.onSort}>{column.label}<SortIcon size={14} aria-hidden="true" /></button>
            : <span className={column.id === 'actions' ? 'sr-only' : undefined}>{column.label}</span>}
        </th>
      })}</tr></thead>
      <tbody role="rowgroup">{rows.map((row) => <tr role="row" key={row.id}>
        {columns.map((column) => <td role="cell" key={column.id} data-label={column.label} data-column={column.id}>{column.cell(row)}</td>)}
      </tr>)}</tbody>
    </table>
  </div>
}

export function SearchField({ value, onChange, label, placeholder }: {
  value: string; onChange: (value: string) => void; label: string; placeholder?: string
}) {
  return <label className="search-field">
    <Search size={17} aria-hidden="true" />
    <span className="sr-only">{label}</span>
    <input className="control" type="search" placeholder={placeholder ?? label} value={value} onChange={(event) => onChange(event.target.value)} />
  </label>
}

export function Pagination({ count, page, pageSize, onChange }: {
  count: number; page: number; pageSize: number; onChange: (page: number) => void
}) {
  const start = count > 0 ? (page - 1) * pageSize + 1 : 0
  const end = Math.min(count, page * pageSize)
  const pages = Math.max(1, Math.ceil(count / pageSize))
  return <div className="pagination">
    <span aria-live="polite">{start}–{end} sur {count} résultat{count === 1 ? '' : 's'}</span>
    {pages > 1 && <nav aria-label="Pagination" className="pagination-actions">
      <Button variant="secondary" className="icon-button" aria-label="Page précédente" disabled={page <= 1} onClick={() => onChange(page - 1)}><ChevronLeft size={16} aria-hidden="true" /></Button>
      <span aria-current="page" className="page-number">{page}</span>
      <Button variant="secondary" className="icon-button" aria-label="Page suivante" disabled={page >= pages} onClick={() => onChange(page + 1)}><ChevronRight size={16} aria-hidden="true" /></Button>
    </nav>}
  </div>
}
