import type { LucideIcon } from 'lucide-react'

export interface Metric {
  label: string
  value: number | null
  icon: LucideIcon
  tone?: 'teal' | 'slate' | 'emerald'
}

export function MetricGrid({ metrics }: { metrics: Metric[] }) {
  return <dl className="metric-grid">{metrics.map(({ label, value, icon: Icon, tone = 'teal' }) =>
    <div key={label} className="metric card">
      <span className={'metric-icon metric-' + tone} aria-hidden="true"><Icon size={21} strokeWidth={1.8} /></span>
      <div><dt>{label}</dt><dd>{value ?? <span aria-label="Indisponible">—</span>}</dd></div>
    </div>)}</dl>
}
