import { Check, UserMinus, UserPlus, Users } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useWorkspace } from '../../app/workspace'
import { DataTable, SearchField, type Column } from '../../components/ui/DataTable'
import { DetailLink } from '../../components/ui/DocumentUI'
import { Badge, Button, Card, ContentState, Dialog, Field, LinkButton, PageHeading, Unavailable } from '../../components/ui/Primitives'
import { roleLabels, targetRoles, type Account, type TargetRole } from '../../types/workspace'
import { initials, searchText } from '../../utils/format'

const parent = { label: 'Utilisateurs', to: '/administration/utilisateurs' }

function AccountStatus({ status }: { status: Account['status'] }) {
  return <Badge tone={status === 'active' ? 'success' : 'neutral'}>{status === 'active' ? 'Actif' : 'Désactivé'}</Badge>
}

export function AccountsPage() {
  const { data } = useWorkspace()
  const [query, setQuery] = useState('')
  const [role, setRole] = useState('all')
  const rows = (data?.accounts ?? []).filter((account) =>
    (role === 'all' || account.role === role) && searchText(account.name + ' ' + account.email).includes(searchText(query.trim())))
  const columns: Column<Account>[] = [
    { id: 'user', label: 'Utilisateur', cell: (row) => <div className="person-cell"><span className="avatar" aria-hidden="true">{initials(row.name)}</span>
      <div><Link className="table-link" to={parent.to + '/' + row.id}>{row.name}</Link><small>{row.email}</small></div></div> },
    { id: 'role', label: 'Rôle', cell: (row) => roleLabels[row.role] },
    { id: 'status', label: 'État du compte', cell: (row) => <AccountStatus status={row.status} /> },
    { id: 'actions', label: 'Actions', cell: (row) => <DetailLink to={parent.to + '/' + row.id} label={'Modifier ' + row.name} /> },
  ]
  return <>
    <PageHeading title="Gestion des utilisateurs" description="Consultez les comptes, gérez leurs rôles et contrôlez leur activation."
      actions={<LinkButton to={parent.to + '/nouveau'} variant="primary" icon={<UserPlus size={17} aria-hidden="true" />}>Créer un utilisateur</LinkButton>} />
    <Card className="table-card">
      <div className="table-title"><h2>Comptes</h2>{data && <span className="count-label">{data.accounts.length}</span>}</div>
      <div className="table-toolbar">
        <SearchField value={query} onChange={setQuery} label="Rechercher un utilisateur" placeholder="Rechercher par nom ou e-mail…" />
        <label className="compact-select"><span className="sr-only">Rôle du compte</span>
          <select value={role} onChange={(event) => setRole(event.target.value)}>
            <option value="all">Tous les rôles</option>
            {targetRoles.map((value) => <option value={value} key={value}>{roleLabels[value]}</option>)}
          </select>
        </label>
      </div>
      {!data ? <div className="panel-padding"><Unavailable>La gestion des comptes nécessite l’API d’administration.</Unavailable></div>
        : rows.length ? <DataTable rows={rows} columns={columns} label="Comptes SecureProof" />
        : <ContentState icon={Users} title="Aucun compte trouvé">Essayez une recherche différente ou retirez le filtre de rôle.</ContentState>}
    </Card>
  </>
}

const roleDescriptions: Record<TargetRole, string> = {
  EMETTEUR: 'Importe, protège, vérifie et distribue ses documents.',
  DESTINATAIRE: 'Consulte et télécharge uniquement les copies qui lui sont attribuées.',
  ANALYSTE: 'Soumet des PDF suspects et consulte les résultats d’analyse.',
  ADMIN: 'Gère les comptes, consulte l’audit et accède aux analyses autorisées.',
}

