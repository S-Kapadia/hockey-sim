import { useMemo, useState, type ChangeEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createLeague, getGameSummary, getLeagues, getPlayerPage, getSchedule, getStandings, getTeamRoster, openLeague, type League } from './api'
import { GameSummaryPanel, PlayerProfilePanel, ScheduleTable, StandingsTable, TeamRosterPanel } from './pages'

type Page = { kind: 'standings' } | { kind: 'schedule' } | { kind: 'game'; gameId: number }
  | { kind: 'team'; teamId: number } | { kind: 'player'; playerId: number }

export default function App() {
  const [selectedId, setSelectedId] = useState('')
  const [page, setPage] = useState<Page>({ kind: 'standings' })
  const [name, setName] = useState('')
  const [seed, setSeed] = useState('42')
  const [formError, setFormError] = useState('')
  const cache = useQueryClient()
  const leaguesQuery = useQuery({ queryKey: ['leagues'], queryFn: getLeagues })
  const selectedQuery = useQuery({
    queryKey: ['league-open', selectedId],
    queryFn: () => openLeague(selectedId),
    enabled: Boolean(selectedId),
  })
  const season = selectedQuery.data?.season
  const standingsQuery = useQuery({ queryKey: ['standings', selectedId, season],
    queryFn: () => getStandings(selectedId, season!), enabled: page.kind === 'standings' && Boolean(selectedId && season) })
  const scheduleQuery = useQuery({ queryKey: ['schedule', selectedId, season],
    queryFn: () => getSchedule(selectedId, season!), enabled: page.kind === 'schedule' && Boolean(selectedId && season) })
  const gameQuery = useQuery({ queryKey: ['game', selectedId, page.kind === 'game' ? page.gameId : null],
    queryFn: () => getGameSummary(selectedId, (page as Extract<Page, { kind: 'game' }>).gameId),
    enabled: page.kind === 'game' && Boolean(selectedId) })
  const teamQuery = useQuery({ queryKey: ['team-roster', selectedId, page.kind === 'team' ? page.teamId : null, season],
    queryFn: () => getTeamRoster(selectedId, (page as Extract<Page, { kind: 'team' }>).teamId, season!),
    enabled: page.kind === 'team' && Boolean(selectedId && season) })
  const playerQuery = useQuery({ queryKey: ['player', selectedId, page.kind === 'player' ? page.playerId : null, season],
    queryFn: () => getPlayerPage(selectedId, (page as Extract<Page, { kind: 'player' }>).playerId, season!),
    enabled: page.kind === 'player' && Boolean(selectedId && season) })
  const create = useMutation({
    mutationFn: () => createLeague(name.trim(), Number(seed)),
    onSuccess: async (league) => {
      setFormError('')
      setSelectedId(league.id)
      setPage({ kind: 'standings' })
      setName('')
      await cache.invalidateQueries({ queryKey: ['leagues'] })
    },
    onError: (error) => setFormError(error.message),
  })
  const selected: League | undefined = selectedQuery.data
  const pageTitle = useMemo(() => {
    if (page.kind === 'standings') return 'Standings'
    if (page.kind === 'schedule') return 'Schedule & results'
    if (page.kind === 'game') return 'Game summary'
    if (page.kind === 'team') return 'Team roster'
    return 'Player profile'
  }, [page])

  const chooseLeague = (event: ChangeEvent<HTMLSelectElement>) => {
    setSelectedId(event.target.value)
    setPage({ kind: 'standings' })
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <a className="brand" href="#home" aria-label="Hockey Sim home" onClick={(event) => { event.preventDefault(); setPage({ kind: 'standings' }) }}><span className="brand-mark">HS</span><span>HOCKEY <b>SIM</b></span></a>
        <div className="season-label">LEAGUE VIEWER <i /> LOCAL SAVE</div>
      </header>
      <main>
        <section className="league-header">
          <div><p className="eyebrow">CONTROL ROOM / LEAGUE</p>
            <h1>{selectedQuery.isError ? 'Save could not be opened' : selected?.name ?? 'Open a league'}</h1>
            <p className="subhead">{selected ? `${selected.season} season · ${selected.phase.replaceAll('_', ' ')} · ${selected.currentDate}` : 'Choose a save or create a new seeded league.'}</p>
          </div>
          <div className="league-picker"><label htmlFor="league-select">LEAGUE SAVE</label>
            <select id="league-select" value={selectedId} onChange={chooseLeague}>
              <option value="">Select league…</option>
              {(leaguesQuery.data?.leagues ?? []).map((league) => <option value={league.id} key={league.id}>{league.name}</option>)}
            </select>
          </div>
        </section>

        <section className="create-panel" aria-labelledby="create-heading">
          <div className="panel-title"><div><p className="eyebrow">NEW SAVE</p><h2 id="create-heading">Create league</h2></div><span className="seed-tag">SEEDED SIM</span></div>
          <form onSubmit={(event) => { event.preventDefault(); create.mutate() }} className="create-form">
            <label>League name<input value={name} onChange={(event) => setName(event.target.value)} placeholder="e.g. Northstar" required maxLength={40} /></label>
            <label>Seed<input value={seed} onChange={(event) => setSeed(event.target.value)} inputMode="numeric" type="number" required /></label>
            <button type="submit" disabled={create.isPending || !name.trim()}>{create.isPending ? 'Creating…' : 'Create league'}</button>
          </form>
          {formError && <p className="error-message" role="alert">{formError}</p>}
        </section>

        {selectedId && <>
          <nav className="page-nav" aria-label="League pages">
            {page.kind === 'team' || page.kind === 'player' || page.kind === 'game'
              ? <button className="nav-button" onClick={() => setPage({ kind: 'standings' })}>← Standings</button>
              : <><button className={`nav-button ${page.kind === 'standings' ? 'active' : ''}`} onClick={() => setPage({ kind: 'standings' })}>Standings</button>
                <button className={`nav-button ${page.kind === 'schedule' ? 'active' : ''}`} onClick={() => setPage({ kind: 'schedule' })}>Schedule</button></>}
            <span className="table-note">{pageTitle.toUpperCase()}</span>
          </nav>
          {selectedQuery.isLoading && <section className="standings-panel"><p className="state-message">Opening save…</p></section>}
          {selectedQuery.isError && <section className="standings-panel"><p className="state-message error-message" role="alert">{selectedQuery.error.message}</p></section>}
          {selected && page.kind === 'standings' && <section className="standings-panel" aria-labelledby="standings-heading">
            <div className="panel-title standings-title"><div><p className="eyebrow">REGULAR SEASON · {standingsQuery.data?.currentDate ?? selected.currentDate}</p><h2 id="standings-heading">Standings</h2></div><span className="table-note">POINTS · TIEBREAKS · LAST 10</span></div>
            {standingsQuery.isLoading && <p className="state-message">Loading standings…</p>}
            {standingsQuery.isError && <p className="state-message error-message" role="alert">{standingsQuery.error.message}</p>}
            {standingsQuery.data && <StandingsTable rows={standingsQuery.data.teams} onTeam={(teamId) => setPage({ kind: 'team', teamId })} />}
            {standingsQuery.data?.teams.length === 0 && <p className="state-message">No teams in this save yet.</p>}
          </section>}
          {selected && page.kind === 'schedule' && <section className="standings-panel">
            <div className="panel-title standings-title"><div><p className="eyebrow">{selected.season} SEASON</p><h2>Schedule & results</h2></div><span className="table-note">{scheduleQuery.data?.games.length ?? '—'} GAMES</span></div>
            {scheduleQuery.isLoading && <p className="state-message">Loading schedule…</p>}
            {scheduleQuery.isError && <p className="state-message error-message" role="alert">{scheduleQuery.error.message}</p>}
            {scheduleQuery.data && <ScheduleTable games={scheduleQuery.data.games} onTeam={(teamId) => setPage({ kind: 'team', teamId })} onGame={(gameId) => setPage({ kind: 'game', gameId })} />}
          </section>}
          {selected && page.kind === 'game' && <DetailState loading={gameQuery.isLoading} error={gameQuery.error?.message}>
            {gameQuery.data && <GameSummaryPanel game={gameQuery.data} onTeam={(teamId) => setPage({ kind: 'team', teamId })} onPlayer={(playerId) => setPage({ kind: 'player', playerId })} />}
          </DetailState>}
          {selected && page.kind === 'team' && <DetailState loading={teamQuery.isLoading} error={teamQuery.error?.message}>
            {teamQuery.data && <TeamRosterPanel roster={teamQuery.data} onPlayer={(playerId) => setPage({ kind: 'player', playerId })} />}
          </DetailState>}
          {selected && page.kind === 'player' && <DetailState loading={playerQuery.isLoading} error={playerQuery.error?.message}>
            {playerQuery.data && <PlayerProfilePanel page={playerQuery.data} />}
          </DetailState>}
        </>}
      </main>
      <footer>HOCKEY SIM <span>·</span> LOCAL LEAGUE DATA</footer>
    </div>
  )
}

function DetailState({ loading, error, children }: { loading: boolean; error?: string; children: React.ReactNode }) {
  if (loading) return <section className="standings-panel"><p className="state-message">Loading…</p></section>
  if (error) return <section className="standings-panel"><p className="state-message error-message" role="alert">{error}</p></section>
  return children
}
