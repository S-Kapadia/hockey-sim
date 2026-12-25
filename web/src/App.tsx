import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { flexRender, getCoreRowModel, useReactTable, type ColumnDef } from '@tanstack/react-table'
import { createLeague, getLeagues, getStandings, openLeague, type League, type Standing } from './api'

export default function App() {
  const [selectedId, setSelectedId] = useState('')
  const [name, setName] = useState('')
  const [seed, setSeed] = useState('42')
  const [formError, setFormError] = useState('')
  const cache = useQueryClient()
  const leaguesQuery = useQuery({ queryKey: ['leagues'], queryFn: getLeagues })
  const selectedQuery = useQuery({
    queryKey: ['league', selectedId],
    queryFn: () => openLeague(selectedId),
    enabled: Boolean(selectedId),
  })
  const standingsQuery = useQuery({
    queryKey: ['standings', selectedId, selectedQuery.data?.season],
    queryFn: () => getStandings(selectedId, selectedQuery.data!.season),
    enabled: Boolean(selectedId && selectedQuery.data),
  })
  const create = useMutation({
    mutationFn: () => createLeague(name.trim(), Number(seed)),
    onSuccess: async (league) => {
      setFormError('')
      setSelectedId(league.id)
      setName('')
      await cache.invalidateQueries({ queryKey: ['leagues'] })
    },
    onError: (error) => setFormError(error.message),
  })
  const columns = useMemo<ColumnDef<Standing>[]>(() => [
    { header: '#', accessorKey: 'rank' },
    { header: 'Team', accessorKey: 'abbreviation', cell: ({ row }) => <span className="team-cell"><b>{row.original.abbreviation}</b><span>{row.original.name}</span></span> },
    { header: 'GP', accessorKey: 'gp' },
    { header: 'W', accessorKey: 'wins' },
    { header: 'L', accessorKey: 'losses' },
    { header: 'OTL', accessorKey: 'otLosses' },
    { header: 'Pts', accessorKey: 'points' },
    { header: 'GF', accessorKey: 'goalsFor' },
    { header: 'GA', accessorKey: 'goalsAgainst' },
    { header: 'L10', cell: ({ row }) => `${row.original.l10Wins}-${row.original.l10Losses}-${row.original.l10OtLosses}` },
  ], [])
  const table = useReactTable({ data: standingsQuery.data?.teams ?? [], columns, getCoreRowModel: getCoreRowModel() })

  const chooseLeague = (event: React.ChangeEvent<HTMLSelectElement>) => setSelectedId(event.target.value)
  const selected: League | undefined = selectedQuery.data

  return (
    <div className="app-shell">
      <header className="topbar">
        <a className="brand" href="#home" aria-label="Hockey Sim home"><span className="brand-mark">HS</span><span>HOCKEY <b>SIM</b></span></a>
        <div className="season-label">LEAGUE VIEWER <i /> LOCAL SAVE</div>
      </header>
      <main>
        <section className="league-header">
          <div>
            <p className="eyebrow">CONTROL ROOM / LEAGUE</p>
            <h1>{selected?.name ?? 'Open a league'}</h1>
            <p className="subhead">{selected ? `${selected.season} season · ${selected.phase.replaceAll('_', ' ')} · ${selected.currentDate}` : 'Choose a save or create a new seeded league.'}</p>
          </div>
          <div className="league-picker">
            <label htmlFor="league-select">LEAGUE SAVE</label>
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
            <button type="submit" disabled={create.isPending || !name.trim()}> {create.isPending ? 'Creating…' : 'Create league'} </button>
          </form>
          {formError && <p className="error-message" role="alert">{formError}</p>}
        </section>

        {selectedId && <section className="standings-panel" aria-labelledby="standings-heading">
          <div className="panel-title standings-title"><div><p className="eyebrow">REGULAR SEASON</p><h2 id="standings-heading">Standings</h2></div><span className="table-note">POINTS · TIEBREAKS · LAST 10</span></div>
          {leaguesQuery.isLoading && <p className="state-message">Loading league saves…</p>}
          {selectedQuery.isError && <p className="state-message error-message" role="alert">{selectedQuery.error.message}</p>}
          {standingsQuery.isLoading && <p className="state-message">Loading standings…</p>}
          {standingsQuery.isError && <p className="state-message error-message" role="alert">{standingsQuery.error.message}</p>}
          {!standingsQuery.isLoading && !standingsQuery.isError && <div className="table-wrap"><table>
            <thead>{table.getHeaderGroups().map((headerGroup) => <tr key={headerGroup.id}>{headerGroup.headers.map((header) => <th key={header.id}>{flexRender(header.column.columnDef.header, header.getContext())}</th>)}</tr>)}</thead>
            <tbody>{table.getRowModel().rows.map((row) => <tr key={row.id}>{row.getVisibleCells().map((cell) => <td key={cell.id}>{flexRender(cell.column.columnDef.cell, cell.getContext())}</td>)}</tr>)}</tbody>
          </table></div>}
          {standingsQuery.data?.teams.length === 0 && <p className="state-message">No teams in this save yet.</p>}
        </section>}
      </main>
      <footer>HOCKEY SIM <span>·</span> LOCAL LEAGUE DATA</footer>
    </div>
  )
}
