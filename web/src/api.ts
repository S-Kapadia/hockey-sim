export type League = {
  id: string
  name: string
  season: number
  currentDate: string
  phase: string
  seed: number
}

export type Standing = {
  rank: number
  teamId: number
  abbreviation: string
  name: string
  conference: string
  division: string
  gp: number
  wins: number
  losses: number
  otLosses: number
  points: number
  goalsFor: number
  goalsAgainst: number
  regulationWins: number
  regulationOvertimeWins: number
  headToHeadPointsPercentage: number
  l10Wins: number
  l10Losses: number
  l10OtLosses: number
}

export type StandingsResponse = { season: number; currentDate: string; phase: string; teams: Standing[] }

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`/api/v1${path}`, {
    ...init,
    headers: { 'Content-Type': 'application/json', ...init?.headers },
  })
  if (!response.ok) {
    const payload = await response.json().catch(() => null)
    throw new Error(payload?.error?.message ?? `Request failed (${response.status})`)
  }
  return response.json() as Promise<T>
}

export const getLeagues = () => request<{ leagues: League[] }>('/leagues')
export const getLeague = (id: string) => request<League>(`/leagues/${encodeURIComponent(id)}`)
export const openLeague = (id: string) =>
  request<League>(`/leagues/${encodeURIComponent(id)}/open`, { method: 'POST' })
export const getStandings = (id: string, season: number) =>
  request<StandingsResponse>(`/leagues/${encodeURIComponent(id)}/standings?season=${season}`)
export const createLeague = (name: string, seed: number) =>
  request<League>('/leagues', { method: 'POST', body: JSON.stringify({ name, seed }) })