function AccountForm({ account }: { account?: Account }) {
  const { preview } = useWorkspace()
  const [role, setRole] = useState<TargetRole>(account?.role ?? 'EMETTEUR')
  const [review, setReview] = useState<{ email: string; name: string } | null>(null)
  const [confirm, setConfirm] = useState(false)
  const [error, setError] = useState('')

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!preview) return
    const fields = new FormData(event.currentTarget)
    const name = String(fields.get('name')).trim()
    if (!name) {
      setError('Saisissez le nom complet du compte.')
      event.currentTarget.querySelector<HTMLInputElement>('#account-name')?.focus()
      return
    }
    setError('')
    setReview({ name, email: String(fields.get('email')) })
  }

  return <>
    <PageHeading title={account ? 'Modifier un utilisateur' : 'Créer un utilisateur'}
      description={account ? account.name : 'Préparez les informations et le rôle du nouveau compte.'} parents={[parent]}
      actions={account?.status === 'active' && <Button variant="secondary" icon={<UserMinus size={17} aria-hidden="true" />} onClick={() => setConfirm(true)}>Désactiver le compte</Button>} />
    <div className="split-layout">
      <Card title="Informations du compte" actions={account && <AccountStatus status={account.status} />}>
        <form className="form-stack" onSubmit={submit}>
          <Field label="Nom complet" id="account-name" error={error}>
            <input className="control" id="account-name" name="name" defaultValue={account?.name} autoComplete="off"
              aria-invalid={!!error} aria-describedby={error ? 'account-name-error' : undefined} onChange={() => setError('')} required />
          </Field>
          <Field label="Adresse e-mail" id="account-email">
            <input className="control" id="account-email" name="email" type="email" defaultValue={account?.email} autoComplete="off" required />
          </Field>
          {!account && <Field label="Mot de passe initial" id="account-password" hint="12 caractères minimum. Utilisez un mot de passe fictif dans l’aperçu.">
            <input className="control" id="account-password" name="password" type="password" autoComplete="new-password"
              minLength={12} aria-describedby="account-password-hint" required />
          </Field>}
          <Field label="Rôle attribué" id="account-role">
            <select className="control" id="account-role" value={role} onChange={(event) => setRole(event.target.value as TargetRole)}>
              {targetRoles.map((value) => <option value={value} key={value}>{roleLabels[value]}</option>)}
            </select>
          </Field>
          <Unavailable>Les changements de comptes seront transmis une fois l’API d’administration disponible.</Unavailable>
          <div className="form-actions"><LinkButton to={parent.to}>Annuler</LinkButton>
            <Button type="submit" disabled={!preview} icon={<Check size={17} aria-hidden="true" />}>Vérifier les informations</Button></div>
        </form>
      </Card>
      <Card title="Permissions du rôle" actions={<Users size={20} aria-hidden="true" />}>
        <p><strong>{roleLabels[role]}</strong></p><p className="muted mt-2">{roleDescriptions[role]}</p>
      </Card>
    </div>
    {review && <Dialog title="Vérifier le compte" onClose={() => setReview(null)} footer={<>
      <Button variant="secondary" onClick={() => setReview(null)}>Revenir au formulaire</Button><Button disabled>Enregistrer</Button>
    </>}>
      <dl className="details-list"><div><dt>Nom complet</dt><dd>{review.name}</dd></div><div><dt>Adresse e-mail</dt><dd>{review.email}</dd></div>
        <div><dt>Rôle</dt><dd>{roleLabels[role]}</dd></div></dl>
      <div className="mt-4"><Unavailable>Aperçu uniquement. Aucun compte ne sera modifié.</Unavailable></div>
    </Dialog>}
    {confirm && <Dialog title="Désactiver le compte" onClose={() => setConfirm(false)} footer={<>
      <Button variant="secondary" onClick={() => setConfirm(false)}>Annuler</Button><Button variant="danger" disabled>Confirmer la désactivation</Button>
    </>}>
      <p className="mb-4">La désactivation bloque l’accès de {account?.name} à son espace SecureProof.</p>
      <Unavailable>La désactivation nécessite une confirmation et un contrôle côté serveur.</Unavailable>
    </Dialog>}
  </>
}

export function AccountDetailsPage({ create = false }: { create?: boolean }) {
  const { data } = useWorkspace()
  const { id } = useParams()
  const account = data?.accounts.find((row) => row.id === id)
  if (create) return <AccountForm />
  if (account) return <AccountForm key={account.id} account={account} />
  return <>
    <PageHeading title="Détails du compte" parents={[parent]} />
    <ContentState icon={Users} title="Compte indisponible" action={<LinkButton to={parent.to}>Revenir aux utilisateurs</LinkButton>} />
  </>
}
