import { create } from 'zustand'

interface UpdateActivity {
  operations: number
  applying: boolean
}

export const useUpdateActivity = create<UpdateActivity>(() => ({ operations: 0, applying: false }))

export function beginOperation() {
  if (useUpdateActivity.getState().applying) return null
  useUpdateActivity.setState(({ operations }) => ({ operations: operations + 1 }))
  return () => useUpdateActivity.setState(({ operations }) => ({ operations: operations - 1 }))
}

export function lockForUpdate() {
  const { operations, applying } = useUpdateActivity.getState()
  if (operations || applying) return false
  useUpdateActivity.setState({ applying: true })
  return true
}
