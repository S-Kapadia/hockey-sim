import { useMemo, useState } from 'react'
import { flexRender, getCoreRowModel, getPaginationRowModel, getSortedRowModel, useReactTable, type ColumnDef } from '@tanstack/react-table'
import type { GoalieStats, SeasonStats, SkaterStats, TeamStats } from './api'
import { CountryFlag } from './CountryFlag'

const PAGE_SIZE = 50
function csv(value: unknown) { const text = String(value ?? ''); return `"${text.replaceAll('"', '""')}"` }
function exportCsv<T>(rows: T[], columns: ColumnDef<T>[], file: string) {
  const headers = columns.map(c => typeof c.header === 'string' ? c.header : '')
  const content = [headers.map(csv).join(','), ...rows.map((row, index) => columns.map(c => {
    if ('accessorFn' in c && c.accessorFn) return csv(c.accessorFn(row, index))
    if ('accessorKey' in c && c.accessorKey) return csv((row as Record<string, unknown>)[String(c.accessorKey)])
    return csv('')
  }).join(',')).join('\r\n')].join('\r\n')
  const link = document.createElement('a'); link.href = URL.createObjectURL(new Blob([content], { type: 'text/csv;charset=utf-8' }))
  link.download = file; link.click(); URL.revokeObjectURL(link.href)
}

export function StatsPage({ stats, onPlayer, onTeam }: { stats: SeasonStats; onPlayer: (id: number) => void; onTeam: (id: number) => void }) {
  const [position, setPosition] = useState('ALL'); const [team, setTeam] = useState('ALL')
  const [minimumGp, setMinimumGp] = useState(1); const [search, setSearch] = useState('')
  const [goalieMinimumGp, setGoalieMinimumGp] = useState(1)
  const filteredSkaters = useMemo(() => stats.skaters.filter(p => p.gp >= minimumGp
    && (position === 'ALL' || (position === 'F' ? ['C','LW','RW'].includes(p.position) : p.position === position)) && (team === 'ALL' || p.team === team)
    && p.name.toLowerCase().includes(search.toLowerCase())), [stats.skaters, minimumGp, position, team, search])
  const filteredGoalies = useMemo(() => stats.goalies.filter(p => p.gp >= goalieMinimumGp), [stats.goalies, goalieMinimumGp])
  const skaterColumns: ColumnDef<SkaterStats>[] = [
    { accessorFn: row => row.name, id: 'name', header: 'Player', cell: ({ row }) => <button className="text-button player-cell" onClick={() => onPlayer(row.original.playerId)}><CountryFlag nationality={row.original.nationality} />{row.original.name}</button> },
    { accessorFn: row => row.team, id: 'team', header: 'Team', cell: ({ row }) => <button className="text-button" onClick={() => onTeam(row.original.teamId)}>{row.original.team}</button> },
    ...(['position','gp','goals','assists','points','plusMinus','pim','shots','shootingPercentage','toiPerGameMinutes','ppPoints','shPoints','hits','blocks'] as const).map(key => ({ accessorKey: key, header: ({position:'Pos',gp:'GP',goals:'G',assists:'A',points:'P',plusMinus:'+/-',pim:'PIM',shots:'S',shootingPercentage:'S%',toiPerGameMinutes:'TOI/G',ppPoints:'PP Pts',shPoints:'SH Pts',hits:'Hits',blocks:'Blk'} as Record<string,string>)[key], cell: key === 'shootingPercentage' ? ({ getValue }: { getValue: () => unknown }) => `${Number(getValue()).toFixed(1)}%` : key === 'toiPerGameMinutes' ? ({ getValue }: { getValue: () => unknown }) => Number(getValue()).toFixed(1) : undefined }))
  ]
  const goalieColumns: ColumnDef<GoalieStats>[] = [
    { accessorKey:'name',header:'Goalie',cell:({row})=><button className="text-button player-cell" onClick={()=>onPlayer(row.original.playerId)}><CountryFlag nationality={row.original.nationality}/>{row.original.name}</button> },
    {accessorKey:'team',header:'Team'}, {accessorKey:'gp',header:'GP'}, {accessorKey:'starts',header:'GS'},
    {id:'record',header:'W-L-OTL',accessorFn:r=>`${r.wins}-${r.losses}-${r.overtimeLosses}`},
    {accessorKey:'savePercentage',header:'SV%',cell:({getValue})=>Number(getValue()).toFixed(3)},
    {accessorKey:'gaa',header:'GAA',cell:({getValue})=>Number(getValue()).toFixed(2)}, {accessorKey:'shutouts',header:'SO'},
  ]
  const teamColumns: ColumnDef<TeamStats>[] = [
    {accessorKey:'abbreviation',header:'Team',cell:({row})=><button className="text-button" onClick={()=>onTeam(row.original.teamId)}>{row.original.abbreviation} · {row.original.name}</button>},
    ...(['gp','points','goalsFor','goalsAgainst','powerPlayPercentage','penaltyKillPercentage','shotsForPerGame','shotsAgainstPerGame'] as const).map(key=>({accessorKey:key,header:({gp:'GP',points:'Pts',goalsFor:'GF',goalsAgainst:'GA',powerPlayPercentage:'PP%',penaltyKillPercentage:'PK%',shotsForPerGame:'SF/G',shotsAgainstPerGame:'SA/G'} as Record<string,string>)[key],cell:['powerPlayPercentage','penaltyKillPercentage'].includes(key)?({getValue}:{getValue:()=>unknown})=>`${Number(getValue()).toFixed(1)}%`:['shotsForPerGame','shotsAgainstPerGame'].includes(key)?({getValue}:{getValue:()=>unknown})=>Number(getValue()).toFixed(1):undefined}))
  ]
  return <section className="standings-panel stats-page"><div className="panel-title standings-title"><div><p className="eyebrow">REGULAR SEASON · {stats.season}</p><h2>Season statistics</h2></div></div>
    <h3>Skaters</h3><div className="stats-filters"><label>Position<select value={position} onChange={e=>setPosition(e.target.value)}><option value="ALL">All</option>{['F','C','LW','RW','D'].map(v=><option key={v}>{v}</option>)}</select></label><label>Team<select value={team} onChange={e=>setTeam(e.target.value)}><option value="ALL">All</option>{[...new Set(stats.skaters.map(p=>p.team))].sort().map(v=><option key={v}>{v}</option>)}</select></label><label>Minimum GP<input type="number" min="0" value={minimumGp} onChange={e=>setMinimumGp(Number(e.target.value))}/></label><label>Name search<input value={search} onChange={e=>setSearch(e.target.value)} /></label></div>
    <StatsTable data={filteredSkaters} columns={skaterColumns} exportFile={`skaters-${stats.season}.csv`} />
    <h3>Goalies</h3><div className="stats-filters"><label>Minimum GP<input type="number" min="0" value={goalieMinimumGp} onChange={e=>setGoalieMinimumGp(Number(e.target.value))}/></label></div><StatsTable data={filteredGoalies} columns={goalieColumns} exportFile={`goalies-${stats.season}.csv`} />
    <h3>Teams</h3><StatsTable data={stats.teams} columns={teamColumns} exportFile={`teams-${stats.season}.csv`} />
  </section>
}

