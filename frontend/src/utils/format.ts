const dateFormatter = new Intl.DateTimeFormat('fr-FR', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  timeZone: 'UTC',
})

const timeFormatter = new Intl.DateTimeFormat('fr-FR', {
  hour: '2-digit',
  minute: '2-digit',
  timeZone: 'UTC',
})

const numberFormatter = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 1 })

export function formatDate(date: string) {
  return dateFormatter.format(new Date(date))
}

export function formatTime(date: string) {
  return timeFormatter.format(new Date(date)) + ' UTC'
}

export function formatSize(bytes: number) {
  if (bytes >= 1_048_576) return numberFormatter.format(bytes / 1_048_576) + ' Mio'
  if (bytes >= 1024) return numberFormatter.format(bytes / 1024) + ' Kio'
  return bytes + ' octets'
}

export function initials(name: string) {
  return name.trim().split(/\s+/).slice(0, 2).map((part) => part.charAt(0)).join('').toUpperCase()
}

export function searchText(value: string) {
  return value.toLocaleLowerCase('fr').normalize('NFD').replace(/\p{Diacritic}/gu, '')
}
