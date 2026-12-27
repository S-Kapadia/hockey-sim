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
export type TeamRef = { teamId: number; abbreviation: string; name: string }
export type ScheduleGame = {
  gameId: number
  date: string
  phase: string
  startSlot: string
  home: TeamRef
  away: TeamRef
  status: 'SCHEDULED' | 'FINAL'
  homeScore: number | null
  awayScore: number | null
  wentToOvertime: boolean
  wentToShootout: boolean
}
export type ScheduleResponse = { season: number; games: ScheduleGame[] }
export type PlayerRef = { playerId: number; name: string; position: string; nationality: string }
export type ScoringRow = {
  period: number
  periodLabel: string
  time: string
  scoringTeam: TeamRef
  scorer: PlayerRef
  assists: PlayerRef[]
  strength: string
}
export type ThreeStar = {
  rank: number
  playerId: number
  name: string
  nationality: string
  position: string
  goalie: boolean
  team: TeamRef | null
  score: number
}
export type GameSummary = {
  gameId: number
  date: string
  phase: string
  home: TeamRef
  away: TeamRef
  homeScore: number
  awayScore: number
  wentToOvertime: boolean
  wentToShootout: boolean
  scoring: ScoringRow[]
  threeStars: ThreeStar[]
}
export type ArchetypeShare = { name: string; share: number }
export type RosterPlayer = {
  playerId: number
  firstName: string
  lastName: string
  name: string
  nationality: string
  position: string
  jerseyNumber: number
  status: string
  ovr: number | null
  archetypes: ArchetypeShare[]
  capHitProxy: number | null
}
export type TeamRoster = { team: TeamRef; season: number; players: RosterPlayer[] }
export type SkaterStats = { playerId: number; name: string; nationality: string; position: string; teamId: number; team: string; gp: number; goals: number; assists: number; points: number; plusMinus: number; pim: number; shots: number; shootingPercentage: number; toiPerGameMinutes: number; ppPoints: number; shPoints: number; hits: number; blocks: number }
export type GoalieStats = { playerId: number; name: string; nationality: string; teamId: number; team: string; gp: number; starts: number; wins: number; losses: number; overtimeLosses: number; savePercentage: number; gaa: number; shutouts: number }
export type TeamStats = { teamId: number; abbreviation: string; name: string; gp: number; points: number; goalsFor: number; goalsAgainst: number; powerPlayPercentage: number; penaltyKillPercentage: number; shotsForPerGame: number; shotsAgainstPerGame: number }
export type SeasonStats = { season: number; skaters: SkaterStats[]; goalies: GoalieStats[]; teams: TeamStats[] }
export type PlayerSeasonStats = {
  season: number
  team: TeamRef
  league: string
  games: number
  goals: number
  assists: number
  points: number
  plusMinus: number
  wins: number
  losses: number
  overtimeLosses: number
  saves: number
  shotsAgainst: number
  savePercentage: number
}
export type PlayerPage = {
  player: PlayerRef
  bio: {
    nationality: string
    birthDate: string
    birthplaceCity: string
    birthplaceRegion: string
    heightCm: number
    weightKg: number
    shoots: string
    position: string
    secondaryPosition: string | null
    jerseyNumber: number
    ovr: number | null
  }
  archetypes: ArchetypeShare[]
  seasonStats: PlayerSeasonStats[]
}

export type SimulationOperation = 'DAY' | 'WEEK' | 'REGULAR_SEASON' | 'PLAYOFFS'
export type SimulationProgress = {
  state: 'IDLE' | 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'COMPLETE'
  operation: SimulationOperation | null
  currentDate: string
  phase: string
  completedDays: number
  message: string | null
  seasonComplete: boolean
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`/api/v1${path}`, {
    ...init,
    headers: { 'Content-Type': 'application/json', ...init?.headers },
  })
  if (!response.ok) {
    const payload = await response.json().catch(() => null)
    const code = payload?.error?.code ?? `HTTP_${response.status}`
    const message = payload?.error?.message ?? 'The server rejected the request.'
    throw new Error(`${code}: ${message}`)
  }
  return response.json() as Promise<T>
}

export const getLeagues = () => request<{ leagues: League[] }>('/leagues')
export const getLeague = (id: string) => request<League>(`/leagues/${encodeURIComponent(id)}`)
export const openLeague = (id: string) =>
  request<League>(`/leagues/${encodeURIComponent(id)}/open`, { method: 'POST' })
export const getStandings = (id: string, season: number) =>
  request<StandingsResponse>(`/leagues/${encodeURIComponent(id)}/standings?season=${season}`)
export const getSchedule = (id: string, season: number) =>
  request<ScheduleResponse>(`/leagues/${encodeURIComponent(id)}/schedule?season=${season}`)
export const getGameSummary = (id: string, gameId: number) =>
  request<GameSummary>(`/leagues/${encodeURIComponent(id)}/games/${gameId}`)
export const getTeamRoster = (id: string, teamId: number, season: number) =>
  request<TeamRoster>(`/leagues/${encodeURIComponent(id)}/teams/${teamId}/roster?season=${season}`)
export const getSeasonStats = (id: string, season: number) => request<SeasonStats>(`/leagues/${encodeURIComponent(id)}/stats?season=${season}`)
export const getPlayerPage = (id: string, playerId: number, season: number) =>
  request<PlayerPage>(`/leagues/${encodeURIComponent(id)}/players/${playerId}?season=${season}`)
export const getSimulationProgress = (id: string) =>
  request<SimulationProgress>(`/leagues/${encodeURIComponent(id)}/simulation`)
export const startSimulation = (id: string, operation: SimulationOperation) =>
  request<SimulationProgress>(`/leagues/${encodeURIComponent(id)}/simulation`, {
    method: 'POST', body: JSON.stringify({ operation }),
  })
export const createLeague = (name: string, seed: number) =>
  request<League>('/leagues', { method: 'POST', body: JSON.stringify({ name, seed }) })
