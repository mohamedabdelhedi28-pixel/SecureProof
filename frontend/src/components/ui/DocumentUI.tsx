import { ArrowUpRight, Copy, FileText, FileUp, X } from 'lucide-react'
import { useEffect, useId, useRef, useState, type DragEvent } from 'react'
import { Link } from 'react-router-dom'
import type { DocumentStatus, IntegrityVerdict, AttributionVerdict } from '../../types/workspace'
import { formatSize } from '../../utils/format'
import { validatePdf } from '../../utils/pdf'
import { useNotify } from '../feedback/Notifications'
import { Badge, Button, Loading, type Tone } from './Primitives'

export const documentStatuses: Record<DocumentStatus, { label: string; tone: Tone }> = {
  registered: { label: 'Importé', tone: 'neutral' },
  protected: { label: 'Protégé', tone: 'teal' },
  distributed: { label: 'Distribué', tone: 'success' },
}

export const integrityVerdicts: Record<IntegrityVerdict, { label: string; tone: Tone }> = {
  intact: { label: 'Intègre', tone: 'success' },
  modified: { label: 'Modifié', tone: 'warning' },
  unknown: { label: 'Identifiant inconnu', tone: 'warning' },
  unextractable: { label: 'Non extractible', tone: 'neutral' },
}

export const attributionVerdicts: Record<AttributionVerdict, { label: string; tone: Tone }> = {
  confirmed: { label: 'Confirmé', tone: 'success' },
  probable: { label: 'Probable', tone: 'warning' },
  inconclusive: { label: 'Non concluant', tone: 'neutral' },
}

export function DocumentBadge({ status }: { status: DocumentStatus }) {
  const { label, tone } = documentStatuses[status]
  return <Badge tone={tone}>{label}</Badge>
}

export function FileName({ name, secondary, to }: { name: string; secondary?: string; to?: string }) {
  return <div className="file-name">
    <span className="file-icon"><FileText size={18} aria-hidden="true" /></span>
    <span className="file-name-copy">
      {to ? <Link to={to}><bdi>{name}</bdi></Link> : <strong><bdi>{name}</bdi></strong>}
      {secondary && <small>{secondary}</small>}
    </span>
  </div>
}

export function DetailLink({ to, label }: { to: string; label: string }) {
  return <Link className="button button-ghost icon-button row-link" to={to} aria-label={label} title={label}><ArrowUpRight size={17} aria-hidden="true" /></Link>
}

export function Identifier({ label, value }: { label: string; value?: string }) {
  const notify = useNotify()
  const valueRef = useRef<HTMLElement>(null)
  async function copy() {
    if (!value) return
    try {
      await navigator.clipboard.writeText(value)
      notify('Valeur copiée.', 'success')
    } catch {
      if (valueRef.current) {
        const selection = window.getSelection()
        const range = document.createRange()
        range.selectNodeContents(valueRef.current)
        selection?.removeAllRanges()
        selection?.addRange(range)
      }
      notify('Copie indisponible. Vous pouvez copier la valeur sélectionnée.')
    }
  }
  return <div className="identifier">
    <dt>{label}</dt>
    <dd>{value ? <>
      <code ref={valueRef}>{value}</code>
      <Button variant="ghost" className="icon-button" aria-label={'Copier : ' + label} onClick={() => void copy()}><Copy size={16} aria-hidden="true" /></Button>
    </> : <span className="muted">Indisponible</span>}</dd>
  </div>
}

export function PdfPicker({ onFile, disabled = false }: { onFile: (file: File | null) => void; disabled?: boolean }) {
  const id = useId()
  const input = useRef<HTMLInputElement>(null)
  const sequence = useRef(0)
  const [file, setFile] = useState<File | null>(null)
  const [error, setError] = useState('')
  const [checking, setChecking] = useState(false)
  const [dragging, setDragging] = useState(false)

  useEffect(() => () => { sequence.current += 1 }, [])

  function clear() {
    sequence.current += 1
    if (input.current) input.current.value = ''
    setFile(null)
    setError('')
    setChecking(false)
    onFile(null)
  }

  async function select(files: FileList | null) {
    if (disabled || !files?.length) return
    const candidate = files[0]
    const count = files.length
    clear()
    const request = sequence.current
    if (count > 1) {
      setError('Sélectionnez un seul fichier PDF à la fois.')
      return
    }
    setChecking(true)
    const issue = await validatePdf(candidate)
    if (request !== sequence.current) return
    setChecking(false)
    if (issue) setError(issue)
    else {
      setFile(candidate)
      onFile(candidate)
    }
  }

  function drop(event: DragEvent) {
    event.preventDefault()
    setDragging(false)
    void select(event.dataTransfer.files)
  }

  return <div className="pdf-picker">
    <div className={'dropzone' + (dragging ? ' is-dragging' : '')}
      onDragOver={(event) => { event.preventDefault(); if (!disabled) setDragging(true) }}
      onDragLeave={(event) => {
        if (!(event.relatedTarget instanceof Node) || !event.currentTarget.contains(event.relatedTarget)) setDragging(false)
      }}
      onDrop={drop}>
      <span className="state-icon"><FileUp size={24} aria-hidden="true" /></span>
      <p>Glissez votre PDF ici</p>
      <input ref={input} id={id} className="sr-only file-input" type="file" accept=".pdf,application/pdf" disabled={disabled}
        aria-describedby={id + '-hint' + (error ? ' ' + id + '-error' : '')} aria-invalid={!!error}
        onChange={(event) => void select(event.target.files)} />
      <label htmlFor={id} className="button button-secondary" aria-disabled={disabled}>Choisir un fichier PDF</label>
      <small id={id + '-hint'}>Un fichier PDF · 20 Mio maximum</small>
    </div>
    {checking && <Loading text="Contrôle du fichier…" />}
    {error && <p className="field-error" id={id + '-error'} role="alert">{error}</p>}
    {file && <div className="selected-file" role="status">
      <FileName name={file.name} secondary={formatSize(file.size) + ' · Contrôle local réussi (taille et signature)'} />
      <Button variant="ghost" className="icon-button" aria-label="Retirer le fichier" disabled={disabled} onClick={clear}><X size={18} aria-hidden="true" /></Button>
    </div>}
  </div>
}
