import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { DataTable, Pagination, SearchField } from '../../components/ui/DataTable'
import { Badge, Button, Card, ContentState, Dialog, Field, LinkButton, Notice, PageHeading } from '../../components/ui/Primitives'
import { changeUserRole, changeUserStatus, createUser, listUsers } from '../../services/businessApi'
import { useAuthStore } from '../../store/authStore'
import type { UserDto } from '../../types/api'
import { roleLabels, targetRoles, type Role } from '../../types/workspace'
import { formatDate, searchText } from '../../utils/format'
import { useQuery } from '../documents/useDocuments'
import { ActionError, QueryContent, useOperation } from './Operations'

const parent = { to: '/administration/utilisateurs', label: 'Utilisateurs' }
const loadUsers = (_key: string, signal: AbortSignal) => listUsers(signal)
const pageSize = 10

function RoleSelect({ role, onChange, disabled }: { role: Role; onChange: (role: Role) => void; disabled?: boolean }) {
  return <Field label="Rôle" id="account-role"><select id="account-role" className="control" value={role} disabled={disabled}
    onChange={(event) => {
      const next = targetRoles.find((role) => role === event.target.value)
      if (next) onChange(next)
    }}>
    {targetRoles.map((role) => <option key={role} value={role}>{roleLabels[role]}</option>)}
  </select></Field>
}

export function LiveAccounts() {
  const query = useQuery('accounts', loadUsers)
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(1)
  return <>
    <PageHeading title="Utilisateurs" description="Consultez les comptes et gérez leurs accès."
      actions={<LinkButton variant="primary" to={parent.to + '/nouveau'}>Créer un utilisateur</LinkButton>} />
    <QueryContent query={query}>{(users) => {
      const filtered = users.filter((user) => searchText(user.email).includes(searchText(search.trim())))
      const current = Math.min(page, Math.max(1, Math.ceil(filtered.length / pageSize)))
      return <Card className="table-card" title="Comptes">
        <div className="table-toolbar"><SearchField label="Rechercher par adresse e-mail" value={search}
          onChange={(value) => { setSearch(value); setPage(1) }} /></div>
        {filtered.length ? <DataTable label="Comptes SecureProof" rows={filtered.slice((current - 1) * pageSize, current * pageSize)} columns={[
          { id: 'email', label: 'Adresse e-mail', cell: (user) => <Link to={parent.to + '/' + user.id}>{user.email}</Link> },
          { id: 'role', label: 'Rôle', cell: (user) => roleLabels[user.role] },
          { id: 'status', label: 'Statut', cell: (user) => <Badge tone={user.enabled ? 'success' : 'warning'}>{user.enabled ? 'Actif' : 'Désactivé'}</Badge> },
          { id: 'date', label: 'Création', cell: (user) => formatDate(user.createdAt) },
        ]} /> : <ContentState title="Aucun compte correspondant" />}
        <Pagination count={filtered.length} page={current} pageSize={pageSize} onChange={setPage} />
      </Card>
    }}</QueryContent>
  </>
}

export function LiveNewAccount() {
  const [role, setRole] = useState<Role>('EMETTEUR')
  const action = useOperation()
  const navigate = useNavigate()
  return <>
    <PageHeading title="Créer un utilisateur" parents={[parent]} />
    <Card title="Informations du compte">
      <form method="post" className="form-stack" onSubmit={(event) => {
        event.preventDefault()
        const form = event.currentTarget
        const fields = new FormData(form)
        const email = String(fields.get('email')).trim()
        const password = String(fields.get('password'))
        const input = form.elements.namedItem('password')
        if (input instanceof HTMLInputElement) input.value = ''
        void action.run(async (signal) => {
          const user = await createUser({ email, password, role }, signal)
          if (!signal.aborted) navigate(parent.to + '/' + user.id)
        })
      }}>
        <Field label="Adresse e-mail" id="account-email"><input className="control" id="account-email" name="email"
          type="email" autoComplete="off" maxLength={254} required disabled={action.running} /></Field>
        <Field label="Mot de passe" id="account-password" hint="Choisissez entre 12 et 128 caractères.">
          <input className="control" id="account-password" name="password" type="password" autoComplete="new-password"
            minLength={12} maxLength={128} disabled={action.running} required aria-describedby="account-password-hint" />
        </Field>
        <RoleSelect role={role} onChange={setRole} disabled={action.running} />
        <ActionError error={action.error} />
        <div className="form-actions"><LinkButton to={parent.to}>Retour</LinkButton>
          <Button type="submit" disabled={action.blocked}>{action.running ? 'Création…' : 'Créer le compte'}</Button></div>
      </form>
    </Card>
  </>
}

