import { workspaceOptions } from '../api/shops'
import { useSession } from '@/features/auth/session'
import { useQuery } from '@tanstack/react-query'

export function useWorkspaceCapabilities() {
  const { subject } = useSession()

  return useQuery(workspaceOptions(subject))
}