function StatsTable<T>({data,columns,exportFile:file}:{data:T[];columns:ColumnDef<T>[];exportFile:string}) {
  const table=useReactTable({data,columns,getCoreRowModel:getCoreRowModel(),getSortedRowModel:getSortedRowModel(),getPaginationRowModel:getPaginationRowModel(),initialState:{pagination:{pageSize:PAGE_SIZE}}})
  return <><div className="stats-table-actions"><span>{data.length} rows</span><button className="nav-button" onClick={()=>exportCsv(table.getSortedRowModel().rows.map(r=>r.original),columns,file)}>Export CSV</button></div><div className="table-wrap"><table><thead>{table.getHeaderGroups().map(g=><tr key={g.id}>{g.headers.map(h=><th key={h.id}><button className="sort-button" onClick={h.column.getToggleSortingHandler()}>{flexRender(h.column.columnDef.header,h.getContext())}{({asc:' ↑',desc:' ↓'} as Record<string,string>)[h.column.getIsSorted() as string]??''}</button></th>)}</tr>)}</thead><tbody>{table.getRowModel().rows.map(r=><tr key={r.id}>{r.getVisibleCells().map(c=><td key={c.id}>{flexRender(c.column.columnDef.cell,c.getContext())}</td>)}</tr>)}</tbody></table></div><div className="stats-pagination"><button className="nav-button" disabled={!table.getCanPreviousPage()} onClick={()=>table.previousPage()}>Previous</button><span>Page {table.getState().pagination.pageIndex+1} of {Math.max(1,table.getPageCount())}</span><button className="nav-button" disabled={!table.getCanNextPage()} onClick={()=>table.nextPage()}>Next</button></div></>
}