export function LiveAccountDetails() {
  const { id } = useParams()
  const query = useQuery('accounts', loadUsers)
  return <>
    <PageHeading title="Détail du compte" parents={[parent]} />
    <QueryContent query={query}>{(users) => {
      const user = users.find((user) => user.id === id?.toLowerCase())
      return user ? <AccountEditor key={user.id} account={user} lastAdmin={user.enabled && user.role === 'ADMIN' &&
        users.filter((user) => user.enabled && user.role === 'ADMIN').length === 1} />
        : <ContentState title="Compte indisponible" action={<LinkButton to={parent.to}>Voir les utilisateurs</LinkButton>} />
    }}</QueryContent>
  </>
}

function AccountEditor({ account, lastAdmin }: { account: UserDto; lastAdmin: boolean }) {
  const me = useAuthStore((state) => state.session?.user.id)
  const [user, setUser] = useState(account)
  const [role, setRole] = useState(account.role)
  const [confirm, setConfirm] = useState<'role' | 'status' | null>(null)
  const action = useOperation()
  const self = user.id === me
  const protectedAdmin = lastAdmin && user.enabled && user.role === 'ADMIN'
  const statusLabel = user.enabled ? 'Désactiver le compte' : 'Activer le compte'
  const label = confirm === 'role' ? 'Changer le rôle' : statusLabel
  return <Card title={user.email} className="form-stack">
    <p>{roleLabels[user.role]} · {user.enabled ? 'Compte actif' : 'Compte désactivé'}</p>
    <p>Créé le {formatDate(user.createdAt)}</p>
    {self ? <Notice>Vous ne pouvez pas modifier votre propre rôle ou statut.</Notice> : protectedAdmin
      ? <Notice>Au moins un compte administrateur actif doit être conservé.</Notice> : <>
        <RoleSelect role={role} onChange={setRole} disabled={action.blocked} />
        <div className="form-actions">
          <Button variant="secondary" disabled={action.blocked || role === user.role} onClick={() => setConfirm('role')}>Changer le rôle</Button>
          <Button variant={user.enabled ? 'danger' : 'primary'} disabled={action.blocked} onClick={() => setConfirm('status')}>{statusLabel}</Button>
        </div>
      </>}
    {action.running && <p role="status">Mise à jour du compte…</p>}
    {action.error?.status === 409 ? <Notice tone="error">Le serveur refuse cette modification. Au moins un administrateur actif doit être conservé.</Notice> : <ActionError error={action.error} />}
    {confirm && <Dialog title={label + ' ?'} onClose={() => setConfirm(null)} footer={<>
      <Button variant="secondary" onClick={() => setConfirm(null)}>Annuler</Button>
      <Button disabled={action.blocked} onClick={() => {
        const operation = confirm
        setConfirm(null)
        void action.run(async (signal) => {
          const updated = operation === 'role' ? await changeUserRole(user.id, role, signal)
            : await changeUserStatus(user.id, !user.enabled, signal)
          if (!signal.aborted) { setUser(updated); setRole(updated.role) }
        }, true)
      }}>Confirmer</Button>
    </>}>{confirm === 'role' ? 'Nouveau rôle · ' + roleLabels[role] : 'Compte concerné · ' + user.email}</Dialog>}
    {action.reauthentication}
  </Card>
}
